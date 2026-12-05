package pl.catalog.product;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/products")
class ProductController {

    private final ProductService service;
    private final ProductListService listService;

    ProductController(ProductService service, ProductListService listService) {
        this.service = service;
        this.listService = listService;
    }

    /**
     * Product list. Parameter names match the frontend URL, so a shared link maps 1:1 to this call.
     *
     * @param sort {@code updatedAt,desc} (default), {@code updatedAt,asc}, {@code name,asc}, {@code name,desc}
     * @param page zero-based page number
     */
    @GetMapping
    ProductListService.ProductPage list(@RequestParam(required = false) String q,
                                        @RequestParam(required = false) Long categoryId,
                                        @RequestParam(required = false) ProductStatus status,
                                        @RequestParam(required = false) Long attributeId,
                                        @RequestParam(required = false) Long dictionaryValueId,
                                        @RequestParam(required = false) String sort,
                                        @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "" + ProductListService.DEFAULT_PAGE_SIZE) int size) {
        var filter = new ProductFilter(q, categoryId, status, attributeId, dictionaryValueId);
        return listService.list(filter, ProductSort.parse(sort), page, size);
    }

    @GetMapping("/{id}")
    ProductResponse get(@PathVariable long id) {
        return service.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ProductResponse create(@RequestBody ProductRequest request) {
        return service.create(request.toCommand());
    }

    /** Full replacement of the product, including all attribute values. */
    @PutMapping("/{id}")
    ProductResponse update(@PathVariable long id, @RequestBody ProductRequest request) {
        return service.update(id, request.version(), request.toCommand());
    }

    /**
     * @param version required on update: the version the client based its changes on (optimistic locking)
     */
    record ProductRequest(String ean, String name, Long categoryId, ProductStatus status,
                          List<ProductCommand.AttributeInput> attributes, Long version) {

        ProductCommand toCommand() {
            return new ProductCommand(ean, name, categoryId, status, attributes);
        }
    }
}
