package pl.catalog.product;

/**
 * Product list filters, shared by the list view and by bulk changes ("all products matching the filters"),
 * so both always see exactly the same set of products.
 *
 * @param query             fragment of the name, or an EAN prefix when it consists of digits only
 * @param categoryId        category including all of its subcategories
 * @param attributeId       dictionary attribute of {@code dictionaryValueId}; optional, used for validation
 * @param dictionaryValueId products having this dictionary value, e.g. "all products of publisher X"
 */
public record ProductFilter(String query, Long categoryId, ProductStatus status, Long attributeId,
                            Long dictionaryValueId) {

    public static ProductFilter none() {
        return new ProductFilter(null, null, null, null, null);
    }
}
