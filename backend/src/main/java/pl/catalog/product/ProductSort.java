package pl.catalog.product;

import pl.catalog.common.ValidationException;

import java.util.Arrays;

/**
 * Whitelisted sort orders; user input never reaches ORDER BY directly.
 * The id tie-breaker makes the order total, so pagination is stable when names or timestamps repeat.
 * Each order is backed by an index: (updated_at DESC, id DESC) and (name, id).
 */
public enum ProductSort {
    UPDATED_DESC("updatedAt,desc", "p.updated_at DESC, p.id DESC"),
    UPDATED_ASC("updatedAt,asc", "p.updated_at ASC, p.id ASC"),
    NAME_ASC("name,asc", "p.name ASC, p.id ASC"),
    NAME_DESC("name,desc", "p.name DESC, p.id DESC");

    private final String param;
    private final String orderBy;

    ProductSort(String param, String orderBy) {
        this.param = param;
        this.orderBy = orderBy;
    }

    public String orderBy() {
        return orderBy;
    }

    public boolean byName() {
        return this == NAME_ASC || this == NAME_DESC;
    }

    public static ProductSort parse(String value) {
        if (value == null || value.isBlank()) {
            return UPDATED_DESC;
        }
        return Arrays.stream(values())
                .filter(s -> s.param.equalsIgnoreCase(value.strip()))
                .findFirst()
                .orElseThrow(() -> ValidationException.of("sort", "Nieobsługiwane sortowanie: " + value));
    }
}
