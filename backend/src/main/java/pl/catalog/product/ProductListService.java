package pl.catalog.product;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.catalog.common.FieldError;
import pl.catalog.common.ValidationException;
import pl.catalog.dictionary.DictionaryLookup;
import pl.catalog.dictionary.DictionaryValue;
import pl.catalog.schema.CatalogSchema;
import pl.catalog.schema.CatalogSchemaProvider;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class ProductListService {

    static final int DEFAULT_PAGE_SIZE = 50;
    static final int MAX_PAGE_SIZE = 100;

    private final ProductListRepository repository;
    private final CatalogSchemaProvider schemaProvider;
    private final DictionaryLookup dictionaryLookup;

    ProductListService(ProductListRepository repository, CatalogSchemaProvider schemaProvider,
                       DictionaryLookup dictionaryLookup) {
        this.repository = repository;
        this.schemaProvider = schemaProvider;
        this.dictionaryLookup = dictionaryLookup;
    }

    @Transactional(readOnly = true)
    public ProductPage list(ProductFilter filter, ProductSort sort, int page, int size) {
        List<FieldError> errors = new ArrayList<>();
        if (page < 0) {
            errors.add(new FieldError("page", "Numer strony nie może być ujemny."));
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            errors.add(new FieldError("size", "Rozmiar strony musi mieścić się w zakresie 1-" + MAX_PAGE_SIZE + "."));
        }
        validateDictionaryFilter(filter, errors);
        if (!errors.isEmpty()) {
            throw new ValidationException(errors);
        }

        CatalogSchema schema = schemaProvider.get();
        ProductFilterSql.Condition condition = ProductFilterSql.where(filter, schema);
        List<ProductRow> rows = repository.findPage(condition, sort, size, (long) page * size);
        long total = repository.count(condition);

        Map<Long, Set<Long>> filled = repository.findFilledAttributeIds(rows.stream().map(ProductRow::id).toList());
        List<ProductListItem> items = rows.stream().map(row -> new ProductListItem(
                row.id(), row.name(), row.ean(), row.categoryId(), schema.pathLabel(row.categoryId()), row.status(),
                completenessSummary(schema, row, filled.getOrDefault(row.id(), Set.of())),
                row.version(), row.updatedAt())).toList();

        return new ProductPage(items, page, size, total, (int) ((total + size - 1) / size));
    }

    private static CompletenessSummary completenessSummary(CatalogSchema schema, ProductRow row, Set<Long> filled) {
        var completeness = ProductRules.completeness(schema.effectiveAttributes(row.categoryId()), filled);
        return new CompletenessSummary(completeness.filled(), completeness.required());
    }

    /** The checks the list applies to its filters; bulk changes over "all matching products" reuse them. */
    public void validateFilter(ProductFilter filter) {
        List<FieldError> errors = new ArrayList<>();
        validateDictionaryFilter(filter, errors);
        if (!errors.isEmpty()) {
            throw new ValidationException(errors);
        }
    }

    /** A dictionary value given together with its attribute must belong to that attribute's dictionary. */
    private void validateDictionaryFilter(ProductFilter filter, List<FieldError> errors) {
        if (filter.dictionaryValueId() == null) {
            return;
        }
        DictionaryValue value = dictionaryLookup.findByIds(List.of(filter.dictionaryValueId()))
                .get(filter.dictionaryValueId());
        if (value == null) {
            errors.add(new FieldError("dictionaryValueId", "Wybrana wartość słownika nie istnieje."));
        } else if (filter.attributeId() != null && value.attributeId() != filter.attributeId()) {
            errors.add(new FieldError("dictionaryValueId", "Wartość nie należy do słownika wybranego atrybutu."));
        }
    }

    public record ProductPage(List<ProductListItem> items, int page, int size, long totalElements, int totalPages) {
    }

    public record ProductListItem(long id, String name, String ean, long categoryId, String categoryPath,
                                  ProductStatus status, CompletenessSummary completeness, long version,
                                  OffsetDateTime updatedAt) {
    }

    public record CompletenessSummary(int filled, int required) {
    }
}
