package pl.catalog.common;

/**
 * The request conflicts with the current state of a resource, e.g. it was based on a stale version.
 *
 * @see #current() the up-to-date state, returned so the client can show what changed without another request
 */
public class ConflictException extends RuntimeException {

    private final String code;
    private final transient Object current;

    public ConflictException(String code, String message, Object current) {
        super(message);
        this.code = code;
        this.current = current;
    }

    public String code() {
        return code;
    }

    public Object current() {
        return current;
    }
}
