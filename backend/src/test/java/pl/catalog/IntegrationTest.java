package pl.catalog;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import pl.catalog.schema.CatalogSchemaProvider;

/**
 * Base for API tests: full application against a real PostgreSQL (Testcontainers).
 * Each test starts from an empty catalog with the small {@link TestCatalog} fixture loaded.
 */
@SpringBootTest(properties = {
        // Tests drive the bulk worker themselves; tiny batches make multi-batch jobs cheap to test.
        "catalog.bulk.worker.enabled=false",
        "catalog.bulk.batch-size=2"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public abstract class IntegrationTest {

    @Autowired
    protected MockMvcTester mvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected CatalogSchemaProvider schemaProvider;

    protected TestCatalog catalog;

    @BeforeEach
    void resetDatabase() {
        jdbc.execute("""
                TRUNCATE bulk_job_item, bulk_job, product_attribute_value, product, dictionary_value,
                         category_attribute, attribute, category
                RESTART IDENTITY CASCADE""");
        catalog = TestCatalog.create(jdbc);
        schemaProvider.reload();
    }
}
