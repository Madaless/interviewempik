package pl.catalog.schema;

public record Attribute(long id, String code, String name, AttributeType type, boolean multiValued) {
}
