package pl.catalog.schema;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
class CatalogSchemaRepository {

    private final JdbcTemplate jdbc;

    CatalogSchemaRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    List<Category> findAllCategories() {
        return jdbc.query("SELECT id, parent_id, name FROM category",
                (rs, i) -> new Category(rs.getLong("id"), rs.getObject("parent_id", Long.class), rs.getString("name")));
    }

    List<Attribute> findAllAttributes() {
        return jdbc.query("SELECT id, code, name, type, multi_valued FROM attribute",
                (rs, i) -> new Attribute(
                        rs.getLong("id"),
                        rs.getString("code"),
                        rs.getString("name"),
                        AttributeType.valueOf(rs.getString("type")),
                        rs.getBoolean("multi_valued")));
    }

    List<CategoryAttributeBinding> findAllBindings() {
        return jdbc.query("SELECT category_id, attribute_id, required FROM category_attribute",
                (rs, i) -> new CategoryAttributeBinding(
                        rs.getLong("category_id"), rs.getLong("attribute_id"), rs.getBoolean("required")));
    }
}
