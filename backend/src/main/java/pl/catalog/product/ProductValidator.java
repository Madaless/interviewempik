package pl.catalog.product;

import org.springframework.stereotype.Component;
import pl.catalog.common.FieldError;
import pl.catalog.common.ValidationException;
import pl.catalog.dictionary.DictionaryLookup;
import pl.catalog.dictionary.DictionaryValue;
import pl.catalog.schema.Attribute;
import pl.catalog.schema.CatalogSchema;
import pl.catalog.schema.EffectiveAttribute;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongFunction;

import static pl.catalog.common.FieldError.attributeField;

/**
 * Turns a raw {@link ProductCommand} into a {@link ValidatedProduct} or fails with every problem found.
 *
 * <p>Checks, in order: basic fields (EAN, name, category, status), then each attribute value against the
 * attribute definition of the chosen category (applicability, type, cardinality, dictionary membership),
 * and finally the ACTIVE invariant via {@link ProductRules}.
 *
 * <p>Design decision: values of attributes the category does not define are rejected, not silently dropped.
 * A write replaces all values, so after a category change the client simply stops sending them; the UI
 * warns the user before saving which values will be lost.
 */
@Component
public class ProductValidator {

    static final int MAX_NAME_LENGTH = 300;
    static final int MAX_TEXT_LENGTH = 2000;
    private static final BigDecimal MAX_ID = BigDecimal.valueOf(Long.MAX_VALUE);

    private final DictionaryLookup dictionaryLookup;

    public ProductValidator(DictionaryLookup dictionaryLookup) {
        this.dictionaryLookup = dictionaryLookup;
    }

    public ValidatedProduct validate(ProductCommand command, CatalogSchema schema) {
        List<FieldError> errors = new ArrayList<>();

        String ean = strip(command.ean());
        if (ean.isEmpty()) {
            errors.add(new FieldError("ean", "EAN jest wymagany."));
        } else if (!Ean.isValid(ean)) {
            errors.add(new FieldError("ean", "EAN musi mieć 8 lub 13 cyfr i poprawną cyfrę kontrolną."));
        }

        String name = strip(command.name());
        if (name.isEmpty()) {
            errors.add(new FieldError("name", "Nazwa jest wymagana."));
        } else if (name.length() > MAX_NAME_LENGTH) {
            errors.add(new FieldError("name", "Nazwa może mieć najwyżej " + MAX_NAME_LENGTH + " znaków."));
        }

        if (command.status() == null) {
            errors.add(new FieldError("status", "Status jest wymagany."));
        }

        Long categoryId = command.categoryId();
        boolean categoryValid = categoryId != null && schema.category(categoryId).isPresent();
        if (categoryId == null) {
            errors.add(new FieldError("categoryId", "Kategoria jest wymagana."));
        } else if (!categoryValid) {
            errors.add(new FieldError("categoryId", "Wybrana kategoria nie istnieje."));
        }

        Map<Long, List<TypedValue>> values = Map.of();
        // Attribute checks only make sense against a known category; otherwise the category error is enough.
        if (categoryValid) {
            values = validateAttributes(command.attributes(), categoryId, schema, errors);

            if (command.status() == ProductStatus.ACTIVE) {
                var completeness = ProductRules.completeness(schema.effectiveAttributes(categoryId), values);
                if (!completeness.isComplete()) {
                    errors.add(new FieldError("status", "Produkt aktywny musi mieć uzupełnione wszystkie wymagane "
                            + "atrybuty (brakuje: " + completeness.missingAttributeIds().size() + ")."));
                    completeness.missingAttributeIds().forEach(id ->
                            errors.add(new FieldError(attributeField(id), "Pole wymagane dla produktu aktywnego.")));
                }
            }
        }

        if (!errors.isEmpty()) {
            throw new ValidationException(errors);
        }
        return new ValidatedProduct(ean, name, categoryId, command.status(), values);
    }

    private Map<Long, List<TypedValue>> validateAttributes(List<ProductCommand.AttributeInput> inputs, long categoryId,
                                                           CatalogSchema schema, List<FieldError> errors) {
        // Merge duplicates of the same attribute id; a client sending it twice is sloppy but not wrong.
        Map<Long, List<Object>> rawById = new LinkedHashMap<>();
        for (var input : inputs) {
            if (input.attributeId() == null) {
                errors.add(new FieldError("attributes", "Brak identyfikatora atrybutu."));
                continue;
            }
            rawById.computeIfAbsent(input.attributeId(), k -> new ArrayList<>()).addAll(input.values());
        }

        Map<Long, List<TypedValue>> result = new LinkedHashMap<>();
        List<Long> dictionaryIdsToCheck = new ArrayList<>();

        rawById.forEach((attributeId, rawValues) -> {
            String field = attributeField(attributeId);
            Optional<Attribute> attribute = schema.attribute(attributeId);
            if (attribute.isEmpty()) {
                errors.add(new FieldError(field, "Atrybut nie istnieje."));
                return;
            }
            Optional<EffectiveAttribute> effective = schema.effectiveAttribute(categoryId, attributeId);
            if (effective.isEmpty()) {
                errors.add(new FieldError(field, "Atrybut „" + attribute.get().name()
                        + "” nie należy do kategorii „" + schema.pathLabel(categoryId) + "”."));
                return;
            }

            List<TypedValue> parsed = parseValues(attribute.get(), rawValues, field, errors);
            if (!parsed.isEmpty()) {
                result.put(attributeId, parsed);
                dictionaryIdsToCheck.addAll(dictionaryIds(parsed));
            }
        });

        verifyDictionaryMembership(result, dictionaryIdsToCheck, errors, FieldError::attributeField);
        return result;
    }

    /**
     * Values of a single attribute outside of a whole product (bulk change): the same parsing, cardinality and
     * dictionary rules as in the product form. Empty input gives an empty list.
     */
    public List<TypedValue> validateValues(Attribute attribute, List<?> rawValues, String field) {
        List<FieldError> errors = new ArrayList<>();
        List<TypedValue> parsed = parseValues(attribute, rawValues, field, errors);
        if (errors.isEmpty()) {
            verifyDictionaryMembership(Map.of(attribute.id(), parsed), dictionaryIds(parsed), errors, id -> field);
        }
        if (!errors.isEmpty()) {
            throw new ValidationException(errors);
        }
        return parsed;
    }

    /** Parses and de-duplicates; an error for any value, or too many values, is added to {@code errors}. */
    private static List<TypedValue> parseValues(Attribute attribute, List<?> rawValues, String field,
                                                List<FieldError> errors) {
        Set<TypedValue> parsed = new LinkedHashSet<>();
        for (Object raw : rawValues) {
            parse(raw, attribute, field, errors).ifPresent(parsed::add);
        }
        if (!attribute.multiValued() && parsed.size() > 1) {
            errors.add(new FieldError(field, "Atrybut „" + attribute.name() + "” przyjmuje jedną wartość."));
            return List.of();
        }
        return List.copyOf(parsed);
    }

    private static List<Long> dictionaryIds(List<TypedValue> values) {
        return values.stream()
                .filter(v -> v instanceof TypedValue.DictionaryRef)
                .map(v -> ((TypedValue.DictionaryRef) v).dictionaryValueId())
                .toList();
    }

    /** One batch query for all dictionary ids; each must exist and belong to the dictionary of its attribute. */
    private void verifyDictionaryMembership(Map<Long, List<TypedValue>> values, List<Long> ids, List<FieldError> errors,
                                            LongFunction<String> fieldOf) {
        if (ids.isEmpty()) {
            return;
        }
        Map<Long, DictionaryValue> found = dictionaryLookup.findByIds(ids);
        values.forEach((attributeId, attributeValues) -> {
            for (TypedValue value : attributeValues) {
                if (value instanceof TypedValue.DictionaryRef(long id)) {
                    DictionaryValue dictionaryValue = found.get(id);
                    if (dictionaryValue == null || dictionaryValue.attributeId() != attributeId) {
                        errors.add(new FieldError(fieldOf.apply(attributeId),
                                "Wybrana wartość nie istnieje w słowniku tego atrybutu."));
                    }
                }
            }
        });
    }

    /** Empty input (null, blank text) means "no value" rather than an error, so cleared form fields just work. */
    private static Optional<TypedValue> parse(Object raw, Attribute attribute, String field, List<FieldError> errors) {
        if (raw == null || (raw instanceof String s && s.isBlank())) {
            return Optional.empty();
        }
        return switch (attribute.type()) {
            case TEXT -> {
                if (!(raw instanceof String text)) {
                    yield invalid(errors, field, "Wartość musi być tekstem.");
                }
                String stripped = text.strip();
                yield stripped.length() > MAX_TEXT_LENGTH
                        ? invalid(errors, field, "Tekst może mieć najwyżej " + MAX_TEXT_LENGTH + " znaków.")
                        : Optional.of(new TypedValue.Text(stripped));
            }
            case NUMBER -> toBigDecimal(raw)
                    .<TypedValue>map(TypedValue.Numeric::new)
                    .or(() -> invalid(errors, field, "Wartość „" + raw + "” nie jest liczbą."));
            case BOOLEAN -> raw instanceof Boolean b
                    ? Optional.of(new TypedValue.Bool(b))
                    : invalid(errors, field, "Wartość musi być typu tak/nie.");
            case DICTIONARY -> toBigDecimal(raw)
                    .filter(n -> n.signum() > 0 && n.stripTrailingZeros().scale() <= 0
                            && n.compareTo(MAX_ID) <= 0)
                    .<TypedValue>map(n -> new TypedValue.DictionaryRef(n.longValueExact()))
                    .or(() -> invalid(errors, field, "Niepoprawny identyfikator wartości słownikowej."));
        };
    }

    private static Optional<BigDecimal> toBigDecimal(Object raw) {
        try {
            return switch (raw) {
                case BigDecimal d -> Optional.of(d);
                case BigInteger i -> Optional.of(new BigDecimal(i));
                case Integer i -> Optional.of(BigDecimal.valueOf(i));
                case Long l -> Optional.of(BigDecimal.valueOf(l));
                // Via toString so 0.1 stays 0.1 instead of the binary expansion of the double.
                case java.lang.Number n -> Optional.of(new BigDecimal(n.toString()));
                case String s -> Optional.of(new BigDecimal(s.strip().replace(',', '.')));
                default -> Optional.empty();
            };
        } catch (NumberFormatException | ArithmeticException e) {
            return Optional.empty();
        }
    }

    private static Optional<TypedValue> invalid(List<FieldError> errors, String field, String message) {
        errors.add(new FieldError(field, message));
        return Optional.empty();
    }

    private static String strip(String value) {
        return value == null ? "" : value.strip();
    }
}
