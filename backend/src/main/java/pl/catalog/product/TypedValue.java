package pl.catalog.product;

import java.math.BigDecimal;

/** A single, already validated attribute value; maps 1:1 to the typed columns of product_attribute_value. */
public sealed interface TypedValue {

    record Text(String value) implements TypedValue {
    }

    record Numeric(BigDecimal value) implements TypedValue {
        public Numeric {
            // 5, 5.0 and 5.00 are the same value: normalize so equality (and de-duplication) works.
            value = value.stripTrailingZeros();
        }
    }

    record Bool(boolean value) implements TypedValue {
    }

    record DictionaryRef(long dictionaryValueId) implements TypedValue {
    }
}
