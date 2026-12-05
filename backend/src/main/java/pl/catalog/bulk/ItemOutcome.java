package pl.catalog.bulk;

/** What happened to one product of a bulk change. */
enum ItemOutcome {
    UPDATED,
    /** The product already had exactly these values; nothing written, version not bumped. */
    UNCHANGED,
    SKIPPED
}
