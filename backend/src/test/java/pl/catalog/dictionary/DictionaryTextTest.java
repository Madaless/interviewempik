package pl.catalog.dictionary;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DictionaryTextTest {

    @Test
    void cleanTrimsAndCollapsesWhitespaceButKeepsCase() {
        assertThat(DictionaryText.clean("  Wydawnictwo \t  Znak \n")).isEqualTo("Wydawnictwo Znak");
    }

    @Test
    void valuesDifferingInCaseAndSpacingNormalizeToTheSameKey() {
        assertThat(DictionaryText.normalize(" ZNAK  Horyzont")).isEqualTo(DictionaryText.normalize("znak horyzont"));
    }

    @Test
    void composedAndDecomposedPolishLettersAreTheSame() {
        String composed = "Łódź";          // Łódź, precomposed
        String decomposed = "Łódź";      // Ł + o + combining acute, z + combining acute

        assertThat(DictionaryText.normalize(decomposed)).isEqualTo(DictionaryText.normalize(composed));
    }

    @Test
    void nullBecomesEmpty() {
        assertThat(DictionaryText.clean(null)).isEmpty();
    }
}
