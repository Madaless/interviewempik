package pl.catalog.seed;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Size and shape of the generated catalog. Defaults match the production-like volume from the task.
 *
 * @param optionalFillRate share of optional attributes a product has a value for; tuned so that products
 *                         average ~20 values
 * @param completeShare    share of products with all required attributes filled (the rest are unfinished drafts)
 */
@ConfigurationProperties("catalog.seed")
public record SeedProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("42") long randomSeed,
        @DefaultValue("200000") int products,
        @DefaultValue("500") int categories,
        @DefaultValue("6") int maxDepth,
        @DefaultValue("300") int attributes,
        @DefaultValue("50000") int dictionaryValues,
        @DefaultValue("0.75") double optionalFillRate,
        @DefaultValue("0.85") double completeShare) {
}
