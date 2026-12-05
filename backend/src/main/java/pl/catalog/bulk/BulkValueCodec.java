package pl.catalog.bulk;

import pl.catalog.product.TypedValue;
import pl.catalog.schema.AttributeType;

import java.math.BigDecimal;

/** Stores validated values of a job as text (bulk_job.values_text), interpreted by the attribute type. */
final class BulkValueCodec {

    private BulkValueCodec() {
    }

    static String encode(TypedValue value) {
        return switch (value) {
            case TypedValue.Text(String text) -> text;
            case TypedValue.Numeric(BigDecimal number) -> number.toPlainString();
            case TypedValue.Bool(boolean bool) -> Boolean.toString(bool);
            case TypedValue.DictionaryRef(long id) -> Long.toString(id);
        };
    }

    static TypedValue decode(String text, AttributeType type) {
        return switch (type) {
            case TEXT -> new TypedValue.Text(text);
            case NUMBER -> new TypedValue.Numeric(new BigDecimal(text));
            case BOOLEAN -> new TypedValue.Bool(Boolean.parseBoolean(text));
            case DICTIONARY -> new TypedValue.DictionaryRef(Long.parseLong(text));
        };
    }
}
