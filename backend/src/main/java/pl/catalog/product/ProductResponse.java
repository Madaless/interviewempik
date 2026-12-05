package pl.catalog.product;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Product as returned by the API.
 *
 * <p>Attribute values are JSON primitives (string, number, boolean) except dictionary values, which are
 * returned as {@code {id, value}} so the form can render the label without a second request.
 */
public record ProductResponse(
        long id,
        String ean,
        String name,
        long categoryId,
        String categoryPath,
        ProductStatus status,
        long version,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        ProductRules.Completeness completeness,
        List<AttributeValues> attributes) {

    public record AttributeValues(long attributeId, List<Object> values) {
    }

    public record DictionaryValueRef(long id, String value) {
    }
}
