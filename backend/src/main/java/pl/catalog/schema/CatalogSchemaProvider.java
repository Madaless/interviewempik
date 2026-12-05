package pl.catalog.schema;

import org.springframework.stereotype.Component;

/**
 * Holds the current {@link CatalogSchema} snapshot.
 *
 * <p>Loaded lazily and replaced atomically by {@link #reload()}. Readers always see a consistent snapshot
 * without locking. Trade-off: the cache is per application instance. Metadata is not editable through the
 * app today (only the data generator writes it), so a single reload after seeding is enough. With admin
 * editing and several instances, a change would have to be broadcast, e.g. via PostgreSQL LISTEN/NOTIFY.
 */
@Component
public class CatalogSchemaProvider {

    private final CatalogSchemaRepository repository;
    private volatile CatalogSchema current;

    CatalogSchemaProvider(CatalogSchemaRepository repository) {
        this.repository = repository;
    }

    public CatalogSchema get() {
        CatalogSchema snapshot = current;
        if (snapshot == null) {
            synchronized (this) {
                if (current == null) {
                    current = load();
                }
                snapshot = current;
            }
        }
        return snapshot;
    }

    public synchronized void reload() {
        current = load();
    }

    private CatalogSchema load() {
        return new CatalogSchema(
                repository.findAllCategories(),
                repository.findAllAttributes(),
                repository.findAllBindings());
    }
}
