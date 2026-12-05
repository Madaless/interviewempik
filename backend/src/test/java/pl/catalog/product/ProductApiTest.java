package pl.catalog.product;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import pl.catalog.IntegrationTest;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.catalog.TestCatalog.ean;

class ProductApiTest extends IntegrationTest {

    @Test
    void createsDraftAndReportsCompletenessIncludingInheritedAttributes() {
        var result = post("""
                {"ean": "%s", "name": "Zbrodnia i kara", "categoryId": %d, "status": "DRAFT",
                 "attributes": [{"attributeId": %d, "values": ["Fiodor Dostojewski"]},
                                {"attributeId": %d, "values": [550]}]}"""
                .formatted(ean(1), catalog.crime(), catalog.author(), catalog.pages()));

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).bodyJson().extractingPath("$.categoryPath").isEqualTo("Książki > Literatura > Kryminał");
        assertThat(result).bodyJson().extractingPath("$.version").isEqualTo(0);
        // Required: author + publisher, both inherited from "Książki"; only author is filled.
        assertThat(result).bodyJson().extractingPath("$.completeness.filled").isEqualTo(1);
        assertThat(result).bodyJson().extractingPath("$.completeness.required").isEqualTo(2);
        assertThat(result).bodyJson().extractingPath("$.completeness.missingAttributeIds")
                .asArray().containsExactly((int) catalog.publisher());
    }

    @Test
    void returnsDictionaryValuesWithLabels() {
        long id = createActiveCrimeBook(ean(1));

        var result = mvc.get().uri("/api/products/{id}", id).exchange();

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$.attributes[?(@.attributeId == %d)].values[0].value"
                .formatted(catalog.publisher())).asArray().containsExactly("Znak");
    }

    @Test
    void rejectsActivationWhenRequiredAttributesAreMissing() {
        var result = post("""
                {"ean": "%s", "name": "Niekompletny", "categoryId": %d, "status": "ACTIVE",
                 "attributes": [{"attributeId": %d, "values": ["Autor"]}]}"""
                .formatted(ean(1), catalog.crime(), catalog.author()));

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("VALIDATION_FAILED");
        assertThat(result).bodyJson().extractingPath("$.errors[*].field")
                .asArray().containsExactlyInAnyOrder("status", "attributes." + catalog.publisher());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM product", Long.class)).isZero();
    }

    @Test
    void activeProductCannotLoseARequiredValueOnEdit() {
        long id = createActiveCrimeBook(ean(1));

        var result = put(id, 0, """
                {"ean": "%s", "name": "Bez wydawnictwa", "categoryId": %d, "status": "ACTIVE",
                 "attributes": [{"attributeId": %d, "values": ["Autor"]}]}"""
                .formatted(ean(1), catalog.crime(), catalog.author()));

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
    }

    @Test
    void rejectsDuplicateEan() {
        createActiveCrimeBook(ean(1));

        var result = post("""
                {"ean": "%s", "name": "Kopia", "categoryId": %d, "status": "DRAFT", "attributes": []}"""
                .formatted(ean(1), catalog.crime()));

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).bodyJson().extractingPath("$.errors[0].field").isEqualTo("ean");
    }

    @Test
    void staleVersionIsRejectedWithCurrentStateInsteadOfOverwriting() {
        long id = createActiveCrimeBook(ean(1));
        // First editor saves: version 0 -> 1.
        assertThat(put(id, 0, updatedBookJson("Wersja Ani"))).hasStatusOk();

        // Second editor still has version 0 loaded.
        var result = put(id, 0, updatedBookJson("Wersja Bartka"));

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("VERSION_CONFLICT");
        assertThat(result).bodyJson().extractingPath("$.current.name").isEqualTo("Wersja Ani");
        assertThat(result).bodyJson().extractingPath("$.current.version").isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT name FROM product WHERE id = ?", String.class, id))
                .isEqualTo("Wersja Ani");
    }

    @Test
    void changingCategoryRejectsValuesTheNewCategoryDoesNotDefine() {
        long id = createActiveCrimeBook(ean(1));

        // "series" is defined only in Kryminał; Prasa does not know it.
        var withStaleValue = put(id, 0, """
                {"ean": "%s", "name": "Gazeta", "categoryId": %d, "status": "DRAFT",
                 "attributes": [{"attributeId": %d, "values": ["Seria X"]}]}"""
                .formatted(ean(1), catalog.press(), catalog.series()));
        assertThat(withStaleValue).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(withStaleValue).bodyJson().extractingPath("$.errors[0].field")
                .isEqualTo("attributes." + catalog.series());

        var withoutIt = put(id, 0, """
                {"ean": "%s", "name": "Gazeta", "categoryId": %d, "status": "DRAFT",
                 "attributes": [{"attributeId": %d, "values": [%d]}]}"""
                .formatted(ean(1), catalog.press(), catalog.brand(), catalog.brandAcme()));
        assertThat(withoutIt).hasStatusOk();
        assertThat(withoutIt).bodyJson().extractingPath("$.categoryPath").isEqualTo("Prasa");
        // Old book values are gone, not hidden.
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM product_attribute_value WHERE product_id = ? AND attribute_id <> ?",
                Long.class, id, catalog.brand())).isZero();
    }

    @Test
    void updateWithoutVersionIsRejected() {
        long id = createActiveCrimeBook(ean(1));

        var result = mvc.put().uri("/api/products/{id}", id).contentType(MediaType.APPLICATION_JSON)
                .content(updatedBookJson("Bez wersji")).exchange();

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).bodyJson().extractingPath("$.errors[0].field").isEqualTo("version");
    }

    @Test
    void unknownProductIs404() {
        assertThat(mvc.get().uri("/api/products/999999").exchange()).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void malformedJsonIs400() {
        var result = mvc.post().uri("/api/products").contentType(MediaType.APPLICATION_JSON)
                .content("{not json").exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void exposesInheritedCategoryAttributesForTheForm() {
        var result = mvc.get().uri("/api/categories/{id}/attributes", catalog.crime()).exchange();

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$[*].code")
                .asArray().containsExactly("author", "publisher", "pages", "series");
        assertThat(result).bodyJson().extractingPath("$[0].definedInCategoryName").isEqualTo("Książki");
    }

    private long createActiveCrimeBook(String ean) {
        var result = post("""
                {"ean": "%s", "name": "Morderstwo w Orient Expressie", "categoryId": %d, "status": "ACTIVE",
                 "attributes": [{"attributeId": %d, "values": ["Agatha Christie"]},
                                {"attributeId": %d, "values": [%d]},
                                {"attributeId": %d, "values": ["Herkules Poirot"]}]}"""
                .formatted(ean, catalog.crime(), catalog.author(), catalog.publisher(), catalog.publisherZnak(),
                        catalog.series()));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    private String updatedBookJson(String name) {
        return """
                {"ean": "%s", "name": "%s", "categoryId": %d, "status": "ACTIVE",
                 "attributes": [{"attributeId": %d, "values": ["Agatha Christie"]},
                                {"attributeId": %d, "values": [%d]}]}"""
                .formatted(ean(1), name, catalog.crime(), catalog.author(), catalog.publisher(),
                        catalog.publisherZnak());
    }

    private MvcTestResult post(String json) {
        return mvc.post().uri("/api/products").contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    /** Adds the version to the JSON body, as the form does. */
    private MvcTestResult put(long id, long version, String json) {
        String withVersion = json.strip().replaceFirst("\\}$", ", \"version\": " + version + "}");
        return mvc.put().uri("/api/products/{id}", id).contentType(MediaType.APPLICATION_JSON)
                .content(withVersion).exchange();
    }

    private static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
