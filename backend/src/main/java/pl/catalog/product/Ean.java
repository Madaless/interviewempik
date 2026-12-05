package pl.catalog.product;

/** EAN-8 / EAN-13 (GS1) format and check-digit validation. */
public final class Ean {

    private Ean() {
    }

    public static boolean isValid(String ean) {
        if (ean == null || !(ean.length() == 8 || ean.length() == 13) || !ean.chars().allMatch(Character::isDigit)) {
            return false;
        }
        return checkDigit(ean.substring(0, ean.length() - 1)) == ean.charAt(ean.length() - 1) - '0';
    }

    /**
     * GS1 check digit for the given payload (all digits except the last). Weights alternate 3,1,3,...
     * counting from the rightmost payload digit, which works for both EAN-8 and EAN-13.
     */
    public static int checkDigit(String payload) {
        int sum = 0;
        for (int i = 0; i < payload.length(); i++) {
            int digit = payload.charAt(payload.length() - 1 - i) - '0';
            sum += (i % 2 == 0) ? digit * 3 : digit;
        }
        return (10 - sum % 10) % 10;
    }
}
