package pl.catalog.bulk;

import pl.catalog.product.TypedValue;

import java.time.OffsetDateTime;
import java.util.List;

/** A row of bulk_job, with the values already decoded for the attribute's type. */
record BulkJob(long id, BulkJobStatus status, long attributeId, BulkOperation operation, List<TypedValue> values,
               SelectionKind selectionKind, int total, int processed, int updated, int unchanged, int skipped,
               String error, OffsetDateTime createdAt, OffsetDateTime startedAt, OffsetDateTime finishedAt) {

    enum SelectionKind {
        /** Products picked one by one in the list. */
        IDS,
        /** All products matching the list filters at submission time. */
        FILTER
    }
}
