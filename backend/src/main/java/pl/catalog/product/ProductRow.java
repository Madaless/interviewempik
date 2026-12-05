package pl.catalog.product;

import java.time.OffsetDateTime;

/** A row of the product table, without attribute values. */
public record ProductRow(long id, String ean, String name, long categoryId, ProductStatus status, long version,
                         OffsetDateTime createdAt, OffsetDateTime updatedAt) {
}
