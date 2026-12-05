package pl.catalog.bulk;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import pl.catalog.IntegrationTest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.catalog.TestCatalog.ean;

/**
 * Bulk changes run with batches of 2 (see IntegrationTest), so even these few products span several batches.
 * The worker is driven directly instead of by the scheduler, which keeps the tests deterministic.
 */
class BulkChangeApiTest extends IntegrationTest {

    @Autowired
    BulkJobWorker worker;

    /** Complete ACTIVE book: author and publisher (both required) filled. */
    long activeBook;
    /** DRAFT book with only a publisher. */
    long draftBook;
    /** Press product: its category has no publisher attribute. */
    long newspaper;

    @BeforeEach
    void products() {
        activeBook = insert(1, "Zbrodnia i kara", catalog.crime(), "ACTIVE");
        value(activeBook, catalog.author(), "text_value", "Fiodor Dostojewski");
        value(activeBook, catalog.publisher(), "dictionary_value_id", catalog.publisherZnak());

        draftBook = insert(2, "Lalka", catalog.literature(), "DRAFT");
        value(draftBook, catalog.publisher(), "dictionary_value_id", catalog.publisherZnak());

        newspaper = insert(3, "Gazeta Codzienna", catalog.press(), "ACTIVE");
    }

    @Test
    void setsValueOnSelectedProductsAndSkipsThoseWhoseCategoryLacksTheAttribute() {
        var submitted = submit("""
                {"attributeId": %d, "operation": "SET", "values": [%d], "productIds": [%d, %d, %d]}"""
                .formatted(catalog.publisher(), catalog.publisherWydawnictwoLiterackie(), activeBook, draftBook, newspaper));

        assertThat(submitted).hasStatus(HttpStatus.ACCEPTED);
        assertThat(submitted).bodyJson().extractingPath("$.status").isEqualTo("QUEUED");
        assertThat(submitted).bodyJson().extractingPath("$.total").isEqualTo(3);

        long jobId = jobId(submitted);
        worker.runPendingJobs();

        var job = get(jobId);
        assertThat(job).bodyJson().extractingPath("$.status").isEqualTo("COMPLETED");
        assertThat(job).bodyJson().extractingPath("$.processed").isEqualTo(3);
        assertThat(job).bodyJson().extractingPath("$.updated").isEqualTo(2);
        assertThat(job).bodyJson().extractingPath("$.skipped").isEqualTo(1);
        assertThat(job).bodyJson().extractingPath("$.values").asArray().containsExactly("Wydawnictwo Literackie");
        assertThat(job).bodyJson().extractingPath("$.skippedByReason[0].reason").isEqualTo("ATTRIBUTE_NOT_IN_CATEGORY");

        assertThat(publisherOf(activeBook)).containsExactly(catalog.publisherWydawnictwoLiterackie());
        assertThat(publisherOf(draftBook)).containsExactly(catalog.publisherWydawnictwoLiterackie());
        // Other attributes are untouched.
        assertThat(jdbc.queryForObject("SELECT text_value FROM product_attribute_value WHERE product_id = ? AND attribute_id = ?",
                String.class, activeBook, catalog.author())).isEqualTo("Fiodor Dostojewski");

        var skipped = mvc.get().uri("/api/bulk-changes/{id}/skipped", jobId).exchange();
        assertThat(skipped).bodyJson().extractingPath("$.items[0].productId").isEqualTo((int) newspaper);
        assertThat(skipped).bodyJson().extractingPath("$.items[0].name").isEqualTo("Gazeta Codzienna");
        assertThat(skipped).bodyJson().extractingPath("$.items[0].message").asString().contains("nie ma tego atrybutu");
    }

    @Test
    void activeProductNeverLosesARequiredValue() {
        long jobId = jobId(submit("""
                {"attributeId": %d, "operation": "CLEAR", "productIds": [%d, %d]}"""
                .formatted(catalog.publisher(), activeBook, draftBook)));

        worker.runPendingJobs();

        var job = get(jobId);
        assertThat(job).bodyJson().extractingPath("$.updated").isEqualTo(1);
        assertThat(job).bodyJson().extractingPath("$.skippedByReason[0].reason").isEqualTo("WOULD_BREAK_ACTIVE");
        assertThat(publisherOf(activeBook)).containsExactly(catalog.publisherZnak());
        assertThat(publisherOf(draftBook)).isEmpty();
    }

    @Test
    void productAlreadyHavingTheValueIsReportedUnchangedAndKeepsItsVersion() {
        long jobId = jobId(submit("""
                {"attributeId": %d, "operation": "SET", "values": [%d], "productIds": [%d]}"""
                .formatted(catalog.publisher(), catalog.publisherZnak(), draftBook)));

        worker.runPendingJobs();

        assertThat(get(jobId)).bodyJson().extractingPath("$.unchanged").isEqualTo(1);
        assertThat(version(draftBook)).isZero();
    }

    @Test
    void changedProductsGetANewVersionSoAFormOpenedBeforeTheChangeGetsAConflict() {
        jobId(submit("""
                {"attributeId": %d, "operation": "SET", "values": [%d], "productIds": [%d]}"""
                .formatted(catalog.publisher(), catalog.publisherWydawnictwoLiterackie(), draftBook)));
        worker.runPendingJobs();

        assertThat(version(draftBook)).isEqualTo(1);
        var staleSave = mvc.put().uri("/api/products/{id}", draftBook).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"ean": "%s", "name": "Lalka", "categoryId": %d, "status": "DRAFT", "version": 0,
                         "attributes": [{"attributeId": %d, "values": [%d]}]}"""
                        .formatted(ean(2), catalog.literature(), catalog.publisher(), catalog.publisherZnak()))
                .exchange();
        assertThat(staleSave).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void filterSelectionIsFrozenAtSubmission() {
        // Same filter as the list: books subtree, which includes Literatura and Kryminał.
        long jobId = jobId(submit("""
                {"attributeId": %d, "operation": "SET", "values": [%d], "filter": {"categoryId": %d}}"""
                .formatted(catalog.publisher(), catalog.publisherWydawnictwoLiterackie(), catalog.books())));
        long addedLater = insert(4, "Nowa książka", catalog.books(), "DRAFT");

        worker.runPendingJobs();

        assertThat(get(jobId)).bodyJson().extractingPath("$.total").isEqualTo(2);
        assertThat(get(jobId)).bodyJson().extractingPath("$.updated").isEqualTo(2);
        assertThat(publisherOf(addedLater)).isEmpty();
    }

    @Test
    void filterUsesTheSameConditionsAsTheList() {
        var submitted = submit("""
                {"attributeId": %d, "operation": "SET", "values": [%d],
                 "filter": {"status": "DRAFT", "attributeId": %d, "dictionaryValueId": %d}}"""
                .formatted(catalog.publisher(), catalog.publisherWydawnictwoLiterackie(), catalog.publisher(),
                        catalog.publisherZnak()));

        assertThat(submitted).bodyJson().extractingPath("$.total").isEqualTo(1);
    }

    @Test
    void jobLeftRunningByADeadWorkerIsTakenOver() {
        long jobId = jobId(submit("""
                {"attributeId": %d, "operation": "SET", "values": [%d], "productIds": [%d, %d]}"""
                .formatted(catalog.publisher(), catalog.publisherWydawnictwoLiterackie(), activeBook, draftBook)));
        jdbc.update("UPDATE bulk_job SET status = 'RUNNING', heartbeat_at = now() - interval '1 hour' WHERE id = ?",
                jobId);

        worker.runPendingJobs();

        assertThat(get(jobId)).bodyJson().extractingPath("$.status").isEqualTo("COMPLETED");
        assertThat(get(jobId)).bodyJson().extractingPath("$.updated").isEqualTo(2);
    }

    @Test
    void jobRunningWithAFreshHeartbeatIsLeftToItsWorker() {
        long jobId = jobId(submit("""
                {"attributeId": %d, "operation": "SET", "values": [%d], "productIds": [%d]}"""
                .formatted(catalog.publisher(), catalog.publisherWydawnictwoLiterackie(), draftBook)));
        jdbc.update("UPDATE bulk_job SET status = 'RUNNING', heartbeat_at = now() WHERE id = ?", jobId);

        worker.runPendingJobs();

        assertThat(get(jobId)).bodyJson().extractingPath("$.processed").isEqualTo(0);
    }

    @Test
    void rejectsValuesThatDoNotFitTheAttribute() {
        var foreignDictionaryValue = submit("""
                {"attributeId": %d, "operation": "SET", "values": [%d], "productIds": [%d]}"""
                .formatted(catalog.publisher(), catalog.brandAcme(), draftBook));
        assertThat(foreignDictionaryValue).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(foreignDictionaryValue).bodyJson().extractingPath("$.errors[0].field").isEqualTo("values");

        var notANumber = submit("""
                {"attributeId": %d, "operation": "SET", "values": ["dużo"], "productIds": [%d]}"""
                .formatted(catalog.pages(), draftBook));
        assertThat(notANumber).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);

        var twoValuesForSingleValued = submit("""
                {"attributeId": %d, "operation": "SET", "values": [%d, %d], "productIds": [%d]}"""
                .formatted(catalog.publisher(), catalog.publisherZnak(), catalog.publisherWydawnictwoLiterackie(), draftBook));
        assertThat(twoValuesForSingleValued).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);

        var setWithoutValue = submit("""
                {"attributeId": %d, "operation": "SET", "values": [], "productIds": [%d]}"""
                .formatted(catalog.publisher(), draftBook));
        assertThat(setWithoutValue).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
    }

    @Test
    void rejectsAmbiguousOrEmptySelection() {
        var both = submit("""
                {"attributeId": %d, "operation": "CLEAR", "productIds": [%d], "filter": {}}"""
                .formatted(catalog.series(), draftBook));
        assertThat(both).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(both).bodyJson().extractingPath("$.errors[0].field").isEqualTo("selection");

        var nothingMatches = submit("""
                {"attributeId": %d, "operation": "CLEAR", "filter": {"q": "nie ma takiego produktu"}}"""
                .formatted(catalog.series()));
        assertThat(nothingMatches).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM bulk_job", Integer.class)).isZero();
    }

    @Test
    void unknownJobIs404() {
        assertThat(get(999)).hasStatus(HttpStatus.NOT_FOUND);
    }

    private MvcTestResult submit(String json) {
        return mvc.post().uri("/api/bulk-changes").contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private MvcTestResult get(long jobId) {
        return mvc.get().uri("/api/bulk-changes/{id}", jobId).exchange();
    }

    private long jobId(MvcTestResult submitted) {
        assertThat(submitted).hasStatus(HttpStatus.ACCEPTED);
        return jdbc.queryForObject("SELECT max(id) FROM bulk_job", Long.class);
    }

    private List<Long> publisherOf(long productId) {
        return jdbc.queryForList("""
                SELECT dictionary_value_id FROM product_attribute_value
                WHERE product_id = ? AND attribute_id = ? ORDER BY position""",
                Long.class, productId, catalog.publisher());
    }

    private long version(long productId) {
        return jdbc.queryForObject("SELECT version FROM product WHERE id = ?", Long.class, productId);
    }

    private long insert(int n, String name, long categoryId, String status) {
        return jdbc.queryForObject("INSERT INTO product (ean, name, category_id, status) VALUES (?, ?, ?, ?) RETURNING id",
                Long.class, ean(n), name, categoryId, status);
    }

    private void value(long productId, long attributeId, String column, Object value) {
        jdbc.update("INSERT INTO product_attribute_value (product_id, attribute_id, position, " + column
                + ") VALUES (?, ?, 0, ?)", productId, attributeId, value);
    }
}
