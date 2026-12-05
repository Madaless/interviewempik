package pl.catalog.dictionary;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import pl.catalog.IntegrationTest;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class DictionaryApiTest extends IntegrationTest {

    @Autowired
    DictionaryService service;

    @Test
    void addsNewValueFromTheForm() {
        var result = create(catalog.publisher(), "  Czarne  ");

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).bodyJson().extractingPath("$.value").isEqualTo("Czarne");
        assertThat(result).bodyJson().extractingPath("$.created").isEqualTo(true);
    }

    @Test
    void equalValueIgnoringCaseAndSpacesReturnsTheExistingOne() {
        var result = create(catalog.publisher(), " ZNAK ");

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.id").isEqualTo((int) catalog.publisherZnak());
        assertThat(result).bodyJson().extractingPath("$.value").isEqualTo("Znak");
        assertThat(result).bodyJson().extractingPath("$.created").isEqualTo(false);
    }

    @Test
    void sameValueMayExistInDifferentDictionaries() {
        assertThat(create(catalog.brand(), "Znak")).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void concurrentAddsOfTheSameValueCreateExactlyOneRow() throws Exception {
        List<Callable<DictionaryService.GetOrCreateResult>> tasks = IntStream.range(0, 16)
                .<Callable<DictionaryService.GetOrCreateResult>>mapToObj(i ->
                        () -> service.getOrCreate(catalog.publisher(), i % 2 == 0 ? "Nowa Era" : "nowa  era"))
                .toList();

        List<DictionaryService.GetOrCreateResult> results;
        try (var executor = Executors.newFixedThreadPool(8)) {
            results = executor.invokeAll(tasks).stream().map(f -> {
                try {
                    return f.get();
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            }).toList();
        }

        assertThat(results).filteredOn(DictionaryService.GetOrCreateResult::created).hasSize(1);
        assertThat(results).extracting(r -> r.value().id()).containsOnly(results.getFirst().value().id());
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM dictionary_value WHERE value_normalized = 'nowa era'", Long.class)).isOne();
    }

    @Test
    void rejectsBlankValue() {
        var result = create(catalog.publisher(), "   ");

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).bodyJson().extractingPath("$.errors[0].field").isEqualTo("value");
    }

    @Test
    void attributeWithoutDictionaryIs404() {
        assertThat(create(catalog.author(), "Jan")).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void searchFindsByFragmentAndRanksPrefixMatchesFirst() {
        create(catalog.publisher(), "Literatura Faktu");

        var result = mvc.get().uri("/api/attributes/{id}/dictionary-values?q=LITERA", catalog.publisher()).exchange();

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$[*].value")
                .asArray().containsExactly("Literatura Faktu", "Wydawnictwo Literackie");
    }

    @Test
    void shortQueryMatchesPrefixOnly() {
        var result = mvc.get().uri("/api/attributes/{id}/dictionary-values?q=zn", catalog.publisher()).exchange();

        assertThat(result).bodyJson().extractingPath("$[*].value").asArray().containsExactly("Znak");
    }

    @Test
    void likeWildcardsInQueryAreTreatedLiterally() {
        var result = mvc.get().uri("/api/attributes/{id}/dictionary-values?q=%25%25%25", catalog.publisher())
                .exchange();

        assertThat(result).bodyJson().extractingPath("$").asArray().isEmpty();
    }

    private org.springframework.test.web.servlet.assertj.MvcTestResult create(long attributeId, String value) {
        return mvc.post().uri("/api/attributes/{id}/dictionary-values", attributeId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"value\": \"" + value + "\"}")
                .exchange();
    }
}
