package pl.catalog.product;

import org.junit.jupiter.api.Test;
import pl.catalog.common.FieldError;
import pl.catalog.common.ValidationException;
import pl.catalog.dictionary.DictionaryLookup;
import pl.catalog.dictionary.DictionaryValue;
import pl.catalog.product.ProductCommand.AttributeInput;
import pl.catalog.schema.Attribute;
import pl.catalog.schema.AttributeType;
import pl.catalog.schema.CatalogSchema;
import pl.catalog.schema.Category;
import pl.catalog.schema.CategoryAttributeBinding;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class ProductValidatorTest {

    static final long BOOKS = 1, CRIME = 2, PRESS = 3;
    static final long AUTHOR = 10, PUBLISHER = 11, PAGES = 12, HARDCOVER = 13, BRAND = 14;
    static final long ZNAK = 100, ACME_BRAND = 200;
    static final String EAN = "5901234123457";

    final CatalogSchema schema = new CatalogSchema(
            List.of(new Category(BOOKS, null, "Książki"),
                    new Category(CRIME, BOOKS, "Kryminał"),
                    new Category(PRESS, null, "Prasa")),
            List.of(new Attribute(AUTHOR, "author", "Autor", AttributeType.TEXT, true),
                    new Attribute(PUBLISHER, "publisher", "Wydawnictwo", AttributeType.DICTIONARY, false),
                    new Attribute(PAGES, "pages", "Liczba stron", AttributeType.NUMBER, false),
                    new Attribute(HARDCOVER, "hardcover", "Twarda oprawa", AttributeType.BOOLEAN, false),
                    new Attribute(BRAND, "brand", "Marka", AttributeType.DICTIONARY, false)),
            List.of(new CategoryAttributeBinding(BOOKS, AUTHOR, true),
                    new CategoryAttributeBinding(BOOKS, PUBLISHER, true),
                    new CategoryAttributeBinding(CRIME, PAGES, false),
                    new CategoryAttributeBinding(CRIME, HARDCOVER, false),
                    new CategoryAttributeBinding(PRESS, BRAND, false)));

    final DictionaryLookup lookup = ids -> Map.of(
                    ZNAK, new DictionaryValue(ZNAK, PUBLISHER, "Znak"),
                    ACME_BRAND, new DictionaryValue(ACME_BRAND, BRAND, "Acme")).entrySet().stream()
            .filter(e -> ids.contains(e.getKey()))
            .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));

    final ProductValidator validator = new ProductValidator(lookup);

    @Test
    void completeActiveProductWithInheritedAttributesIsValid() {
        var result = validator.validate(command(ProductStatus.ACTIVE, CRIME,
                attr(AUTHOR, "Jan Kowalski", "Anna Nowak"),
                attr(PUBLISHER, ZNAK),
                attr(PAGES, 320),
                attr(HARDCOVER, true)), schema);

        assertThat(result.values()).containsOnlyKeys(AUTHOR, PUBLISHER, PAGES, HARDCOVER);
        assertThat(result.values().get(PAGES)).containsExactly(new TypedValue.Numeric(new BigDecimal("320")));
        assertThat(result.values().get(PUBLISHER)).containsExactly(new TypedValue.DictionaryRef(ZNAK));
    }

    @Test
    void draftMayMissRequiredAttributes() {
        var result = validator.validate(command(ProductStatus.DRAFT, CRIME, attr(PAGES, 100)), schema);

        assertThat(result.status()).isEqualTo(ProductStatus.DRAFT);
    }

    @Test
    void activeProductMissingRequiredAttributesIsRejectedWithErrorPerMissingField() {
        var errors = errorsOf(command(ProductStatus.ACTIVE, CRIME, attr(AUTHOR, "Jan Kowalski")));

        assertThat(errors).extracting(FieldError::field)
                .containsExactlyInAnyOrder("status", "attributes." + PUBLISHER);
    }

    @Test
    void blankValuesCountAsMissing() {
        var errors = errorsOf(command(ProductStatus.ACTIVE, CRIME, attr(AUTHOR, "   "), attr(PUBLISHER, ZNAK)));

        assertThat(errors).extracting(FieldError::field).contains("attributes." + AUTHOR);
    }

    @Test
    void attributeOutsideCategoryIsRejected() {
        // BRAND belongs to "Prasa", e.g. left over after a category change.
        var errors = errorsOf(command(ProductStatus.DRAFT, CRIME, attr(BRAND, ACME_BRAND)));

        assertThat(errors).singleElement()
                .satisfies(e -> assertThat(e.field()).isEqualTo("attributes." + BRAND))
                .satisfies(e -> assertThat(e.message()).contains("nie należy do kategorii"));
    }

    @Test
    void valuesMustMatchAttributeType() {
        var errors = errorsOf(command(ProductStatus.DRAFT, CRIME,
                attr(AUTHOR, 42),
                attr(PAGES, "dużo"),
                attr(HARDCOVER, "tak")));

        assertThat(errors).extracting(FieldError::field).containsExactlyInAnyOrder(
                "attributes." + AUTHOR, "attributes." + PAGES, "attributes." + HARDCOVER);
    }

    @Test
    void numbersAcceptDecimalCommaAndNormalizeScale() {
        var result = validator.validate(command(ProductStatus.DRAFT, CRIME, attr(PAGES, "12,50")), schema);

        assertThat(result.values().get(PAGES)).containsExactly(new TypedValue.Numeric(new BigDecimal("12.5")));
    }

    @Test
    void singleValuedAttributeRejectsSeveralValues() {
        var errors = errorsOf(command(ProductStatus.DRAFT, CRIME, attr(PAGES, 100, 200)));

        assertThat(errors).extracting(FieldError::message).containsExactly("Atrybut „Liczba stron” przyjmuje jedną wartość.");
    }

    @Test
    void duplicateValuesAreCollapsed() {
        var result = validator.validate(command(ProductStatus.DRAFT, CRIME, attr(AUTHOR, "Jan", " Jan ")), schema);

        assertThat(result.values().get(AUTHOR)).containsExactly(new TypedValue.Text("Jan"));
    }

    @Test
    void dictionaryValueMustBelongToTheAttributesDictionary() {
        var errors = errorsOf(command(ProductStatus.DRAFT, CRIME, attr(PUBLISHER, ACME_BRAND)));

        assertThat(errors).extracting(FieldError::field).containsExactly("attributes." + PUBLISHER);
    }

    @Test
    void unknownDictionaryValueIsRejected() {
        var errors = errorsOf(command(ProductStatus.DRAFT, CRIME, attr(PUBLISHER, 999_999)));

        assertThat(errors).extracting(FieldError::field).containsExactly("attributes." + PUBLISHER);
    }

    @Test
    void reportsAllBasicFieldErrorsAtOnce() {
        var errors = errorsOf(new ProductCommand("123", " ", null, null, List.of()));

        assertThat(errors).extracting(FieldError::field)
                .containsExactlyInAnyOrder("ean", "name", "status", "categoryId");
    }

    @Test
    void unknownCategoryIsRejectedWithoutCheckingAttributes() {
        var errors = errorsOf(command(ProductStatus.DRAFT, 999, attr(AUTHOR, "Jan")));

        assertThat(errors).extracting(FieldError::field).containsExactly("categoryId");
    }

    private List<FieldError> errorsOf(ProductCommand command) {
        return catchThrowableOfType(ValidationException.class, () -> validator.validate(command, schema)).errors();
    }

    private static ProductCommand command(ProductStatus status, long categoryId, AttributeInput... attributes) {
        return new ProductCommand(EAN, "Produkt testowy", categoryId, status, List.of(attributes));
    }

    private static AttributeInput attr(long attributeId, Object... values) {
        return new AttributeInput(attributeId, Arrays.asList(values));
    }
}
