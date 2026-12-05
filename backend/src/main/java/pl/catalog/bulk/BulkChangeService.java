package pl.catalog.bulk;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.catalog.common.FieldError;
import pl.catalog.common.NotFoundException;
import pl.catalog.common.ValidationException;
import pl.catalog.dictionary.DictionaryLookup;
import pl.catalog.dictionary.DictionaryValue;
import pl.catalog.product.ProductFilter;
import pl.catalog.product.ProductFilterSql;
import pl.catalog.product.ProductListService;
import pl.catalog.product.ProductValidator;
import pl.catalog.product.TypedValue;
import pl.catalog.schema.Attribute;
import pl.catalog.schema.CatalogSchema;
import pl.catalog.schema.CatalogSchemaProvider;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Accepts bulk changes and reports on them. The work itself happens in the background ({@link BulkJobWorker}):
 * tens of thousands of products do not fit into one HTTP request, nor into one transaction holding their locks.
 *
 * <p>Everything that can be checked once is checked here, before the job is accepted: the attribute, the
 * values (same rules as the product form), the selection. What depends on each product (category, status)
 * is decided per product while processing, and reported as skipped with a reason.
 */
@Service
public class BulkChangeService {

    /** Manual selection comes from ticking rows in the list; anything larger goes through filters. */
    static final int MAX_SELECTED_IDS = 10_000;

    private final BulkJobRepository jobs;
    private final CatalogSchemaProvider schemaProvider;
    private final ProductValidator validator;
    private final ProductListService listService;
    private final DictionaryLookup dictionaryLookup;

    BulkChangeService(BulkJobRepository jobs, CatalogSchemaProvider schemaProvider, ProductValidator validator,
                      ProductListService listService, DictionaryLookup dictionaryLookup) {
        this.jobs = jobs;
        this.schemaProvider = schemaProvider;
        this.validator = validator;
        this.listService = listService;
        this.dictionaryLookup = dictionaryLookup;
    }

    @Transactional
    public BulkJobResponse submit(BulkChangeCommand command) {
        CatalogSchema schema = schemaProvider.get();
        List<FieldError> errors = new ArrayList<>();

        Optional<Attribute> attribute = Optional.ofNullable(command.attributeId()).flatMap(schema::attribute);
        if (attribute.isEmpty()) {
            errors.add(new FieldError("attributeId", command.attributeId() == null
                    ? "Wybierz atrybut." : "Atrybut nie istnieje."));
        }
        if (command.operation() == null) {
            errors.add(new FieldError("operation", "Wybierz operację."));
        }
        boolean byIds = command.productIds() != null;
        boolean byFilter = command.filter() != null;
        if (byIds == byFilter) {
            errors.add(new FieldError("selection", "Podaj albo listę produktów, albo filtry."));
        } else if (byIds && command.productIds().isEmpty()) {
            errors.add(new FieldError("selection", "Nie zaznaczono żadnych produktów."));
        } else if (byIds && command.productIds().size() > MAX_SELECTED_IDS) {
            errors.add(new FieldError("selection", "Można zaznaczyć najwyżej " + MAX_SELECTED_IDS
                    + " produktów. Dla większej liczby użyj opcji „wszystkie pasujące do filtrów”."));
        }
        if (!errors.isEmpty()) {
            throw new ValidationException(errors);
        }

        List<TypedValue> values = validator.validateValues(attribute.get(), command.values(), "values");
        if (command.operation() == BulkOperation.SET && values.isEmpty()) {
            throw ValidationException.of("values", "Podaj wartość do ustawienia.");
        }
        if (command.operation() == BulkOperation.CLEAR && !values.isEmpty()) {
            throw ValidationException.of("values", "Czyszczenie nie przyjmuje wartości.");
        }

        long jobId;
        int total;
        if (byIds) {
            jobId = jobs.insertJob(attribute.get().id(), command.operation(), values, BulkJob.SelectionKind.IDS);
            total = jobs.addItems(jobId, new LinkedHashSet<>(command.productIds()));
        } else {
            listService.validateFilter(command.filter());
            ProductFilterSql.Condition condition = ProductFilterSql.where(command.filter(), schema);
            jobId = jobs.insertJob(attribute.get().id(), command.operation(), values, BulkJob.SelectionKind.FILTER);
            total = jobs.addItemsMatching(jobId, condition);
            if (total == 0) {
                // Rolls the job back with the transaction: nothing to do is a mistake worth telling the user.
                throw ValidationException.of("selection", "Żaden produkt nie pasuje do filtrów.");
            }
        }
        return get(jobId);
    }

    @Transactional(readOnly = true)
    public BulkJobResponse get(long id) {
        BulkJob job = jobs.findById(id).orElseThrow(() -> new NotFoundException("Zmiana masowa nie istnieje."));
        Map<SkipReason, Long> skippedByReason = job.skipped() == 0 ? Map.of() : jobs.countSkippedByReason(id);
        Attribute attribute = schemaProvider.get().attribute(job.attributeId()).orElseThrow();
        return new BulkJobResponse(job.id(), job.status(), attribute.id(), attribute.name(), job.operation(),
                labels(job.values()), job.selectionKind().name(), job.total(), job.processed(), job.updated(),
                job.unchanged(), job.skipped(),
                skippedByReason.entrySet().stream()
                        .map(e -> new SkipSummary(e.getKey(), e.getKey().message(), e.getValue()))
                        .toList(),
                job.error(), job.createdAt(), job.startedAt(), job.finishedAt());
    }

    @Transactional(readOnly = true)
    public SkippedPage skipped(long id, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw ValidationException.of("page", "Niepoprawna strona wyników.");
        }
        BulkJob job = jobs.findById(id).orElseThrow(() -> new NotFoundException("Zmiana masowa nie istnieje."));
        return new SkippedPage(jobs.findSkipped(id, size, (long) page * size), page, size, job.skipped());
    }

    /** Values as the user would read them: dictionary ids become their labels. */
    private List<String> labels(List<TypedValue> values) {
        List<Long> dictionaryIds = values.stream()
                .filter(v -> v instanceof TypedValue.DictionaryRef)
                .map(v -> ((TypedValue.DictionaryRef) v).dictionaryValueId())
                .toList();
        Map<Long, DictionaryValue> dictionary = dictionaryIds.isEmpty() ? Map.of() : dictionaryLookup.findByIds(dictionaryIds);
        return values.stream().map(value -> switch (value) {
            case TypedValue.Text(String text) -> text;
            case TypedValue.Numeric(var number) -> number.toPlainString();
            case TypedValue.Bool(boolean bool) -> bool ? "Tak" : "Nie";
            case TypedValue.DictionaryRef(long valueId) ->
                    Optional.ofNullable(dictionary.get(valueId)).map(DictionaryValue::value).orElse("#" + valueId);
        }).toList();
    }

    /**
     * @param productIds products ticked in the list, or null when {@code filter} is used
     * @param filter     all products matching the list filters, or null when {@code productIds} is used
     */
    public record BulkChangeCommand(Long attributeId, BulkOperation operation, List<Object> values,
                                    List<Long> productIds, ProductFilter filter) {

        public BulkChangeCommand {
            values = values == null ? List.of() : values;
        }
    }

    public record BulkJobResponse(long id, BulkJobStatus status, long attributeId, String attributeName,
                                  BulkOperation operation, List<String> values, String selection, int total,
                                  int processed, int updated, int unchanged, int skipped,
                                  List<SkipSummary> skippedByReason, String error, OffsetDateTime createdAt,
                                  OffsetDateTime startedAt, OffsetDateTime finishedAt) {
    }

    public record SkipSummary(SkipReason reason, String message, long count) {
    }

    public record SkippedPage(List<BulkJobRepository.SkippedProduct> items, int page, int size, long totalElements) {
    }
}
