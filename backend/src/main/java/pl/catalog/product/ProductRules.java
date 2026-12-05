package pl.catalog.product;

import pl.catalog.schema.EffectiveAttribute;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The single home of the completeness rule and the ACTIVE invariant.
 *
 * <p>Every write path (product form, bulk change) must go through here, which is what makes the invariant
 * "an ACTIVE product never misses a required attribute" hold at all times and not only at activation.
 */
public final class ProductRules {

    private ProductRules() {
    }

    public static Completeness completeness(Collection<EffectiveAttribute> effectiveAttributes,
                                            Map<Long, ? extends Collection<?>> values) {
        Set<Long> filled = new HashSet<>();
        values.forEach((attributeId, attributeValues) -> {
            if (attributeValues != null && !attributeValues.isEmpty()) {
                filled.add(attributeId);
            }
        });
        return completeness(effectiveAttributes, filled);
    }

    /** Variant for list pages, which only load which attributes are filled, not the values themselves. */
    public static Completeness completeness(Collection<EffectiveAttribute> effectiveAttributes,
                                            Set<Long> filledAttributeIds) {
        List<Long> requiredIds = effectiveAttributes.stream()
                .filter(EffectiveAttribute::required)
                .map(EffectiveAttribute::attributeId)
                .toList();
        List<Long> missing = requiredIds.stream()
                .filter(id -> !filledAttributeIds.contains(id))
                .toList();
        return new Completeness(requiredIds.size() - missing.size(), requiredIds.size(), missing);
    }

    public static boolean satisfiesStatus(ProductStatus status, Completeness completeness) {
        return status != ProductStatus.ACTIVE || completeness.isComplete();
    }

    /**
     * @param filled             required attributes that have at least one value
     * @param required           all required attributes of the category, inherited ones included
     * @param missingAttributeIds required attributes without a value
     */
    public record Completeness(int filled, int required, List<Long> missingAttributeIds) {

        public Completeness {
            missingAttributeIds = List.copyOf(missingAttributeIds);
        }

        public boolean isComplete() {
            return missingAttributeIds.isEmpty();
        }
    }
}
