package pl.catalog;

import org.springframework.jdbc.core.JdbcTemplate;
import pl.catalog.dictionary.DictionaryText;
import pl.catalog.product.Ean;

/**
 * Minimal catalog for API tests:
 * <pre>
 * Książki            author (TEXT, multi, required), publisher (DICTIONARY, required)
 *  └ Literatura      pages (NUMBER)
 *     └ Kryminał     series (TEXT)
 * Prasa              brand (DICTIONARY)
 * </pre>
 */
public record TestCatalog(
        long books, long literature, long crime, long press,
        long author, long publisher, long pages, long series, long brand,
        long publisherZnak, long publisherWydawnictwoLiterackie, long brandAcme) {

    static TestCatalog create(JdbcTemplate jdbc) {
        long books = category(jdbc, null, "Książki");
        long literature = category(jdbc, books, "Literatura");
        long crime = category(jdbc, literature, "Kryminał");
        long press = category(jdbc, null, "Prasa");

        long author = attribute(jdbc, "author", "Autor", "TEXT", true);
        long publisher = attribute(jdbc, "publisher", "Wydawnictwo", "DICTIONARY", false);
        long pages = attribute(jdbc, "pages", "Liczba stron", "NUMBER", false);
        long series = attribute(jdbc, "series", "Seria", "TEXT", false);
        long brand = attribute(jdbc, "brand", "Marka", "DICTIONARY", false);

        bind(jdbc, books, author, true);
        bind(jdbc, books, publisher, true);
        bind(jdbc, literature, pages, false);
        bind(jdbc, crime, series, false);
        bind(jdbc, press, brand, false);

        return new TestCatalog(books, literature, crime, press, author, publisher, pages, series, brand,
                dictionaryValue(jdbc, publisher, "Znak"),
                dictionaryValue(jdbc, publisher, "Wydawnictwo Literackie"),
                dictionaryValue(jdbc, brand, "Acme"));
    }

    /** A valid EAN-13, distinct for each n. */
    public static String ean(int n) {
        String payload = "590" + String.format("%09d", n);
        return payload + Ean.checkDigit(payload);
    }

    private static long category(JdbcTemplate jdbc, Long parentId, String name) {
        return jdbc.queryForObject("INSERT INTO category (parent_id, name) VALUES (?, ?) RETURNING id",
                Long.class, parentId, name);
    }

    private static long attribute(JdbcTemplate jdbc, String code, String name, String type, boolean multi) {
        return jdbc.queryForObject(
                "INSERT INTO attribute (code, name, type, multi_valued) VALUES (?, ?, ?, ?) RETURNING id",
                Long.class, code, name, type, multi);
    }

    private static void bind(JdbcTemplate jdbc, long categoryId, long attributeId, boolean required) {
        jdbc.update("INSERT INTO category_attribute (category_id, attribute_id, required) VALUES (?, ?, ?)",
                categoryId, attributeId, required);
    }

    private static long dictionaryValue(JdbcTemplate jdbc, long attributeId, String value) {
        return jdbc.queryForObject(
                "INSERT INTO dictionary_value (attribute_id, value, value_normalized) VALUES (?, ?, ?) RETURNING id",
                Long.class, attributeId, value, DictionaryText.normalize(value));
    }
}
