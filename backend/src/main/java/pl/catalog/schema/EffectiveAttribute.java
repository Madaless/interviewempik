package pl.catalog.schema;

/**
 * An attribute as it applies to a concrete category, after inheritance has been resolved.
 *
 * @param definedInCategoryId the category (the product's own or an ancestor) that introduced the attribute;
 *                            the UI shows it so users understand where a requirement comes from
 */
public record EffectiveAttribute(Attribute attribute, boolean required, long definedInCategoryId) {

    public long attributeId() {
        return attribute.id();
    }
}
