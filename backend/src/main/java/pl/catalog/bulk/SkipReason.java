package pl.catalog.bulk;

/** Why a product of a bulk change was left untouched. The messages are shown to the user as-is. */
public enum SkipReason {
    NOT_FOUND("Produkt został usunięty."),
    ATTRIBUTE_NOT_IN_CATEGORY("Kategoria produktu nie ma tego atrybutu."),
    WOULD_BREAK_ACTIVE("Produkt aktywny straciłby wymagany atrybut. Zmień jego status na szkic albo pomiń go.");

    private final String message;

    SkipReason(String message) {
        this.message = message;
    }

    public String message() {
        return message;
    }
}
