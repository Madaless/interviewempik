package pl.catalog.bulk;

public enum BulkOperation {
    /** Replace the attribute's values with the given ones (for multi-valued attributes: all of them). */
    SET,
    /** Remove the attribute's values. */
    CLEAR
}
