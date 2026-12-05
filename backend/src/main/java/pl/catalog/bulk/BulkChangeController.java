package pl.catalog.bulk;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pl.catalog.bulk.BulkChangeService.BulkChangeCommand;
import pl.catalog.bulk.BulkChangeService.BulkJobResponse;
import pl.catalog.bulk.BulkChangeService.SkippedPage;
import pl.catalog.product.ProductFilter;
import pl.catalog.product.ProductStatus;

import java.util.List;

@RestController
@RequestMapping("/api/bulk-changes")
class BulkChangeController {

    private final BulkChangeService service;

    BulkChangeController(BulkChangeService service) {
        this.service = service;
    }

    /** Accepts the job and returns at once (202); progress is read from {@code GET /api/bulk-changes/{id}}. */
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    BulkJobResponse submit(@RequestBody BulkChangeRequest request) {
        return service.submit(request.toCommand());
    }

    @GetMapping("/{id}")
    BulkJobResponse get(@PathVariable long id) {
        return service.get(id);
    }

    /** Products left untouched, with the reason, so the user can fix them by hand. */
    @GetMapping("/{id}/skipped")
    SkippedPage skipped(@PathVariable long id, @RequestParam(defaultValue = "0") int page,
                        @RequestParam(defaultValue = "50") int size) {
        return service.skipped(id, page, size);
    }

    /**
     * Exactly one of {@code productIds} and {@code filter} is given. The filter has the same fields as the
     * product list query, so "all matching" means exactly what the user sees in the list.
     */
    record BulkChangeRequest(Long attributeId, BulkOperation operation, List<Object> values, List<Long> productIds,
                             FilterRequest filter) {

        BulkChangeCommand toCommand() {
            return new BulkChangeCommand(attributeId, operation, values, productIds,
                    filter == null ? null : filter.toFilter());
        }
    }

    record FilterRequest(String q, Long categoryId, ProductStatus status, Long attributeId, Long dictionaryValueId) {

        ProductFilter toFilter() {
            return new ProductFilter(q, categoryId, status, attributeId, dictionaryValueId);
        }
    }
}
