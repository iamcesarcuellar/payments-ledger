package com.iamcesarcuellar.ledger.common.idempotency;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.regex.Pattern;

/**
 * The {@value #HEADER} header of a write, read and checked before the handler runs. A handler that
 * accepts the header declares a parameter of this type; {@link Required} makes the header mandatory.
 *
 * <p>The key is opaque and chosen by the client, one per operation (a random UUID is the usual
 * choice): 8 to 128 letters, digits, dots, underscores, colons or hyphens. It may arrive as a
 * Structured Field string, in double quotes, or bare; both spellings are the same key.
 */
public record IdempotencyKey(String value) {

    public static final String HEADER = "Idempotency-Key";
    /** Set to {@code true} on every answer that repeats a stored response instead of executing again. */
    public static final String REPLAYED_HEADER = "Idempotent-Replayed";
    /** The request carried no key. */
    public static final IdempotencyKey NONE = new IdempotencyKey(null);

    private static final Pattern FORMAT = Pattern.compile("[A-Za-z0-9._:-]{8,128}");

    /** Marks the {@link IdempotencyKey} parameter of a handler whose requests must carry the header. */
    @Documented
    @Target(ElementType.PARAMETER)
    @Retention(RetentionPolicy.RUNTIME)
    public @interface Required {
    }

    public boolean isPresent() {
        return value != null;
    }

    /** Reads the header value; anything outside the documented shape is refused. */
    static IdempotencyKey parse(String header) {
        String value = header.strip();
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            value = value.substring(1, value.length() - 1);
        }
        if (!FORMAT.matcher(value).matches()) {
            throw IdempotencyProblems.keyInvalid();
        }
        return new IdempotencyKey(value);
    }
}
