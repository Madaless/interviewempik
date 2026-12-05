package pl.catalog.schema;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Immutable in-memory snapshot of the catalog metadata: category tree, attributes and their bindings.
 *
 * <p>The metadata is small (~500 categories, ~300 attributes) and read on every product write and list page,
 * so everything derived from it (paths, subtrees, inherited attributes) is computed once here instead of
 * with recursive SQL on each request. A new snapshot replaces the old one atomically when metadata changes.
 */
public final class CatalogSchema {

    public static final String PATH_SEPARATOR = " > ";

    private final Map<Long, Category> categories;
    private final Map<Long, Attribute> attributes;
    private final Map<Long, List<Long>> childrenByParent;
    private final Map<Long, List<Category>> pathById;
    private final Map<Long, List<EffectiveAttribute>> effectiveAttributesById;

    public CatalogSchema(Collection<Category> categories,
                         Collection<Attribute> attributes,
                         Collection<CategoryAttributeBinding> bindings) {
        this.categories = categories.stream().collect(Collectors.toUnmodifiableMap(Category::id, c -> c));
        this.attributes = attributes.stream().collect(Collectors.toUnmodifiableMap(Attribute::id, a -> a));
        this.childrenByParent = indexChildren(categories);

        Map<Long, List<CategoryAttributeBinding>> bindingsByCategory = bindings.stream()
                .collect(Collectors.groupingBy(CategoryAttributeBinding::categoryId));

        Map<Long, List<Category>> paths = new HashMap<>();
        Map<Long, List<EffectiveAttribute>> effective = new HashMap<>();
        for (Category category : categories) {
            List<Category> path = resolvePath(category);
            paths.put(category.id(), path);
            effective.put(category.id(), resolveEffectiveAttributes(path, bindingsByCategory));
        }
        this.pathById = Map.copyOf(paths);
        this.effectiveAttributesById = Map.copyOf(effective);
    }

    public static CatalogSchema empty() {
        return new CatalogSchema(List.of(), List.of(), List.of());
    }

    public Optional<Category> category(long id) {
        return Optional.ofNullable(categories.get(id));
    }

    public Collection<Category> categories() {
        return categories.values();
    }

    public Optional<Attribute> attribute(long id) {
        return Optional.ofNullable(attributes.get(id));
    }

    public Collection<Attribute> attributes() {
        return attributes.values();
    }

    /** Categories from the root down to (and including) the given one. */
    public List<Category> path(long categoryId) {
        return pathById.getOrDefault(categoryId, List.of());
    }

    /** Human-readable path, e.g. {@code Książki > Literatura > Kryminał}. */
    public String pathLabel(long categoryId) {
        return path(categoryId).stream().map(Category::name).collect(Collectors.joining(PATH_SEPARATOR));
    }

    /** The category and all its descendants, for "category including subcategories" filtering. */
    public Set<Long> subtreeIds(long categoryId) {
        if (!categories.containsKey(categoryId)) {
            return Set.of();
        }
        Set<Long> result = new HashSet<>();
        Deque<Long> queue = new ArrayDeque<>(List.of(categoryId));
        while (!queue.isEmpty()) {
            long id = queue.poll();
            if (result.add(id)) {
                queue.addAll(childrenByParent.getOrDefault(id, List.of()));
            }
        }
        return result;
    }

    /**
     * Attributes that apply to products of the category: its own plus everything inherited from ancestors.
     * Ordered from the root down, so general attributes come before specific ones.
     */
    public List<EffectiveAttribute> effectiveAttributes(long categoryId) {
        return effectiveAttributesById.getOrDefault(categoryId, List.of());
    }

    public Optional<EffectiveAttribute> effectiveAttribute(long categoryId, long attributeId) {
        return effectiveAttributes(categoryId).stream()
                .filter(a -> a.attributeId() == attributeId)
                .findFirst();
    }

    private static Map<Long, List<Long>> indexChildren(Collection<Category> categories) {
        Map<Long, List<Long>> children = new HashMap<>();
        for (Category category : categories) {
            if (category.parentId() != null) {
                children.computeIfAbsent(category.parentId(), k -> new ArrayList<>()).add(category.id());
            }
        }
        children.replaceAll((k, v) -> List.copyOf(v));
        return Map.copyOf(children);
    }

    private List<Category> resolvePath(Category category) {
        Deque<Category> path = new ArrayDeque<>();
        Set<Long> visited = new HashSet<>();
        Category current = category;
        // The visited set guards against a corrupted (cyclic) parent chain.
        while (current != null && visited.add(current.id())) {
            path.addFirst(current);
            current = current.parentId() == null ? null : categories.get(current.parentId());
        }
        return List.copyOf(path);
    }

    /**
     * Walks the path root → leaf. The first category declaring an attribute is recorded as its origin.
     * If a descendant declares the same attribute again, it can only tighten it: required wins (logical OR),
     * so a subcategory cannot make optional what its parent requires.
     */
    private List<EffectiveAttribute> resolveEffectiveAttributes(
            List<Category> path, Map<Long, List<CategoryAttributeBinding>> bindingsByCategory) {

        Map<Long, EffectiveAttribute> result = new LinkedHashMap<>();
        for (Category category : path) {
            List<CategoryAttributeBinding> own = bindingsByCategory.getOrDefault(category.id(), List.of()).stream()
                    .filter(b -> attributes.containsKey(b.attributeId()))
                    .sorted(Comparator.comparing(b -> attributes.get(b.attributeId()).name()))
                    .toList();
            for (CategoryAttributeBinding binding : own) {
                result.merge(
                        binding.attributeId(),
                        new EffectiveAttribute(attributes.get(binding.attributeId()), binding.required(), category.id()),
                        (inherited, redeclared) -> new EffectiveAttribute(
                                inherited.attribute(),
                                inherited.required() || redeclared.required(),
                                inherited.definedInCategoryId()));
            }
        }
        return List.copyOf(result.values());
    }
}
