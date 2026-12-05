package pl.catalog.schema;

/** A category declares an attribute; the declaration applies to the category and all its descendants. */
public record CategoryAttributeBinding(long categoryId, long attributeId, boolean required) {
}
