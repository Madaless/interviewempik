package pl.catalog.dictionary;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/attributes/{attributeId}/dictionary-values")
class DictionaryController {

    private final DictionaryService service;

    DictionaryController(DictionaryService service) {
        this.service = service;
    }

    @GetMapping
    List<DictionaryValueDto> search(@PathVariable long attributeId,
                                    @RequestParam(defaultValue = "") String q,
                                    @RequestParam(defaultValue = "20") int limit) {
        return service.search(attributeId, q, limit).stream().map(DictionaryValueDto::of).toList();
    }

    /** Used to restore a filter label from a shared link, where only the id is in the URL. */
    @GetMapping("/{valueId}")
    DictionaryValueDto get(@PathVariable long attributeId, @PathVariable long valueId) {
        return DictionaryValueDto.of(service.get(attributeId, valueId));
    }

    /** 201 when the value was added, 200 when an equal value already existed and is returned instead. */
    @PostMapping
    ResponseEntity<CreatedDictionaryValueDto> create(@PathVariable long attributeId,
                                                     @RequestBody CreateDictionaryValueRequest request) {
        var result = service.getOrCreate(attributeId, request.value());
        var body = new CreatedDictionaryValueDto(result.value().id(), result.value().value(), result.created());
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(body);
    }

    record CreateDictionaryValueRequest(String value) {
    }

    record DictionaryValueDto(long id, String value) {
        static DictionaryValueDto of(DictionaryValue v) {
            return new DictionaryValueDto(v.id(), v.value());
        }
    }

    record CreatedDictionaryValueDto(long id, String value, boolean created) {
    }
}
