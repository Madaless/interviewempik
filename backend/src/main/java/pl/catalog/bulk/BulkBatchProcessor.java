package pl.catalog.bulk;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pl.catalog.bulk.BulkJobRepository.BatchResult;
import pl.catalog.product.ProductRepository;
import pl.catalog.product.ProductRow;
import pl.catalog.product.ProductRules;
import pl.catalog.product.TypedValue;
import pl.catalog.schema.CatalogSchema;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Applies a bulk change to one batch of products in a single transaction.
 *
 * <p>Batches keep transactions and row locks short: a product being edited in the form waits at most for one
 * batch, and progress becomes visible after every batch. If the process dies, the committed batches stay done
 * and the job continues from the first product without an outcome.
 */
@Component
class BulkBatchProcessor {

    private final BulkJobRepository jobs;
    private final ProductRepository products;
    private final int batchSize;

    BulkBatchProcessor(BulkJobRepository jobs, ProductRepository products,
                       @Value("${catalog.bulk.batch-size:1000}") int batchSize) {
        this.jobs = jobs;
        this.products = products;
        this.batchSize = batchSize;
    }

    /** @return false when the job had no pending products left */
    @Transactional
    public boolean processNextBatch(BulkJob job, CatalogSchema schema) {
        List<Long> ids = jobs.nextPendingItems(job.id(), batchSize);
        if (ids.isEmpty()) {
            return false;
        }

        Map<Long, ProductRow> locked = products.lockForUpdate(ids).stream()
                .collect(Collectors.toMap(ProductRow::id, Function.identity()));
        Map<Long, Map<Long, List<TypedValue>>> values = products.findValues(locked.keySet());
        List<TypedValue> newValues = job.operation() == BulkOperation.SET ? job.values() : List.of();

        Map<Long, BatchResult> results = new LinkedHashMap<>();
        Map<Long, List<TypedValue>> toWrite = new LinkedHashMap<>();
        for (long id : ids) {
            ProductRow product = locked.get(id);
            BatchResult result = product == null
                    ? BatchResult.skipped(SkipReason.NOT_FOUND)
                    : decide(product, values.getOrDefault(id, Map.of()), job.attributeId(), newValues, schema);
            results.put(id, result);
            if (result == BatchResult.UPDATED) {
                toWrite.put(id, newValues);
            }
        }

        products.replaceAttributeValues(job.attributeId(), toWrite);
        products.markModified(toWrite.keySet());
        jobs.recordBatch(job.id(), results);
        return true;
    }

    /**
     * The same rules as a save from the form: the attribute must belong to the product's category, and the
     * product after the change must satisfy its status ({@link ProductRules}), so an ACTIVE product never loses
     * a required value.
     */
    static BatchResult decide(ProductRow product, Map<Long, List<TypedValue>> currentValues, long attributeId,
                              List<TypedValue> newValues, CatalogSchema schema) {
        if (schema.effectiveAttribute(product.categoryId(), attributeId).isEmpty()) {
            return BatchResult.skipped(SkipReason.ATTRIBUTE_NOT_IN_CATEGORY);
        }
        List<TypedValue> before = currentValues.getOrDefault(attributeId, List.of());
        // Order of multiple values carries no meaning; the same set is not a change.
        if (new HashSet<>(before).equals(new HashSet<>(newValues))) {
            return BatchResult.UNCHANGED;
        }

        Map<Long, List<TypedValue>> after = new HashMap<>(currentValues);
        if (newValues.isEmpty()) {
            after.remove(attributeId);
        } else {
            after.put(attributeId, newValues);
        }
        var completeness = ProductRules.completeness(schema.effectiveAttributes(product.categoryId()), after);
        return ProductRules.satisfiesStatus(product.status(), completeness)
                ? BatchResult.UPDATED
                : BatchResult.skipped(SkipReason.WOULD_BREAK_ACTIVE);
    }
}
