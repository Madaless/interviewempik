package pl.catalog.schema;

/** A node of the category tree; {@code parentId} is null for roots. */
public record Category(long id, Long parentId, String name) {
}
