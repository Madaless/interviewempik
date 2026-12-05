package pl.catalog.product;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.catalog.common.ConflictException;
import pl.catalog.common.NotFoundException;
import pl.catalog.common.ValidationException;
import pl.catalog.dictionary.DictionaryLookup;
import pl.catalog.dictionary.DictionaryValue;
import pl.catalog.schema.CatalogSchema;
import pl.catalog.schema.CatalogSchemaProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class ProductService {

    private static final String EAN_TAKEN = "Produkt o tym EAN już istnieje.";

    private final ProductRepository repository;
    private final ProductValidator validator;
    private final CatalogSchemaProvider schemaProvider;
    private final DictionaryLookup dictionaryLookup;

    ProductService(ProductRepository repository, ProductValidator validator,
                   CatalogSchemaProvider schemaProvider, DictionaryLookup dictionaryLookup) {
        this.repository = repository;
        this.validator = validator;
        this.schemaProvider = schemaProvider;
        this.dictionaryLookup = dictionaryLookup;
    }

    @Transactional(readOnly = true)
    public ProductResponse get(long id) {
        ProductRow row = repository.findById(id).orElseThrow(() -> notFound(id));
        return toResponse(row, repository.findValues(id));
    }

    @Transactional
    public ProductResponse create(ProductCommand command) {
        ValidatedProduct product = validator.validate(command, schemaProvider.get());
        if (repository.isEanTaken(product.ean(), null)) {
            throw ValidationException.of("ean", EAN_TAKEN);
        }
        ProductRow row;
        try {
            row = repository.insert(product);
        } catch (DuplicateKeyException e) {
            // Lost a race with a concurrent create of the same EAN; the unique constraint is the real guard.
            throw ValidationException.of("ean", EAN_TAKEN);
        }
        repository.replaceValues(row.id(), product.values());
        return toResponse(row, product.values());
    }

    /**
     * @param expectedVersion the version the client loaded; if someone saved in the meantime (another user or a
     *                        bulk change), the update is rejected with 409 and the current state, never overwritten
     */
    @Transactional
    public ProductResponse update(long id, Long expectedVersion, ProductCommand command) {
        if (expectedVersion == null) {
            throw ValidationException.of("version", "Brak wersji produktu.");
        }
        ProductRow existing = repository.findById(id).orElseThrow(() -> notFound(id));
        // Cheap early check so a stale form gets the conflict (the more important message) before validation errors.
        if (existing.version() != expectedVersion) {
            throw conflict(existing);
        }

        ValidatedProduct product = validator.validate(command, schemaProvider.get());
        if (repository.isEanTaken(product.ean(), id)) {
            throw ValidationException.of("ean", EAN_TAKEN);
        }
        ProductRow updated;
        try {
            // The version condition in the UPDATE is what actually closes the race window after the check above.
            updated = repository.update(id, expectedVersion, product)
                    .orElseThrow(() -> conflict(repository.findById(id).orElseThrow(() -> notFound(id))));
        } catch (DuplicateKeyException e) {
            throw ValidationException.of("ean", EAN_TAKEN);
        }
        repository.replaceValues(id, product.values());
        return toResponse(updated, product.values());
    }

    private ConflictException conflict(ProductRow current) {
        return new ConflictException("VERSION_CONFLICT",
                "Produkt został w międzyczasie zmieniony przez kogoś innego.",
                toResponse(current, repository.findValues(current.id())));
    }

    private ProductResponse toResponse(ProductRow row, Map<Long, List<TypedValue>> values) {
        CatalogSchema schema = schemaProvider.get();
        Map<Long, DictionaryValue> labels = dictionaryLookup.findByIds(values.values().stream()
                .flatMap(List::stream)
                .filter(v -> v instanceof TypedValue.DictionaryRef)
                .map(v -> ((TypedValue.DictionaryRef) v).dictionaryValueId())
                .toList());

        List<ProductResponse.AttributeValues> attributes = new ArrayList<>();
        values.forEach((attributeId, attributeValues) -> attributes.add(new ProductResponse.AttributeValues(
                attributeId, attributeValues.stream().map(v -> toJsonValue(v, labels)).toList())));

        return new ProductResponse(
                row.id(), row.ean(), row.name(), row.categoryId(), schema.pathLabel(row.categoryId()),
                row.status(), row.version(), row.createdAt(), row.updatedAt(),
                ProductRules.completeness(schema.effectiveAttributes(row.categoryId()), values),
                attributes);
    }

    private static Object toJsonValue(TypedValue value, Map<Long, DictionaryValue> labels) {
        return switch (value) {
            case TypedValue.Text(String text) -> text;
            case TypedValue.Numeric(var number) -> number;
            case TypedValue.Bool(boolean bool) -> bool;
            case TypedValue.DictionaryRef(long id) -> new ProductResponse.DictionaryValueRef(
                    id, labels.containsKey(id) ? labels.get(id).value() : null);
        };
    }

    private static NotFoundException notFound(long id) {
        return new NotFoundException("Produkt " + id + " nie istnieje.");
    }
}
