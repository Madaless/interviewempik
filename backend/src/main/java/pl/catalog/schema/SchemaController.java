package pl.catalog.schema;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pl.catalog.common.NotFoundException;

import java.util.Comparator;
import java.util.List;

/** Read-only catalog metadata used to build filters and product forms. */
@RestController
@RequestMapping("/api")
class SchemaController {

    private final CatalogSchemaProvider schemaProvider;

    SchemaController(CatalogSchemaProvider schemaProvider) {
        this.schemaProvider = schemaProvider;
    }

    /** Flat list (~500 items); the client builds the tree from parentId. */
    @GetMapping("/categories")
    List<CategoryDto> categories() {
        CatalogSchema schema = schemaProvider.get();
        return schema.categories().stream()
                .map(c -> new CategoryDto(c.id(), c.parentId(), c.name(), schema.pathLabel(c.id())))
                .sorted(Comparator.comparing(CategoryDto::path))
                .toList();
    }

    @GetMapping("/categories/{id}/attributes")
    List<EffectiveAttributeDto> categoryAttributes(@PathVariable long id) {
        CatalogSchema schema = schemaProvider.get();
        if (schema.category(id).isEmpty()) {
            throw new NotFoundException("Kategoria " + id + " nie istnieje.");
        }
        return schema.effectiveAttributes(id).stream()
                .map(e -> EffectiveAttributeDto.of(e, schema))
                .toList();
    }

    @GetMapping("/attributes")
    List<AttributeDto> attributes(@RequestParam(required = false) AttributeType type) {
        return schemaProvider.get().attributes().stream()
                .filter(a -> type == null || a.type() == type)
                .sorted(Comparator.comparing(Attribute::name))
                .map(AttributeDto::of)
                .toList();
    }

    record CategoryDto(long id, Long parentId, String name, String path) {
    }

    record AttributeDto(long id, String code, String name, AttributeType type, boolean multiValued) {
        static AttributeDto of(Attribute a) {
            return new AttributeDto(a.id(), a.code(), a.name(), a.type(), a.multiValued());
        }
    }

    record EffectiveAttributeDto(long id, String code, String name, AttributeType type, boolean multiValued,
                                 boolean required, long definedInCategoryId, String definedInCategoryName) {
        static EffectiveAttributeDto of(EffectiveAttribute e, CatalogSchema schema) {
            Attribute a = e.attribute();
            String origin = schema.category(e.definedInCategoryId()).map(Category::name).orElse("");
            return new EffectiveAttributeDto(a.id(), a.code(), a.name(), a.type(), a.multiValued(),
                    e.required(), e.definedInCategoryId(), origin);
        }
    }
}
