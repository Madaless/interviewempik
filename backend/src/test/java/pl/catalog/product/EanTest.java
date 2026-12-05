package pl.catalog.product;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class EanTest {

    @ParameterizedTest
    @ValueSource(strings = {"5901234123457", "4006381333931", "96385074", "00000000"})
    void acceptsValidEan8AndEan13(String ean) {
        assertThat(Ean.isValid(ean)).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "5901234123458",   // wrong check digit
            "96385075",        // wrong check digit (EAN-8)
            "590123412345",    // 12 digits
            "59012341234570",  // 14 digits
            "59012341234a7",   // letter
            " 5901234123457"   // whitespace is the caller's job to strip
    })
    void rejectsInvalidEan(String ean) {
        assertThat(Ean.isValid(ean)).isFalse();
    }
}
