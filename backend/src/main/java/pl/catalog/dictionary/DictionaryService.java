package pl.catalog.dictionary;

import org.springframework.stereotype.Service;
import pl.catalog.common.NotFoundException;
import pl.catalog.common.ValidationException;
import pl.catalog.schema.Attribute;
import pl.catalog.schema.AttributeType;
import pl.catalog.schema.CatalogSchemaProvider;

import java.util.List;

@Service
public class DictionaryService {

    static final int MAX_VALUE_LENGTH = 300;
    static final int MAX_SEARCH_LIMIT = 50;

    private final DictionaryRepository repository;
    private final CatalogSchemaProvider schemaProvider;

    DictionaryService(DictionaryRepository repository, CatalogSchemaProvider schemaProvider) {
        this.repository = repository;
        this.schemaProvider = schemaProvider;
    }

    public List<DictionaryValue> search(long attributeId, String query, int limit) {
        requireDictionaryAttribute(attributeId);
        int boundedLimit = Math.clamp(limit, 1, MAX_SEARCH_LIMIT);
        return repository.search(attributeId, DictionaryText.normalize(query), boundedLimit);
    }

    public DictionaryValue get(long attributeId, long valueId) {
        DictionaryValue value = repository.findByIds(List.of(valueId)).get(valueId);
        if (value == null || value.attributeId() != attributeId) {
            throw new NotFoundException("Wartość słownika " + valueId + " nie istnieje.");
        }
        return value;
    }

    /**
     * Adds a value straight from the product form. Idempotent: if an equal value already exists
     * (ignoring case and whitespace) it is returned instead, so the user simply gets it selected.
     */
    public GetOrCreateResult getOrCreate(long attributeId, String rawValue) {
        requireDictionaryAttribute(attributeId);
        String value = DictionaryText.clean(rawValue);
        if (value.isEmpty()) {
            throw ValidationException.of("value", "Wartość nie może być pusta.");
        }
        if (value.length() > MAX_VALUE_LENGTH) {
            throw ValidationException.of("value", "Wartość może mieć najwyżej " + MAX_VALUE_LENGTH + " znaków.");
        }
        String normalized = DictionaryText.normalize(value);

        return repository.insertIfAbsent(attributeId, value, normalized)
                .map(created -> new GetOrCreateResult(created, true))
                // Conflict: the value existed already, possibly inserted by a concurrent request a moment ago.
                .orElseGet(() -> new GetOrCreateResult(
                        repository.findByNormalized(attributeId, normalized).orElseThrow(), false));
    }

    private void requireDictionaryAttribute(long attributeId) {
        Attribute attribute = schemaProvider.get().attribute(attributeId)
                .orElseThrow(() -> new NotFoundException("Atrybut " + attributeId + " nie istnieje."));
        if (attribute.type() != AttributeType.DICTIONARY) {
            throw new NotFoundException("Atrybut " + attribute.code() + " nie ma słownika.");
        }
    }

    public record GetOrCreateResult(DictionaryValue value, boolean created) {
    }
}
