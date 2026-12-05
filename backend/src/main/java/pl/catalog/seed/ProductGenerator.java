package pl.catalog.seed;

import pl.catalog.product.Ean;
import pl.catalog.product.ProductRules;
import pl.catalog.product.ProductStatus;
import pl.catalog.product.TypedValue;
import pl.catalog.schema.Attribute;
import pl.catalog.schema.CatalogSchema;
import pl.catalog.schema.Category;
import pl.catalog.schema.EffectiveAttribute;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.random.RandomGenerator;

/**
 * Generates one product (with its values) at a time, deterministically from its id.
 *
 * <p>Seeding each product's random generator with its id means the same product can be generated twice with
 * identical results. The loader relies on that: one pass streams products, a second pass streams their values
 * (COPY cannot interleave two tables on one connection, and holding ~4M values in memory is wasteful).
 */
final class ProductGenerator {

    private static final double MAX_AGE_DAYS = 3 * 365;

    private final SeedProperties props;
    private final GeneratedCatalog catalog;
    private final CatalogSchema schema;
    private final OffsetDateTime now;

    /** Categories products are assigned to, in Zipf order: a few categories hold most products. */
    private final List<Long> productCategories;
    private final ZipfSampler categorySampler;
    private final Map<Long, ZipfSampler> dictionarySamplers = new HashMap<>();

    ProductGenerator(SeedProperties props, GeneratedCatalog catalog, OffsetDateTime now) {
        this.props = props;
        this.catalog = catalog;
        this.now = now;
        this.schema = new CatalogSchema(catalog.categories(), catalog.attributes(), catalog.bindings());

        Set<Long> parents = new HashSet<>();
        catalog.categories().forEach(c -> {
            if (c.parentId() != null) {
                parents.add(c.parentId());
            }
        });
        // Mostly leaves; non-root inner categories hold some products too (e.g. not yet classified further).
        List<Long> candidates = new ArrayList<>();
        catalog.categories().stream().filter(c -> !parents.contains(c.id())).map(Category::id).forEach(candidates::add);
        catalog.categories().stream()
                .filter(c -> parents.contains(c.id()) && c.parentId() != null)
                .map(Category::id).forEach(candidates::add);
        Collections.shuffle(candidates, new Random(props.randomSeed()));
        this.productCategories = List.copyOf(candidates);
        this.categorySampler = new ZipfSampler(productCategories.size(), 0.8);

        catalog.dictionaries().forEach((attributeId, dictionary) -> {
            // Big dictionaries (publishers, brands) are very skewed; small ones (colors) much less so.
            double exponent = dictionary.values().size() > 1000 ? 1.0 : 0.6;
            dictionarySamplers.put(attributeId, new ZipfSampler(dictionary.values().size(), exponent));
        });
    }

    CatalogSchema schema() {
        return schema;
    }

    GeneratedProduct generate(long productId) {
        RandomGenerator random = new SplittableRandom(props.randomSeed() * 1_000_003L + productId);

        long categoryId = productCategories.get(categorySampler.sample(random));
        boolean meantToBeComplete = random.nextDouble() < props.completeShare();

        Map<Long, List<TypedValue>> values = new LinkedHashMap<>();
        for (EffectiveAttribute effective : schema.effectiveAttributes(categoryId)) {
            double fillChance = effective.required()
                    ? (meantToBeComplete ? 1.0 : 0.5)
                    : props.optionalFillRate();
            if (random.nextDouble() < fillChance) {
                values.put(effective.attributeId(), generateValues(effective.attribute(), random));
            }
        }

        var completeness = ProductRules.completeness(schema.effectiveAttributes(categoryId), values);
        // Most complete products are published; some are still waiting for a final check.
        ProductStatus status = completeness.isComplete() && random.nextDouble() < 0.85
                ? ProductStatus.ACTIVE
                : ProductStatus.DRAFT;

        // Exponential age: many recent edits, a long tail of products nobody touched for years.
        double ageDays = Math.min(-Math.log(1 - random.nextDouble()) * 120, MAX_AGE_DAYS);
        OffsetDateTime updatedAt = now.minus(Duration.ofSeconds((long) (ageDays * 86_400)));
        OffsetDateTime createdAt = updatedAt.minus(Duration.ofSeconds((long) (random.nextDouble() * 400 * 86_400)));

        String name = Words.pick(Words.PRODUCT_NOUNS, random) + " " + Words.brandWord(random) + " "
                + (char) ('A' + random.nextInt(26)) + "-" + (100 + random.nextInt(900));

        return new GeneratedProduct(productId, ean(productId), name, categoryId, status, createdAt, updatedAt, values);
    }

    /**
     * Unique, valid EAN-13 per id. Multiplying by a number coprime with 10^9 is a bijection on 9-digit numbers,
     * so EANs are unique without looking sequential.
     */
    static String ean(long productId) {
        String payload = "590" + String.format("%09d", (productId * 7919L) % 1_000_000_000L);
        return payload + Ean.checkDigit(payload);
    }

    private List<TypedValue> generateValues(Attribute attribute, RandomGenerator random) {
        int count = 1;
        if (attribute.multiValued()) {
            while (count < 4 && random.nextDouble() < 0.35) {
                count++;
            }
        }
        Set<TypedValue> values = new LinkedHashSet<>();
        for (int i = 0; i < count; i++) {
            values.add(generateValue(attribute, random));
        }
        return List.copyOf(values);
    }

    private TypedValue generateValue(Attribute attribute, RandomGenerator random) {
        return switch (attribute.type()) {
            case TEXT -> new TypedValue.Text(attribute.id() == MetadataGenerator.AUTHOR
                    ? Words.personName(random)
                    : Words.brandWord(random) + " " + Words.pick(Words.CATEGORY_NOUNS, random).toLowerCase());
            case NUMBER -> {
                GeneratedCatalog.NumberRange range = catalog.numberRanges().get(attribute.id());
                double raw = range.min() + random.nextDouble() * (range.max() - range.min());
                BigDecimal number = range.decimal()
                        ? BigDecimal.valueOf(raw).setScale(2, RoundingMode.HALF_UP)
                        : BigDecimal.valueOf(Math.round(raw));
                yield new TypedValue.Numeric(number);
            }
            case BOOLEAN -> new TypedValue.Bool(random.nextBoolean());
            case DICTIONARY -> {
                GeneratedCatalog.Dictionary dictionary = catalog.dictionaries().get(attribute.id());
                yield new TypedValue.DictionaryRef(dictionary.idAt(dictionarySamplers.get(attribute.id()).sample(random)));
            }
        };
    }

    record GeneratedProduct(long id, String ean, String name, long categoryId, ProductStatus status,
                            OffsetDateTime createdAt, OffsetDateTime updatedAt, Map<Long, List<TypedValue>> values) {
    }
}
