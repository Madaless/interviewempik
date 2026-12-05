package pl.catalog.product;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class ProductRepository {

    private static final String PRODUCT_COLUMNS = "id, ean, name, category_id, status, version, created_at, updated_at";

    private static final RowMapper<ProductRow> PRODUCT_MAPPER = (rs, i) -> new ProductRow(
            rs.getLong("id"),
            rs.getString("ean"),
            rs.getString("name"),
            rs.getLong("category_id"),
            ProductStatus.valueOf(rs.getString("status")),
            rs.getLong("version"),
            rs.getObject("created_at", OffsetDateTime.class),
            rs.getObject("updated_at", OffsetDateTime.class));

    private final NamedParameterJdbcTemplate jdbc;

    ProductRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<ProductRow> findById(long id) {
        return jdbc.query("SELECT " + PRODUCT_COLUMNS + " FROM product WHERE id = :id",
                Map.of("id", id), PRODUCT_MAPPER).stream().findFirst();
    }

    /** @param excludedProductId the product being edited (its own EAN is not a clash), or null on create */
    public boolean isEanTaken(String ean, Long excludedProductId) {
        var params = new MapSqlParameterSource("ean", ean).addValue("excludedId", excludedProductId, Types.BIGINT);
        String sql = excludedProductId == null
                ? "SELECT EXISTS (SELECT 1 FROM product WHERE ean = :ean)"
                : "SELECT EXISTS (SELECT 1 FROM product WHERE ean = :ean AND id <> :excludedId)";
        return Boolean.TRUE.equals(jdbc.queryForObject(sql, params, Boolean.class));
    }

    public ProductRow insert(ValidatedProduct product) {
        return jdbc.queryForObject("""
                INSERT INTO product (ean, name, category_id, status)
                VALUES (:ean, :name, :categoryId, :status)
                RETURNING""" + " " + PRODUCT_COLUMNS, productParams(product), PRODUCT_MAPPER);
    }

    /**
     * Optimistic locking: the update applies only if nobody changed the product since the client read it.
     *
     * @return the updated row, or empty if the product does not exist or its version moved on
     */
    public Optional<ProductRow> update(long id, long expectedVersion, ValidatedProduct product) {
        var params = productParams(product).addValue("id", id).addValue("expectedVersion", expectedVersion);
        return jdbc.query("""
                UPDATE product
                SET ean = :ean, name = :name, category_id = :categoryId, status = :status,
                    version = version + 1, updated_at = now()
                WHERE id = :id AND version = :expectedVersion
                RETURNING""" + " " + PRODUCT_COLUMNS, params, PRODUCT_MAPPER).stream().findFirst();
    }

    public Map<Long, List<TypedValue>> findValues(long productId) {
        return findValues(List.of(productId)).getOrDefault(productId, Map.of());
    }

    /** Values of many products in one query (list pages, bulk processing): no N+1. */
    public Map<Long, Map<Long, List<TypedValue>>> findValues(Collection<Long> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Map<Long, List<TypedValue>>> result = new HashMap<>();
        jdbc.query("""
                        SELECT product_id, attribute_id, text_value, number_value, bool_value, dictionary_value_id
                        FROM product_attribute_value
                        WHERE product_id IN (:ids)
                        ORDER BY product_id, attribute_id, position""",
                Map.of("ids", productIds),
                rs -> {
                    result.computeIfAbsent(rs.getLong("product_id"), k -> new LinkedHashMap<>())
                            .computeIfAbsent(rs.getLong("attribute_id"), k -> new ArrayList<>())
                            .add(readValue(rs));
                });
        return result;
    }

    /** Full replacement; a product has ~20 values, so delete + batch insert is simpler than diffing. */
    public void replaceValues(long productId, Map<Long, List<TypedValue>> values) {
        jdbc.update("DELETE FROM product_attribute_value WHERE product_id = :id", Map.of("id", productId));

        List<SqlParameterSource> rows = new ArrayList<>();
        values.forEach((attributeId, attributeValues) -> {
            for (int position = 0; position < attributeValues.size(); position++) {
                rows.add(valueParams(productId, attributeId, position, attributeValues.get(position)));
            }
        });
        insertValues(rows);
    }

    /**
     * Locks the rows for the rest of the transaction. Always in id order, so two bulk batches (or a batch and a
     * form save, which locks a single row) cannot deadlock on each other.
     */
    public List<ProductRow> lockForUpdate(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return jdbc.query("SELECT " + PRODUCT_COLUMNS + " FROM product WHERE id IN (:ids) ORDER BY id FOR UPDATE",
                Map.of("ids", ids), PRODUCT_MAPPER);
    }

    /** Replaces the values of one attribute on many products (bulk change); other attributes stay untouched. */
    public void replaceAttributeValues(long attributeId, Map<Long, List<TypedValue>> valuesByProduct) {
        if (valuesByProduct.isEmpty()) {
            return;
        }
        jdbc.update("DELETE FROM product_attribute_value WHERE attribute_id = :attributeId AND product_id IN (:ids)",
                new MapSqlParameterSource("attributeId", attributeId).addValue("ids", valuesByProduct.keySet()));

        List<SqlParameterSource> rows = new ArrayList<>();
        valuesByProduct.forEach((productId, values) -> {
            for (int position = 0; position < values.size(); position++) {
                rows.add(valueParams(productId, attributeId, position, values.get(position)));
            }
        });
        insertValues(rows);
    }

    /**
     * Records a change made outside the form: bumps the version, so a form opened before the change gets a
     * conflict on save instead of silently overwriting it.
     */
    public void markModified(Collection<Long> ids) {
        if (!ids.isEmpty()) {
            jdbc.update("UPDATE product SET version = version + 1, updated_at = now() WHERE id IN (:ids)",
                    Map.of("ids", ids));
        }
    }

    private void insertValues(List<SqlParameterSource> rows) {
        if (!rows.isEmpty()) {
            jdbc.batchUpdate("""
                    INSERT INTO product_attribute_value
                        (product_id, attribute_id, position, text_value, number_value, bool_value, dictionary_value_id)
                    VALUES (:productId, :attributeId, :position, :text, :number, :bool, :dictionary)""",
                    rows.toArray(SqlParameterSource[]::new));
        }
    }

    private static MapSqlParameterSource productParams(ValidatedProduct product) {
        return new MapSqlParameterSource()
                .addValue("ean", product.ean())
                .addValue("name", product.name())
                .addValue("categoryId", product.categoryId())
                .addValue("status", product.status().name());
    }

    private static MapSqlParameterSource valueParams(long productId, long attributeId, int position, TypedValue value) {
        var params = new MapSqlParameterSource()
                .addValue("productId", productId)
                .addValue("attributeId", attributeId)
                .addValue("position", position)
                // Typed nulls: exactly one of these columns is set (CHECK constraint in the schema).
                .addValue("text", null, Types.VARCHAR)
                .addValue("number", null, Types.NUMERIC)
                .addValue("bool", null, Types.BOOLEAN)
                .addValue("dictionary", null, Types.BIGINT);
        switch (value) {
            case TypedValue.Text(String text) -> params.addValue("text", text);
            case TypedValue.Numeric(BigDecimal number) -> params.addValue("number", number);
            case TypedValue.Bool(boolean bool) -> params.addValue("bool", bool);
            case TypedValue.DictionaryRef(long id) -> params.addValue("dictionary", id);
        }
        return params;
    }

    private static TypedValue readValue(ResultSet rs) throws SQLException {
        long dictionaryId = rs.getLong("dictionary_value_id");
        if (!rs.wasNull()) {
            return new TypedValue.DictionaryRef(dictionaryId);
        }
        BigDecimal number = rs.getBigDecimal("number_value");
        if (number != null) {
            return new TypedValue.Numeric(number);
        }
        boolean bool = rs.getBoolean("bool_value");
        if (!rs.wasNull()) {
            return new TypedValue.Bool(bool);
        }
        return new TypedValue.Text(rs.getString("text_value"));
    }
}
