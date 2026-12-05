package pl.catalog.bulk;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import pl.catalog.schema.CatalogSchemaProvider;

import java.time.Duration;
import java.util.Optional;

/**
 * Runs queued bulk jobs, one at a time per application instance, batch by batch.
 *
 * <p>Jobs live in the database, not in memory: a restart or a second instance simply picks up where the
 * previous worker stopped (see {@link BulkJobRepository#claimNext}).
 */
@Component
public class BulkJobWorker {

    private static final Logger log = LoggerFactory.getLogger(BulkJobWorker.class);

    /** Far above the time of one batch; only a dead worker stays silent this long. */
    static final Duration STALE_AFTER = Duration.ofMinutes(2);

    private final BulkJobRepository jobs;
    private final BulkBatchProcessor processor;
    private final CatalogSchemaProvider schemaProvider;

    BulkJobWorker(BulkJobRepository jobs, BulkBatchProcessor processor, CatalogSchemaProvider schemaProvider) {
        this.jobs = jobs;
        this.processor = processor;
        this.schemaProvider = schemaProvider;
    }

    /** Processes jobs until none is waiting. */
    public void runPendingJobs() {
        Optional<BulkJob> job;
        while ((job = jobs.claimNext(STALE_AFTER)).isPresent()) {
            run(job.get());
        }
    }

    private void run(BulkJob job) {
        log.info("Bulk job {} started: {} products", job.id(), job.total());
        try {
            // The schema is read per batch, so a long job follows catalog changes made while it runs.
            while (processor.processNextBatch(job, schemaProvider.get())) {
                // next batch
            }
            jobs.finish(job.id(), BulkJobStatus.COMPLETED, null);
            log.info("Bulk job {} completed", job.id());
        } catch (RuntimeException e) {
            // The failed batch was rolled back; earlier batches stay applied and are reported as such.
            log.error("Bulk job {} failed", job.id(), e);
            jobs.finish(job.id(), BulkJobStatus.FAILED, "Przetwarzanie przerwane przez błąd serwera.");
        }
    }
}
