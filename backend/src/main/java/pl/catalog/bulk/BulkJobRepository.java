package pl.catalog.bulk;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;
import pl.catalog.product.ProductFilterSql;
import pl.catalog.product.TypedValue;
import pl.catalog.schema.Attribute;
import pl.catalog.schema.CatalogSchemaProvider;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Repository
class BulkJobRepository {

    private static final String JOB_COLUMNS = """
            id, status, attribute_id, operation, values_text, selection_kind, total, processed, updated, unchanged,
            skipped, error, created_at, started_at, finished_at""";

    private final NamedParameterJdbcTemplate jdbc;
    private final CatalogSchemaProvider schemaProvider;
    private final RowMapper<BulkJob> jobMapper = this::mapJob;

    BulkJobRepository(NamedParameterJdbcTemplate jdbc, CatalogSchemaProvider schemaProvider) {
        this.jdbc = jdbc;
        this.schemaProvider = schemaProvider;
    }

    long insertJob(long attributeId, BulkOperation operation, List<TypedValue> values, BulkJob.SelectionKind kind) {
        String[] encoded = values.stream().map(BulkValueCodec::encode).toArray(String[]::new);
        // Plain JdbcTemplate: the named-parameter variant would expand the array into an IN-list.
        return jdbc.getJdbcTemplate().query(con -> {
            var statement = con.prepareStatement("""
                    INSERT INTO bulk_job (attribute_id, operation, values_text, selection_kind, total)
                    VALUES (?, ?, ?, ?, 0) RETURNING id""");
            statement.setLong(1, attributeId);
            statement.setString(2, operation.name());
            statement.setArray(3, con.createArrayOf("text", encoded));
            statement.setString(4, kind.name());
            return statement;
        }, rs -> {
            rs.next();
            return rs.getLong(1);
        });
    }

    /** Freezes the selection: exactly these products will be processed, whatever happens to the filters later. */
    int addItems(long jobId, Collection<Long> productIds) {
        SqlParameterSource[] rows = productIds.stream()
                .map(id -> new MapSqlParameterSource("jobId", jobId).addValue("productId", id))
                .toArray(SqlParameterSource[]::new);
        jdbc.batchUpdate("INSERT INTO bulk_job_item (job_id, product_id) VALUES (:jobId, :productId)", rows);
        return setTotal(jobId);
    }

    /** Same condition as the product list, evaluated once, inside the database. */
    int addItemsMatching(long jobId, ProductFilterSql.Condition condition) {
        var params = new MapSqlParameterSource(condition.params().getValues()).addValue("jobId", jobId);
        jdbc.update("INSERT INTO bulk_job_item (job_id, product_id) SELECT :jobId, p.id FROM product p WHERE "
                + condition.sql(), params);
        return setTotal(jobId);
    }

    private int setTotal(long jobId) {
        return jdbc.queryForObject("""
                UPDATE bulk_job SET total = (SELECT count(*) FROM bulk_job_item WHERE job_id = :jobId)
                WHERE id = :jobId RETURNING total""", Map.of("jobId", jobId), Integer.class);
    }

    Optional<BulkJob> findById(long id) {
        return jdbc.query("SELECT " + JOB_COLUMNS + " FROM bulk_job WHERE id = :id", Map.of("id", id), jobMapper)
                .stream().findFirst();
    }

    /**
     * Takes the oldest job that is waiting, or whose worker stopped sending heartbeats (crashed or was
     * redeployed mid-job). SKIP LOCKED lets several application instances poll without picking the same job.
     */
    Optional<BulkJob> claimNext(Duration staleAfter) {
        var params = new MapSqlParameterSource("staleAfter", staleAfter.toSeconds());
        return jdbc.query("""
                UPDATE bulk_job
                SET status = 'RUNNING', started_at = coalesce(started_at, now()), heartbeat_at = now()
                WHERE id = (
                    SELECT id FROM bulk_job
                    WHERE status = 'QUEUED'
                       OR (status = 'RUNNING' AND heartbeat_at < now() - make_interval(secs => :staleAfter))
                    ORDER BY id
                    LIMIT 1
                    FOR UPDATE SKIP LOCKED)
                RETURNING""" + " " + JOB_COLUMNS, params, jobMapper).stream().findFirst();
    }

    /** Next pending products, in id order (the same order the rows are locked in). */
    List<Long> nextPendingItems(long jobId, int limit) {
        return jdbc.queryForList("""
                SELECT product_id FROM bulk_job_item
                WHERE job_id = :jobId AND outcome IS NULL
                ORDER BY product_id
                LIMIT :limit""", new MapSqlParameterSource("jobId", jobId).addValue("limit", limit), Long.class);
    }

    /** Stores the outcome of each product of a batch and advances the job's counters (plus heartbeat). */
    void recordBatch(long jobId, Map<Long, BatchResult> results) {
        // One statement per distinct outcome (at most five), not one per product.
        Map<BatchResult, List<Long>> byResult = results.entrySet().stream().collect(
                Collectors.groupingBy(Map.Entry::getValue, Collectors.mapping(Map.Entry::getKey, Collectors.toList())));
        byResult.forEach((result, productIds) -> jdbc.update("""
                        UPDATE bulk_job_item SET outcome = :outcome, reason = :reason
                        WHERE job_id = :jobId AND product_id IN (:productIds)""",
                new MapSqlParameterSource("jobId", jobId)
                        .addValue("productIds", productIds)
                        .addValue("outcome", result.outcome().name())
                        .addValue("reason", result.reason() == null ? null : result.reason().name(), Types.VARCHAR)));

        Map<ItemOutcome, Integer> counts = new EnumMap<>(ItemOutcome.class);
        results.values().forEach(r -> counts.merge(r.outcome(), 1, Integer::sum));
        jdbc.update("""
                UPDATE bulk_job
                SET processed = processed + :processed, updated = updated + :updated,
                    unchanged = unchanged + :unchanged, skipped = skipped + :skipped, heartbeat_at = now()
                WHERE id = :jobId""", new MapSqlParameterSource("jobId", jobId)
                .addValue("processed", results.size())
                .addValue("updated", counts.getOrDefault(ItemOutcome.UPDATED, 0))
                .addValue("unchanged", counts.getOrDefault(ItemOutcome.UNCHANGED, 0))
                .addValue("skipped", counts.getOrDefault(ItemOutcome.SKIPPED, 0)));
    }

    void finish(long jobId, BulkJobStatus status, String error) {
        jdbc.update("UPDATE bulk_job SET status = :status, error = :error, finished_at = now() WHERE id = :id",
                new MapSqlParameterSource("id", jobId).addValue("status", status.name())
                        .addValue("error", error, Types.VARCHAR));
    }

    Map<SkipReason, Long> countSkippedByReason(long jobId) {
        Map<SkipReason, Long> counts = new EnumMap<>(SkipReason.class);
        jdbc.query("""
                        SELECT reason, count(*) AS n FROM bulk_job_item
                        WHERE job_id = :jobId AND outcome = 'SKIPPED'
                        GROUP BY reason""", Map.of("jobId", jobId),
                rs -> {
                    counts.put(SkipReason.valueOf(rs.getString("reason")), rs.getLong("n"));
                });
        return counts;
    }

    List<SkippedProduct> findSkipped(long jobId, int limit, long offset) {
        return jdbc.query("""
                        SELECT i.product_id, i.reason, p.name, p.ean
                        FROM bulk_job_item i
                        LEFT JOIN product p ON p.id = i.product_id
                        WHERE i.job_id = :jobId AND i.outcome = 'SKIPPED'
                        ORDER BY i.product_id
                        LIMIT :limit OFFSET :offset""",
                new MapSqlParameterSource("jobId", jobId).addValue("limit", limit).addValue("offset", offset),
                (rs, i) -> {
                    SkipReason reason = SkipReason.valueOf(rs.getString("reason"));
                    return new SkippedProduct(rs.getLong("product_id"), rs.getString("name"), rs.getString("ean"),
                            reason, reason.message());
                });
    }

    private BulkJob mapJob(ResultSet rs, int rowNum) throws SQLException {
        long attributeId = rs.getLong("attribute_id");
        Attribute attribute = schemaProvider.get().attribute(attributeId)
                .orElseThrow(() -> new IllegalStateException("Bulk job refers to unknown attribute " + attributeId));
        return new BulkJob(
                rs.getLong("id"),
                BulkJobStatus.valueOf(rs.getString("status")),
                attributeId,
                BulkOperation.valueOf(rs.getString("operation")),
                decode(rs.getArray("values_text"), attribute),
                BulkJob.SelectionKind.valueOf(rs.getString("selection_kind")),
                rs.getInt("total"),
                rs.getInt("processed"),
                rs.getInt("updated"),
                rs.getInt("unchanged"),
                rs.getInt("skipped"),
                rs.getString("error"),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("started_at", OffsetDateTime.class),
                rs.getObject("finished_at", OffsetDateTime.class));
    }

    private static List<TypedValue> decode(Array array, Attribute attribute) throws SQLException {
        return Arrays.stream((String[]) array.getArray())
                .map(text -> BulkValueCodec.decode(text, attribute.type()))
                .toList();
    }

    record BatchResult(ItemOutcome outcome, SkipReason reason) {

        static final BatchResult UPDATED = new BatchResult(ItemOutcome.UPDATED, null);
        static final BatchResult UNCHANGED = new BatchResult(ItemOutcome.UNCHANGED, null);

        static BatchResult skipped(SkipReason reason) {
            return new BatchResult(ItemOutcome.SKIPPED, reason);
        }
    }

    record SkippedProduct(long productId, String name, String ean, SkipReason reason, String message) {
    }
}
