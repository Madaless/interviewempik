package pl.catalog.product;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import pl.catalog.common.ValidationException;
import pl.catalog.schema.CatalogSchema;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * Translates a {@link ProductFilter} into a SQL condition on {@code product p}, with bound parameters only.
 *
 * <p>Each condition is chosen so that an index can serve it:
 * <ul>
 *   <li>digits only: EAN prefix, {@code ean LIKE '590%'} on the text_pattern_ops index</li>
 *   <li>other text: {@code name ILIKE '%fragment%'} on the trigram GIN index</li>
 *   <li>category: the subtree is resolved in memory, then {@code category_id IN (...)}</li>
 *   <li>dictionary value: semi-join on the (dictionary_value_id, product_id) index</li>
 * </ul>
 */
public final class ProductFilterSql {

    private static final Pattern DIGITS = Pattern.compile("\\d+");

    private ProductFilterSql() {
    }

    /**
     * @param trigramSearch the name search is long enough for the trigram index; used by the list query to pick
     *                      a plan the planner cannot find on its own (see ProductListRepository)
     */
    public record Condition(String sql, MapSqlParameterSource params, boolean trigramSearch) {
    }

    /** pg_trgm needs at least one full trigram, i.e. 3 characters, to use the index. */
    static final int TRIGRAM_MIN_LENGTH = 3;

    public static Condition where(ProductFilter filter, CatalogSchema schema) {
        StringBuilder sql = new StringBuilder("TRUE");
        MapSqlParameterSource params = new MapSqlParameterSource();

        String query = filter.query() == null ? "" : filter.query().strip();
        boolean trigramSearch = false;
        if (!query.isEmpty()) {
            if (DIGITS.matcher(query).matches()) {
                sql.append(" AND p.ean LIKE :eanPrefix");
                params.addValue("eanPrefix", query + "%");
            } else {
                sql.append(" AND p.name ILIKE :namePattern");
                params.addValue("namePattern", "%" + escapeLike(query) + "%");
                trigramSearch = query.length() >= TRIGRAM_MIN_LENGTH;
            }
        }

        if (filter.categoryId() != null) {
            Set<Long> subtree = schema.subtreeIds(filter.categoryId());
            if (subtree.isEmpty()) {
                throw ValidationException.of("categoryId", "Wybrana kategoria nie istnieje.");
            }
            sql.append(" AND p.category_id IN (:categoryIds)");
            params.addValue("categoryIds", subtree);
        }

        if (filter.status() != null) {
            sql.append(" AND p.status = :status");
            params.addValue("status", filter.status().name());
        }

        if (filter.dictionaryValueId() != null) {
            sql.append(" AND EXISTS (SELECT 1 FROM product_attribute_value v")
                    .append(" WHERE v.product_id = p.id AND v.dictionary_value_id = :dictionaryValueId)");
            params.addValue("dictionaryValueId", filter.dictionaryValueId());
        }

        return new Condition(sql.toString(), params, trigramSearch);
    }

    static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
