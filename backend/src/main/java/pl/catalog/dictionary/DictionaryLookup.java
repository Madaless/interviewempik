package pl.catalog.dictionary;

import java.util.Collection;
import java.util.Map;

/** Batch lookup of dictionary values by id; a narrow port so product validation can be unit-tested. */
public interface DictionaryLookup {

    Map<Long, DictionaryValue> findByIds(Collection<Long> ids);
}
