package pl.catalog.product;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import pl.catalog.IntegrationTest;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.catalog.TestCatalog.ean;

class ProductListApiTest extends IntegrationTest {

    static final OffsetDateTime BASE = OffsetDateTime.of(2026, 1, 1, 12, 0, 0, 0, ZoneOffset.UTC);

    long zbrodnia, lalka, lato, gazeta;

    @BeforeEach
    void products() {
        // Inserted directly to control updated_at; newest first: Gazeta, Lato, Lalka, Zbrodnia.
        zbrodnia = insert(1, "Zbrodnia i kara", catalog.crime(), "ACTIVE", 1);
        lalka = insert(2, "Lalka", catalog.literature(), "DRAFT", 2);
        lato = insert(3, "Łatwe lato", catalog.books(), "DRAFT", 3);
        gazeta = insert(4, "Gazeta Codzienna", catalog.press(), "ACTIVE", 4);

        value(zbrodnia, catalog.author(), "text_value", "Fiodor Dostojewski");
        value(zbrodnia, catalog.publisher(), "dictionary_value_id", catalog.publisherZnak());
        value(lalka, catalog.publisher(), "dictionary_value_id", catalog.publisherZnak());
        value(lato, catalog.publisher(), "dictionary_value_id", catalog.publisherWydawnictwoLiterackie());
    }

    @Test
    void defaultsToMostRecentlyModifiedFirst() {
        var result = list("");

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$.items[*].id")
                .asArray().containsExactly((int) gazeta, (int) lato, (int) lalka, (int) zbrodnia);
        assertThat(result).bodyJson().extractingPath("$.totalElements").isEqualTo(4);
    }

    @Test
    void returnsFullCategoryPathAndCompleteness() {
        var result = list("q=zbrodnia");

        assertThat(result).bodyJson().extractingPath("$.items[0].categoryPath")
                .isEqualTo("Książki > Literatura > Kryminał");
        assertThat(result).bodyJson().extractingPath("$.items[0].completeness.filled").isEqualTo(2);
        assertThat(result).bodyJson().extractingPath("$.items[0].completeness.required").isEqualTo(2);
    }

    @Test
    void categoryFilterIncludesSubcategories() {
        assertThat(list("categoryId=" + catalog.books())).bodyJson().extractingPath("$.items[*].id")
                .asArray().containsExactlyInAnyOrder((int) zbrodnia, (int) lalka, (int) lato);
        assertThat(list("categoryId=" + catalog.crime())).bodyJson().extractingPath("$.items[*].id")
                .asArray().containsExactly((int) zbrodnia);
    }

    @Test
    void searchesNameFragmentCaseInsensitively() {
        assertThat(list("q=ZBRODN")).bodyJson().extractingPath("$.items[*].id")
                .asArray().containsExactly((int) zbrodnia);
    }

    @Test
    void digitsSearchByEanPrefix() {
        String prefix = ean(3).substring(0, 12);

        assertThat(list("q=" + prefix)).bodyJson().extractingPath("$.items[*].id")
                .asArray().containsExactly((int) lato);
    }

    @Test
    void filtersByStatus() {
        assertThat(list("status=DRAFT")).bodyJson().extractingPath("$.items[*].id")
                .asArray().containsExactlyInAnyOrder((int) lalka, (int) lato);
    }

    @Test
    void filtersByDictionaryValue() {
        var result = list("attributeId=%d&dictionaryValueId=%d".formatted(catalog.publisher(), catalog.publisherZnak()));

        assertThat(result).bodyJson().extractingPath("$.items[*].id")
                .asArray().containsExactlyInAnyOrder((int) zbrodnia, (int) lalka);
    }

    @Test
    void combinesFilters() {
        var result = list("categoryId=%d&status=DRAFT&dictionaryValueId=%d"
                .formatted(catalog.books(), catalog.publisherZnak()));

        assertThat(result).bodyJson().extractingPath("$.items[*].id").asArray().containsExactly((int) lalka);
    }

    @Test
    void sortsByNameWithPolishCollation() {
        assertThat(list("sort=name,asc")).bodyJson().extractingPath("$.items[*].name")
                .asArray().containsExactly("Gazeta Codzienna", "Lalka", "Łatwe lato", "Zbrodnia i kara");
    }

    @Test
    void nameSearchSortedByNameUsesTheTrigramPathAndKeepsOrder() {
        insert(5, "Lato w Lalkowie", catalog.books(), "DRAFT", 5);

        assertThat(list("q=lal&sort=name,desc")).bodyJson().extractingPath("$.items[*].name")
                .asArray().containsExactly("Lato w Lalkowie", "Lalka");
    }

    @Test
    void paginates() {
        var result = list("size=3&page=1");

        assertThat(result).bodyJson().extractingPath("$.items[*].id").asArray().containsExactly((int) zbrodnia);
        assertThat(result).bodyJson().extractingPath("$.totalPages").isEqualTo(2);
    }

    @Test
    void rejectsInvalidParameters() {
        var result = list("sort=price,asc&size=500");

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).bodyJson().extractingPath("$.errors[*].field").asArray().containsExactlyInAnyOrder("sort");
        assertThat(list("size=500")).bodyJson().extractingPath("$.errors[*].field").asArray().containsExactly("size");
    }

    @Test
    void rejectsDictionaryValueFromAnotherAttribute() {
        var result = list("attributeId=%d&dictionaryValueId=%d".formatted(catalog.brand(), catalog.publisherZnak()));

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
    }

    @Test
    void searchTreatsLikeWildcardsLiterally() {
        assertThat(list("q=%25_%25")).bodyJson().extractingPath("$.totalElements").isEqualTo(0);
    }

    private MvcTestResult list(String query) {
        return mvc.get().uri("/api/products?" + query).exchange();
    }

    private long insert(int n, String name, long categoryId, String status, int hoursAfterBase) {
        return jdbc.queryForObject("""
                INSERT INTO product (ean, name, category_id, status, updated_at) VALUES (?, ?, ?, ?, ?) RETURNING id""",
                Long.class, ean(n), name, categoryId, status, BASE.plusHours(hoursAfterBase));
    }

    private void value(long productId, long attributeId, String column, Object value) {
        jdbc.update("INSERT INTO product_attribute_value (product_id, attribute_id, position, " + column
                + ") VALUES (?, ?, 0, ?)", productId, attributeId, value);
    }
}
