package pl.catalog.product;

public enum ProductStatus {
    /** Work in progress; may have missing required attributes. */
    DRAFT,
    /** Ready for publication; invariant: all required attributes (including inherited) are filled. */
    ACTIVE
}
