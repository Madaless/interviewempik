package pl.catalog.seed;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import pl.catalog.IntegrationTest;
import pl.catalog.product.Ean;
import pl.catalog.product.ProductRepository;
import pl.catalog.product.ProductRules;
import pl.catalog.schema.CatalogSchema;

import javax.sql.DataSource;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Runs the generator at a small scale and checks that the data it produces respects the business rules. */
class CatalogSeederTest extends IntegrationTest {

    static final SeedProperties SMALL = new SeedProperties(true, 7, 2_000, 60, 6, 80, 3_000, 0.75, 0.85);

    @Autowired
    DataSource dataSource;

    @Autowired
    ProductRepository productRepository;

    @Test
    void generatesRequestedVolumeAndRespectsTheActiveInvariant() throws Exception {
        jdbc.execute("TRUNCATE product_attribute_value, product, dictionary_value, category_attribute, attribute, category "
                + "RESTART IDENTITY CASCADE");

        var report = new CatalogSeeder(dataSource, SMALL).seed();
        schemaProvider.reload();
        CatalogSchema schema = schemaProvider.get();

        assertThat(report.categories()).isEqualTo(60);
        assertThat(report.attributes()).isEqualTo(80);
        assertThat(report.dictionaryValues()).isEqualTo(3_000);
        assertThat(count("product")).isEqualTo(2_000);
        assertThat((double) report.values() / report.products()).isBetween(8.0, 30.0);

        // Every ACTIVE product has all required attributes, inherited ones included.
        List<Long> activeIds = jdbc.queryForList("SELECT id FROM product WHERE status = 'ACTIVE'", Long.class);
        assertThat(activeIds).isNotEmpty();
        Map<Long, Long> categoryOf = jdbc.query("SELECT id, category_id FROM product", rs -> {
            Map<Long, Long> map = new java.util.HashMap<>();
            while (rs.next()) {
                map.put(rs.getLong(1), rs.getLong(2));
            }
            return map;
        });
        var values = productRepository.findValues(activeIds);
        assertThat(activeIds).allSatisfy(id -> assertThat(ProductRules.completeness(
                schema.effectiveAttributes(categoryOf.get(id)), values.getOrDefault(id, Map.of())).isComplete())
                .as("product %d is ACTIVE and complete", id).isTrue());

        // Some drafts are incomplete, otherwise the completeness column would be boring.
        assertThat(count("product WHERE status = 'DRAFT'")).isPositive();

        assertThat(jdbc.queryForList("SELECT ean FROM product", String.class)).allMatch(Ean::isValid);
        assertThat(schema.categories()).allSatisfy(c -> assertThat(schema.path(c.id())).hasSizeLessThanOrEqualTo(6));
        assertThat(schema.categories()).anySatisfy(c -> assertThat(schema.path(c.id()).size()).isGreaterThanOrEqualTo(4));

        // Ids were loaded explicitly; inserting through the application must still work afterwards.
        assertThat(jdbc.queryForObject("INSERT INTO category (name) VALUES ('Nowa') RETURNING id", Long.class))
                .isEqualTo(61L);
    }

    @Test
    void isDeterministicForTheSameSeed() {
        var catalog = new GeneratedCatalog[2];
        for (int i = 0; i < 2; i++) {
            catalog[i] = new MetadataGenerator(SMALL, new java.util.SplittableRandom(SMALL.randomSeed())).generate();
        }
        var first = new ProductGenerator(SMALL, catalog[0], java.time.OffsetDateTime.MIN.plusYears(3000));
        var second = new ProductGenerator(SMALL, catalog[1], java.time.OffsetDateTime.MIN.plusYears(3000));

        assertThat(catalog[0].categories()).isEqualTo(catalog[1].categories());
        assertThat(first.generate(123)).isEqualTo(second.generate(123));
    }

    private long count(String from) {
        return jdbc.queryForObject("SELECT count(*) FROM " + from, Long.class);
    }
}
