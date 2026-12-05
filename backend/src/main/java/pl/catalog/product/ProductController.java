package pl.catalog.product;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/products")
class ProductController {

    private final ProductService service;

    ProductController(ProductService service) {
        this.service = service;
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
