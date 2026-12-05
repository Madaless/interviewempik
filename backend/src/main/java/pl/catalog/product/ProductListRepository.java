package pl.catalog.product;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Repository
class ProductListRepository {

    private final NamedParameterJdbcTemplate jdbc;

    ProductListRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final String COLUMNS = "p.id, p.ean, p.name, p.category_id, p.status, p.version, p.created_at, p.updated_at";

    /**
     * One page of products.
     *
     * <p>Special case, found with EXPLAIN ANALYZE on the generated data: a name search sorted by name. The planner
     * walks the name index in order and filters, expecting matches spread evenly. But names sharing a word are
     * clustered ("Zegarek ..." all sit under "Z"), so it scans most of the table: 265 ms for "zegarek".
     * Forcing the trigram index first (materialized CTE) and sorting only the matches takes 14 ms. Only applied
     * when the trigram index is usable (3+ characters); for sorting by date the plain plan is already fast.
     */
    List<ProductRow> findPage(ProductFilterSql.Condition condition, ProductSort sort, int limit, long offset) {
        var params = new MapSqlParameterSource(condition.params().getValues())
                .addValue("limit", limit)
                .addValue("offset", offset);
        String sql = condition.trigramSearch() && sort.byName()
                ? """
                  WITH p AS MATERIALIZED (SELECT %s FROM product p WHERE %s)
                  SELECT * FROM p
                  ORDER BY %s
                  LIMIT :limit OFFSET :offset""".formatted(COLUMNS, condition.sql(), sort.orderBy())
                : """
                  SELECT %s FROM product p
                  WHERE %s
                  ORDER BY %s
                  LIMIT :limit OFFSET :offset""".formatted(COLUMNS, condition.sql(), sort.orderBy());
        return jdbc.query(sql,
                params,
                (rs, i) -> new ProductRow(rs.getLong("id"), rs.getString("ean"), rs.getString("name"),
                        rs.getLong("category_id"), ProductStatus.valueOf(rs.getString("status")),
                        rs.getLong("version"), rs.getObject("created_at", OffsetDateTime.class),
                        rs.getObject("updated_at", OffsetDateTime.class)));
    }

    long count(ProductFilterSql.Condition condition) {
        Long count = jdbc.queryForObject("SELECT count(*) FROM product p WHERE " + condition.sql(),
                condition.params(), Long.class);
        return count == null ? 0 : count;
    }

    /** Which attributes each product has values for; enough to compute completeness for a page. */
    Map<Long, Set<Long>> findFilledAttributeIds(Collection<Long> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Set<Long>> result = new HashMap<>();
        jdbc.query("""
                        SELECT DISTINCT product_id, attribute_id FROM product_attribute_value
                        WHERE product_id IN (:ids)""",
                Map.of("ids", productIds),
                rs -> {
                    result.computeIfAbsent(rs.getLong("product_id"), k -> new HashSet<>()).add(rs.getLong("attribute_id"));
                });
        return result;
    }
}
