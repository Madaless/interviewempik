package pl.catalog.dictionary;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

@Repository
class DictionaryRepository implements DictionaryLookup {

    /** Below this length the trigram index cannot help, so we fall back to an indexed prefix search. */
    private static final int TRIGRAM_MIN_LENGTH = 3;

    private static final RowMapper<DictionaryValue> MAPPER = (rs, i) ->
            new DictionaryValue(rs.getLong("id"), rs.getLong("attribute_id"), rs.getString("value"));

    private final NamedParameterJdbcTemplate jdbc;

    DictionaryRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Autocomplete. Empty query lists values alphabetically; short queries match a prefix; longer ones
     * match anywhere in the value, with prefix matches and shorter values ranked first.
     */
    List<DictionaryValue> search(long attributeId, String normalizedQuery, int limit) {
        var params = new MapSqlParameterSource("attributeId", attributeId).addValue("limit", limit);

        if (normalizedQuery.isEmpty()) {
            return jdbc.query("""
                    SELECT id, attribute_id, value FROM dictionary_value
                    WHERE attribute_id = :attributeId
                    ORDER BY value_normalized
                    LIMIT :limit""", params, MAPPER);
        }

        String escaped = escapeLike(normalizedQuery);
        params.addValue("prefix", escaped + "%");
        if (normalizedQuery.length() < TRIGRAM_MIN_LENGTH) {
            return jdbc.query("""
                    SELECT id, attribute_id, value FROM dictionary_value
                    WHERE attribute_id = :attributeId AND value_normalized LIKE :prefix
                    ORDER BY value_normalized
                    LIMIT :limit""", params, MAPPER);
        }

        params.addValue("contains", "%" + escaped + "%");
        return jdbc.query("""
                SELECT id, attribute_id, value FROM dictionary_value
                WHERE attribute_id = :attributeId AND value_normalized LIKE :contains
                ORDER BY (value_normalized LIKE :prefix) DESC, length(value_normalized), value_normalized
                LIMIT :limit""", params, MAPPER);
    }

    @Override
    public Map<Long, DictionaryValue> findByIds(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return jdbc.query("SELECT id, attribute_id, value FROM dictionary_value WHERE id IN (:ids)",
                        Map.of("ids", ids), MAPPER).stream()
                .collect(Collectors.toMap(DictionaryValue::id, Function.identity()));
    }

    /**
     * Inserts the value unless an equal one (by normalized form) already exists. Relies on the unique
     * constraint, so two users adding the same value at the same moment cannot create a duplicate.
     */
    Optional<DictionaryValue> insertIfAbsent(long attributeId, String value, String normalized) {
        return jdbc.query("""
                        INSERT INTO dictionary_value (attribute_id, value, value_normalized)
                        VALUES (:attributeId, :value, :normalized)
                        ON CONFLICT (attribute_id, value_normalized) DO NOTHING
                        RETURNING id, attribute_id, value""",
                Map.of("attributeId", attributeId, "value", value, "normalized", normalized), MAPPER)
                .stream().findFirst();
    }

    Optional<DictionaryValue> findByNormalized(long attributeId, String normalized) {
        return jdbc.query("""
                        SELECT id, attribute_id, value FROM dictionary_value
                        WHERE attribute_id = :attributeId AND value_normalized = :normalized""",
                Map.of("attributeId", attributeId, "normalized", normalized), MAPPER)
                .stream().findFirst();
    }

    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
