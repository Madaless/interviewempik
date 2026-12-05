package pl.catalog.seed;

import pl.catalog.dictionary.DictionaryText;
import pl.catalog.schema.Attribute;
import pl.catalog.schema.AttributeType;
import pl.catalog.schema.Category;
import pl.catalog.schema.CategoryAttributeBinding;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;

/**
 * Generates categories, attributes, their bindings and dictionaries.
 *
 * <p>Shape: a dozen roots and an uneven tree (shallow branches are more likely to grow, a few reach the maximum
 * depth). Each root declares its core attributes (books: author, publisher; other goods: brand, color); every
 * subcategory adds a few more of its own, so deeper categories have more (inherited) attributes, as in real
 * catalogs. Dictionary sizes are skewed: publishers and brands are huge, colors and sizes tiny.
 */
final class MetadataGenerator {

    // Well-known attributes with fixed ids; the rest are generic.
    static final long AUTHOR = 1, PUBLISHER = 2, PAGES = 3, LANGUAGE = 4, BRAND = 5,
            COLOR = 6, SIZE = 7, MATERIAL = 8, WEIGHT = 9, WARRANTY = 10;
    private static final long FIRST_GENERIC = 11;

    /** Publishers and brands take 40% and 30% of all dictionary values (20k and 15k of 50k). */
    private static final double PUBLISHERS_SHARE = 0.4;
    private static final double BRANDS_SHARE = 0.3;
    private static final int MIN_GENERIC_DICTIONARY = 3;

    private final SeedProperties props;
    private final RandomGenerator random;

    private final List<Attribute> attributes = new ArrayList<>();
    private final Map<Long, GeneratedCatalog.NumberRange> numberRanges = new HashMap<>();

    MetadataGenerator(SeedProperties props, RandomGenerator random) {
        this.props = props;
        this.random = random;
    }

    GeneratedCatalog generate() {
        generateAttributes();
        List<Category> categories = new ArrayList<>();
        Map<Long, Integer> depth = new HashMap<>();
        generateTree(categories, depth);
        List<CategoryAttributeBinding> bindings = generateBindings(categories);
        Map<Long, GeneratedCatalog.Dictionary> dictionaries = generateDictionaries();
        return new GeneratedCatalog(categories, List.copyOf(attributes), bindings, dictionaries, numberRanges);
    }

    private void generateAttributes() {
        special(AUTHOR, "author", "Autor", AttributeType.TEXT, true);
        special(PUBLISHER, "publisher", "Wydawnictwo", AttributeType.DICTIONARY, false);
        special(PAGES, "pages", "Liczba stron", AttributeType.NUMBER, false);
        numberRanges.put(PAGES, new GeneratedCatalog.NumberRange(48, 1200, false));
        special(LANGUAGE, "language", "Język", AttributeType.DICTIONARY, true);
        special(BRAND, "brand", "Marka", AttributeType.DICTIONARY, false);
        special(COLOR, "color", "Kolor", AttributeType.DICTIONARY, true);
        special(SIZE, "size", "Rozmiar", AttributeType.DICTIONARY, false);
        special(MATERIAL, "material", "Materiał", AttributeType.DICTIONARY, true);
        special(WEIGHT, "weight_kg", "Waga (kg)", AttributeType.NUMBER, false);
        numberRanges.put(WEIGHT, new GeneratedCatalog.NumberRange(0, 40, true));
        special(WARRANTY, "warranty_months", "Gwarancja (mies.)", AttributeType.NUMBER, false);
        numberRanges.put(WARRANTY, new GeneratedCatalog.NumberRange(0, 60, false));

        Map<String, Integer> nameUses = new HashMap<>();
        for (long id = FIRST_GENERIC; id <= props.attributes(); id++) {
            String base = Words.pick(Words.ATTRIBUTE_NAMES, random);
            int use = nameUses.merge(base, 1, Integer::sum);
            String name = use == 1 ? base : base + " " + use;

            double r = random.nextDouble();
            AttributeType type = r < 0.35 ? AttributeType.TEXT
                    : r < 0.65 ? AttributeType.NUMBER
                    : r < 0.80 ? AttributeType.BOOLEAN
                    : AttributeType.DICTIONARY;
            boolean multi = switch (type) {
                case TEXT -> random.nextDouble() < 0.15;
                case DICTIONARY -> random.nextDouble() < 0.25;
                default -> false;
            };
            attributes.add(new Attribute(id, "attr_" + id, name, type, multi));
            if (type == AttributeType.NUMBER) {
                int max = List.of(10, 100, 1000, 5000).get(random.nextInt(4));
                numberRanges.put(id, new GeneratedCatalog.NumberRange(1, max, random.nextDouble() < 0.3));
            }
        }
    }

    private void special(long id, String code, String name, AttributeType type, boolean multi) {
        attributes.add(new Attribute(id, code, name, type, multi));
    }

    /** Grows the tree one node at a time, preferring shallow parents so that only some branches get deep. */
    private void generateTree(List<Category> categories, Map<Long, Integer> depth) {
        Map<Long, Set<String>> childNames = new HashMap<>();
        long nextId = 1;
        for (String root : Words.ROOT_CATEGORIES) {
            categories.add(new Category(nextId, null, root));
            depth.put(nextId, 1);
            nextId++;
        }
        Map<Long, Category> byId = new HashMap<>();
        categories.forEach(c -> byId.put(c.id(), c));
        while (categories.size() < props.categories()) {
            Category parent = pickParent(categories, depth);
            Set<String> siblings = childNames.computeIfAbsent(parent.id(), k -> new HashSet<>());
            // Avoid paths like "Długopisy > Długopisy": a name must differ from all ancestors' names too.
            Set<String> ancestorNames = new HashSet<>();
            for (Category c = parent; c != null; c = c.parentId() == null ? null : byId.get(c.parentId())) {
                ancestorNames.add(c.name());
            }
            String name = unique(() -> {
                String candidate;
                do {
                    candidate = Words.pick(Words.CATEGORY_NOUNS, random);
                } while (ancestorNames.contains(candidate));
                return candidate;
            }, siblings);
            Category category = new Category(nextId, parent.id(), name);
            categories.add(category);
            byId.put(nextId, category);
            depth.put(nextId, depth.get(parent.id()) + 1);
            nextId++;
        }
    }

    private Category pickParent(List<Category> categories, Map<Long, Integer> depth) {
        double[] weights = new double[categories.size()];
        double total = 0;
        for (int i = 0; i < categories.size(); i++) {
            int d = depth.get(categories.get(i).id());
            weights[i] = d >= props.maxDepth() ? 0 : 1.0 / Math.pow(d, 1.2);
            total += weights[i];
        }
        double target = random.nextDouble() * total;
        for (int i = 0; i < weights.length; i++) {
            target -= weights[i];
            if (target <= 0 && weights[i] > 0) {
                return categories.get(i);
            }
        }
        return categories.getFirst();
    }

    private List<CategoryAttributeBinding> generateBindings(List<Category> categories) {
        List<CategoryAttributeBinding> bindings = new ArrayList<>();
        // Attributes effective in each category so far; a subcategory only adds attributes it does not inherit.
        Map<Long, Set<Long>> effective = new HashMap<>();

        for (Category category : categories) { // parents are always generated before their children
            Set<Long> inherited = category.parentId() == null
                    ? new HashSet<>()
                    : new HashSet<>(effective.get(category.parentId()));
            List<long[]> own = new ArrayList<>(); // {attributeId, required ? 1 : 0}

            if (category.parentId() == null) {
                if (category.name().equals("Książki")) {
                    own.add(new long[]{AUTHOR, 1});
                    own.add(new long[]{PUBLISHER, 1});
                    own.add(new long[]{PAGES, 0});
                    own.add(new long[]{LANGUAGE, 0});
                } else {
                    own.add(new long[]{BRAND, 1});
                    own.add(new long[]{COLOR, 0});
                    own.add(new long[]{WARRANTY, 0});
                    own.add(new long[]{List.of(SIZE, MATERIAL, WEIGHT).get(random.nextInt(3)), 0});
                }
                addGeneric(own, inherited, 3 + random.nextInt(2));
            } else {
                // Tuned so that an average product (depth ~3.6) has ~23 applicable attributes and ~20 values.
                addGeneric(own, inherited, 5 + random.nextInt(3));
            }

            for (long[] binding : own) {
                bindings.add(new CategoryAttributeBinding(category.id(), binding[0], binding[1] == 1));
                inherited.add(binding[0]);
            }
            effective.put(category.id(), inherited);
        }
        return bindings;
    }

    private void addGeneric(List<long[]> own, Set<Long> inherited, int count) {
        Set<Long> chosen = new HashSet<>();
        own.forEach(b -> chosen.add(b[0]));
        int added = 0;
        while (added < count) {
            long id = FIRST_GENERIC + random.nextInt(props.attributes() - (int) FIRST_GENERIC + 1);
            if (!inherited.contains(id) && chosen.add(id)) {
                own.add(new long[]{id, random.nextDouble() < 0.3 ? 1 : 0});
                added++;
            }
        }
    }

    private Map<Long, GeneratedCatalog.Dictionary> generateDictionaries() {
        Map<Long, List<String>> values = new LinkedHashMap<>();
        values.put(PUBLISHER, uniqueValues((int) (props.dictionaryValues() * PUBLISHERS_SHARE), this::publisherName));
        values.put(BRAND, uniqueValues((int) (props.dictionaryValues() * BRANDS_SHARE), () -> Words.brandWord(random)));
        values.put(COLOR, Words.COLORS);
        values.put(SIZE, Words.SIZES);
        values.put(LANGUAGE, Words.LANGUAGES);
        values.put(MATERIAL, Words.MATERIALS);

        List<Attribute> generic = attributes.stream()
                .filter(a -> a.id() >= FIRST_GENERIC && a.type() == AttributeType.DICTIONARY)
                .toList();
        int used = values.values().stream().mapToInt(List::size).sum();
        int remaining = Math.max(0, props.dictionaryValues() - used);
        // Long tail of dictionary sizes: weight 1/rank.
        double weightSum = 0;
        for (int i = 0; i < generic.size(); i++) {
            weightSum += 1.0 / (i + 1);
        }
        int[] sizes = new int[generic.size()];
        int assigned = 0;
        for (int i = 0; i < generic.size(); i++) {
            sizes[i] = Math.max(MIN_GENERIC_DICTIONARY, (int) Math.round(remaining * (1.0 / (i + 1)) / weightSum));
            assigned += sizes[i];
        }
        if (sizes.length > 0) {
            sizes[0] = Math.max(MIN_GENERIC_DICTIONARY, sizes[0] + remaining - assigned); // rounding leftovers
        }
        for (int i = 0; i < generic.size(); i++) {
            int size = sizes[i];
            values.put(generic.get(i).id(), uniqueValues(size,
                    () -> Words.brandWord(random) + (random.nextBoolean() ? "" : " " + (1 + random.nextInt(99)))));
        }

        Map<Long, GeneratedCatalog.Dictionary> dictionaries = new LinkedHashMap<>();
        long nextId = 1;
        for (var entry : values.entrySet()) {
            dictionaries.put(entry.getKey(), new GeneratedCatalog.Dictionary(nextId, entry.getValue()));
            nextId += entry.getValue().size();
        }
        return dictionaries;
    }

    private String publisherName() {
        String word = Words.brandWord(random);
        double r = random.nextDouble();
        if (r < 0.3) {
            return "Wydawnictwo " + word;
        } else if (r < 0.4) {
            return word + " Press";
        } else if (r < 0.5) {
            return "Oficyna " + word;
        }
        return word;
    }

    /** Values unique by their normalized form, exactly like the database constraint requires. */
    private List<String> uniqueValues(int count, Supplier<String> generator) {
        Set<String> seen = new HashSet<>();
        List<String> result = new ArrayList<>(count);
        while (result.size() < count) {
            String value = generator.get();
            if (!seen.add(DictionaryText.normalize(value))) {
                value = value + " " + (result.size() + 1);
                if (!seen.add(DictionaryText.normalize(value))) {
                    continue;
                }
            }
            result.add(value);
        }
        return result;
    }

    private String unique(Supplier<String> generator, Set<String> taken) {
        for (int attempt = 0; attempt < 20; attempt++) {
            String candidate = generator.get();
            if (taken.add(candidate)) {
                return candidate;
            }
        }
        String fallback;
        int n = 2;
        do {
            fallback = generator.get() + " " + n++;
        } while (!taken.add(fallback));
        return fallback;
    }
}
