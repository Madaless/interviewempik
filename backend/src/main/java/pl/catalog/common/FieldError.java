package pl.catalog.common;

/**
 * A validation problem tied to a form field.
 *
 * @param field path understood by the UI: {@code ean}, {@code name}, {@code categoryId}, {@code status}
 *              or {@code attributes.<attributeId>}
 * @param message user-facing message (Polish, shown directly next to the field)
 */
public record FieldError(String field, String message) {

    public static String attributeField(long attributeId) {
        return "attributes." + attributeId;
    }
}
