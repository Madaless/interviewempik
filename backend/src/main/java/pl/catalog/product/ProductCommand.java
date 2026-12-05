package pl.catalog.product;

import java.util.List;

/**
 * Raw product data as submitted by a client, before validation.
 * Attribute values are untyped ({@code Object}) on purpose: their expected type depends on the attribute
 * definition, which is only known once the category is resolved.
 *
 * <p>Writes are full replacements: attributes not listed end up with no values.
 */
public record ProductCommand(String ean, String name, Long categoryId, ProductStatus status,
                             List<AttributeInput> attributes) {

    public ProductCommand {
        attributes = attributes == null ? List.of() : attributes;
    }

    public record AttributeInput(Long attributeId, List<Object> values) {
        public AttributeInput {
            values = values == null ? List.of() : values;
        }
    }
}
