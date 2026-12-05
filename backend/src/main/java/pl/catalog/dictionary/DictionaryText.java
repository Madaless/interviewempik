package pl.catalog.dictionary;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Text normalization for dictionary values.
 *
 * <p>Two values are considered the same when they differ only in letter case, surrounding or repeated
 * whitespace, or Unicode composition (e.g. "ł" typed as a precomposed vs. decomposed character).
 * The normalized form is what the unique constraint is built on.
 */
public final class DictionaryText {

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private DictionaryText() {
    }

    /** The form stored and displayed: canonical Unicode, trimmed, single spaces. Case is preserved. */
    public static String clean(String raw) {
        if (raw == null) {
            return "";
        }
        String composed = Normalizer.normalize(raw, Normalizer.Form.NFC);
        return WHITESPACE.matcher(composed).replaceAll(" ").strip();
    }

    /** The comparison key: {@link #clean(String)} plus lower case. */
    public static String normalize(String raw) {
        return clean(raw).toLowerCase(Locale.ROOT);
    }
}
