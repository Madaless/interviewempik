package pl.catalog.seed;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import pl.catalog.schema.CatalogSchemaProvider;

import javax.sql.DataSource;

/**
 * Seeds the database on startup when {@code catalog.seed.enabled=true} (set in docker-compose).
 *
 * <p>Only runs against an empty catalog, so restarting the application never touches existing data.
 * To regenerate: {@code docker compose down -v && docker compose up}.
 */
@Component
@ConditionalOnProperty(name = "catalog.seed.enabled", havingValue = "true")
@EnableConfigurationProperties(SeedProperties.class)
class SeedRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SeedRunner.class);

    private final DataSource dataSource;
    private final JdbcTemplate jdbc;
    private final SeedProperties props;
    private final CatalogSchemaProvider schemaProvider;

    SeedRunner(DataSource dataSource, JdbcTemplate jdbc, SeedProperties props, CatalogSchemaProvider schemaProvider) {
        this.dataSource = dataSource;
        this.jdbc = jdbc;
        this.props = props;
        this.schemaProvider = schemaProvider;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM category)", Boolean.class))) {
            log.info("Seed skipped: catalog is not empty");
            return;
        }
        log.info("Seeding catalog: {} products, {} categories, {} attributes, {} dictionary values",
                props.products(), props.categories(), props.attributes(), props.dictionaryValues());
        new CatalogSeeder(dataSource, props).seed();
        schemaProvider.reload();
    }
}
