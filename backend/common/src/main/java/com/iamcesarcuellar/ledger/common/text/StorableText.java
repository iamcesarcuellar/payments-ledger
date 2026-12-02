package com.iamcesarcuellar.ledger.common.text;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.jdk.StringDeserializer;
import tools.jackson.databind.exc.InvalidFormatException;

/**
 * The one character the text of a request may not carry: U+0000, which PostgreSQL cannot keep in a text column (it
 * answers an error, not a refusal a client can act on). JSON carries it escaped ({@code \u0000}) and a query string as
 * {@code %00}; both are refused at the door, before anything runs, as a 400 problem that names the member or the
 * parameter (ADR 133).
 */
public final class StorableText {

    public static final String RULE = "A text may not contain the character U+0000.";

    /** The code of the refusal in the errors of an invalid-request problem. */
    public static final String CODE = "Characters";

    private StorableText() {}

    public static boolean storable(String text) {
        return text == null || text.indexOf('\u0000') < 0;
    }

    /** Reads a JSON string as Jackson does, and refuses one that carries U+0000. */
    static final class Deserializer extends StringDeserializer {

        @Override
        public String deserialize(JsonParser parser, DeserializationContext context) {
            String text = super.deserialize(parser, context);
            if (!storable(text)) {
                throw new Refused(parser, text);
            }
            return text;
        }
    }

    /** A JSON string that carries U+0000; Jackson adds its path on the way out, and the problem names it by it. */
    public static final class Refused extends InvalidFormatException {

        private static final long serialVersionUID = 1L;

        Refused(JsonParser parser, String text) {
            super(parser, RULE, text, String.class);
        }

        /** The JSON Pointer (RFC 6901) of the refused member, such as {@code #/lines/0/description}. */
        public String pointer() {
            StringBuilder pointer = new StringBuilder("#");
            for (JacksonException.Reference reference : getPath()) {
                pointer.append('/');
                String name = reference.getPropertyName();
                pointer.append(name != null ? name.replace("~", "~0").replace("/", "~1") : reference.getIndex());
            }
            return pointer.toString();
        }
    }
}
