package pl.catalog.seed;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pl.catalog.dictionary.DictionaryText;
import pl.catalog.product.TypedValue;
import pl.catalog.schema.Attribute;
import pl.catalog.schema.Category;
import pl.catalog.schema.CategoryAttributeBinding;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Loads a generated catalog into an empty database: all tables via COPY, in one transaction,
 * so a failed or interrupted run leaves no half-seeded database behind.
 */
public class CatalogSeeder {

    private static final Logger log = LoggerFactory.getLogger(CatalogSeeder.class);
    private static final int PROGRESS_EVERY = 50_000;

    private final DataSource dataSource;
    private final SeedProperties props;

    public CatalogSeeder(DataSource dataSource, SeedProperties props) {
        this.dataSource = dataSource;
        this.props = props;
    }

    public SeedReport seed() throws SQLException {
        long start = System.nanoTime();
        GeneratedCatalog catalog = new MetadataGenerator(props, new SplittableRandom(props.randomSeed())).generate();
        ProductGenerator products = new ProductGenerator(props, catalog, OffsetDateTime.now(ZoneOffset.UTC));

        long values;
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                writeMetadata(connection, catalog);
                writeProducts(connection, products);
                values = writeValues(connection, products);
                resetSequences(connection);
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            }
            connection.setAutoCommit(true);
            try (Statement statement = connection.createStatement()) {
                // Fresh statistics, otherwise the planner sees empty tables and picks bad plans for the first queries.
                statement.execute("ANALYZE");
            }
        }

        var report = new SeedReport(catalog.categories().size(), catalog.attributes().size(),
                catalog.dictionaries().values().stream().mapToInt(d -> d.values().size()).sum(),
                props.products(), values, (System.nanoTime() - start) / 1_000_000);
        log.info("Seed finished: {}", report);
        return report;
    }

    private void writeMetadata(Connection connection, GeneratedCatalog catalog) throws SQLException {
        try (var copy = new PgCopyWriter(connection, "category", "id", "parent_id", "name")) {
            for (Category c : catalog.categories()) {
                copy.row(c.id(), c.parentId(), c.name());
            }
        }
        try (var copy = new PgCopyWriter(connection, "attribute", "id", "code", "name", "type", "multi_valued")) {
            for (Attribute a : catalog.attributes()) {
                copy.row(a.id(), a.code(), a.name(), a.type().name(), a.multiValued());
            }
        }
        try (var copy = new PgCopyWriter(connection, "category_attribute", "category_id", "attribute_id", "required")) {
            for (CategoryAttributeBinding b : catalog.bindings()) {
                copy.row(b.categoryId(), b.attributeId(), b.required());
            }
        }
        try (var copy = new PgCopyWriter(connection, "dictionary_value",
                "id", "attribute_id", "value", "value_normalized")) {
            for (var entry : catalog.dictionaries().entrySet()) {
                List<String> values = entry.getValue().values();
                for (int i = 0; i < values.size(); i++) {
                    copy.row(entry.getValue().idAt(i), entry.getKey(), values.get(i), DictionaryText.normalize(values.get(i)));
                }
            }
        }
        log.info("Seed: metadata loaded ({} categories, {} attributes)",
                catalog.categories().size(), catalog.attributes().size());
    }

    private void writeProducts(Connection connection, ProductGenerator generator) throws SQLException {
        try (var copy = new PgCopyWriter(connection, "product",
                "id", "ean", "name", "category_id", "status", "version", "created_at", "updated_at")) {
            for (long id = 1; id <= props.products(); id++) {
                var p = generator.generate(id);
                copy.row(p.id(), p.ean(), p.name(), p.categoryId(), p.status().name(), 0, p.createdAt(), p.updatedAt());
                if (id % PROGRESS_EVERY == 0) {
                    log.info("Seed: {} / {} products", id, props.products());
                }
            }
        }
    }

    /** Second pass: regenerates each product deterministically and streams only its values. */
    private long writeValues(Connection connection, ProductGenerator generator) throws SQLException {
        try (var copy = new PgCopyWriter(connection, "product_attribute_value",
                "product_id", "attribute_id", "position", "text_value", "number_value", "bool_value",
                "dictionary_value_id")) {
            for (long id = 1; id <= props.products(); id++) {
                var p = generator.generate(id);
                for (var entry : p.values().entrySet()) {
                    List<TypedValue> values = entry.getValue();
                    for (int position = 0; position < values.size(); position++) {
                        writeValue(copy, id, entry.getKey(), position, values.get(position));
                    }
                }
                if (id % PROGRESS_EVERY == 0) {
                    log.info("Seed: values of {} / {} products ({} rows)", id, props.products(), copy.rows());
                }
            }
            return copy.rows();
        }
    }

    private static void writeValue(PgCopyWriter copy, long productId, long attributeId, int position, TypedValue value)
            throws SQLException {
        switch (value) {
            case TypedValue.Text(String text) -> copy.row(productId, attributeId, position, text, null, null, null);
            case TypedValue.Numeric(BigDecimal number) ->
                    copy.row(productId, attributeId, position, null, number.toPlainString(), null, null);
            case TypedValue.Bool(boolean bool) -> copy.row(productId, attributeId, position, null, null, bool, null);
            case TypedValue.DictionaryRef(long id) -> copy.row(productId, attributeId, position, null, null, null, id);
        }
    }

    /** Ids were set explicitly, so identity sequences must continue after the highest one. */
    private static void resetSequences(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            for (String table : List.of("category", "attribute", "dictionary_value", "product")) {
                statement.execute("SELECT setval(pg_get_serial_sequence('" + table + "', 'id'), "
                        + "(SELECT coalesce(max(id), 0) + 1 FROM " + table + "), false)");
            }
        }
    }

    public record SeedReport(int categories, int attributes, int dictionaryValues, int products, long values,
                             long millis) {
    }
}
