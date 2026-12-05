package pl.catalog.bulk;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Polls for queued bulk jobs. Polling (instead of starting a thread on submit) keeps a single code path for
 * new jobs and for jobs left over by a crashed or redeployed instance. Tests switch it off and drive the
 * worker directly, so they stay deterministic.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "catalog.bulk.worker.enabled", havingValue = "true", matchIfMissing = true)
class BulkJobScheduler {

    private final BulkJobWorker worker;

    BulkJobScheduler(BulkJobWorker worker) {
        this.worker = worker;
    }

    @Scheduled(fixedDelayString = "${catalog.bulk.worker.poll-interval:1s}")
    void poll() {
        worker.runPendingJobs();
    }
}
