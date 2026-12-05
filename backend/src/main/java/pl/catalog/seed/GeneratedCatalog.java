package pl.catalog.seed;

import pl.catalog.schema.Attribute;
import pl.catalog.schema.Category;
import pl.catalog.schema.CategoryAttributeBinding;

import java.util.List;
import java.util.Map;

/**
 * Generated catalog metadata, kept in memory (it is small) while products are streamed to the database.
 *
 * @param dictionaries  values of each dictionary attribute; ids are contiguous per attribute
 * @param numberRanges  value range per NUMBER attribute, so numbers look plausible (pages 50-1200, not -3)
 */
record GeneratedCatalog(
        List<Category> categories,
        List<Attribute> attributes,
        List<CategoryAttributeBinding> bindings,
        Map<Long, Dictionary> dictionaries,
        Map<Long, NumberRange> numberRanges) {

    record Dictionary(long firstId, List<String> values) {
        long idAt(int index) {
            return firstId + index;
        }
    }

    record NumberRange(int min, int max, boolean decimal) {
    }
}
