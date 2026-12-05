package pl.catalog.product;

import java.util.List;
import java.util.Map;

/** Product data that passed validation: values are typed, de-duplicated and applicable to the category. */
public record ValidatedProduct(String ean, String name, long categoryId, ProductStatus status,
                               Map<Long, List<TypedValue>> values) {

    public ValidatedProduct {
        values = Map.copyOf(values);
    }
}
