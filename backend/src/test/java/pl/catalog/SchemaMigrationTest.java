package pl.catalog;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class SchemaMigrationTest {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void migrationsCreateCoreTables() {
        List<String> tables = jdbc.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'", String.class);

        assertThat(tables).contains(
                "category", "attribute", "category_attribute",
                "dictionary_value", "product", "product_attribute_value");
    }

    @Test
    void productNamesSortWithPolishCollation() {
        List<String> sorted = jdbc.queryForList(
                "SELECT n FROM (VALUES ('Zebra'), ('Łódź'), ('Lato'), ('Mapa')) v(n) ORDER BY n COLLATE \"pl-x-icu\"",
                String.class);

        assertThat(sorted).containsExactly("Lato", "Łódź", "Mapa", "Zebra");
    }
}
