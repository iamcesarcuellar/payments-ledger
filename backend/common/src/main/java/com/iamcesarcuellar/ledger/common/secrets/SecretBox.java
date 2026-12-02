package com.iamcesarcuellar.ledger.common.secrets;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Seals the secrets the product must read back whole (ADR 173): the signing secrets of webhooks and the keys of the
 * rail's participants. A value is sealed with AES-256-GCM under the active key: a random nonce of 12 bytes, a tag of 128
 * bits, and as associated data the value's place ({@code table.column:row}), so that a sealed value copied to another
 * row or column does not open there. It is written {@code v1.<key id>.<nonce, text and tag in URL-safe Base64>}: the
 * key's identifier travels with it, so that keys can be rotated. Every configured key opens; only the active one seals.
 */
public final class SecretBox {

    /** One key of the configuration: its identifier and its 32 bytes, in Base64. */
    public record Key(String id, String value) {

        @Override
        public String toString() {
            return "Key[id=" + id + "]";
        }
    }

    private static final String VERSION = "v1";
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int KEY_BYTES = 32;
    private static final Pattern KEY_ID = Pattern.compile("[a-z0-9][a-z0-9-]{0,31}");
    private static final Pattern SEALED =
            Pattern.compile(VERSION + "\\.(" + KEY_ID.pattern() + ")\\.([A-Za-z0-9_-]{38,})");

    private final Map<String, SecretKey> keys;
    private final String active;
    private final SecureRandom random = new SecureRandom();

    private SecretBox(Map<String, SecretKey> keys, String active) {
        this.keys = keys;
        this.active = active;
    }

    /**
     * The box of these keys, sealing with {@code active}. Refuses a list without the active key, an identifier that is
     * not lowercase letters, digits and hyphens (32 at most), a repeated identifier, and a key that is not 32 bytes.
     */
    public static SecretBox of(List<Key> configured, String active) {
        if (configured == null || configured.isEmpty()) {
            throw new IllegalStateException("No key to seal secrets with is configured");
        }
        Map<String, SecretKey> keys = new LinkedHashMap<>();
        for (Key key : configured) {
            if (key == null || key.id() == null || !KEY_ID.matcher(key.id()).matches()) {
                throw new IllegalStateException(
                        "A key's identifier is 1 to 32 lowercase letters, digits and hyphens, starting with a letter or digit");
            }
            byte[] material = decode(key);
            if (keys.put(key.id(), new SecretKeySpec(material, "AES")) != null) {
                throw new IllegalStateException("The key " + key.id() + " is configured twice");
            }
        }
        if (active == null || !keys.containsKey(active)) {
            throw new IllegalStateException("The active key is not among the configured keys");
        }
        return new SecretBox(Map.copyOf(keys), active);
    }

    /**
     * The keys of a setting that lists them as {@code id:value}, separated by commas, as the services' configuration and
     * the migration jobs give them.
     */
    public static List<Key> parse(String setting) {
        if (setting == null || setting.isBlank()) {
            return List.of();
        }
        return Arrays.stream(setting.split(",", -1))
                .map(String::strip)
                .map(item -> {
                    int colon = item.indexOf(':');
                    if (colon <= 0) {
                        throw new IllegalStateException("A key is written as its identifier, a colon and its value");
                    }
                    return new Key(
                            item.substring(0, colon).strip(),
                            item.substring(colon + 1).strip());
                })
                .toList();
    }

    /** The identifier of the key that seals. */
    public String activeKey() {
        return active;
    }

    /** The identifiers of every key that opens. */
    public Set<String> keyIds() {
        return keys.keySet();
    }

    /** Whether the value is written as a sealed one, whatever its key. */
    public static boolean isSealed(String value) {
        return value != null && SEALED.matcher(value).matches();
    }

    /** The identifier of the key a sealed value was sealed with. */
    public static String keyOf(String sealed) {
        Matcher matcher = SEALED.matcher(sealed == null ? "" : sealed);
        if (!matcher.matches()) {
            throw new IllegalStateException("The value is not sealed");
        }
        return matcher.group(1);
    }

    /** Seals {@code plain} for its place under the active key. */
    public String seal(String plain, String place) {
        if (plain == null || place == null || place.isBlank()) {
            throw new IllegalArgumentException("A value and its place are needed to seal it");
        }
        byte[] nonce = new byte[NONCE_BYTES];
        random.nextBytes(nonce);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, keys.get(active), new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(associated(place));
            byte[] text = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] whole = ByteBuffer.allocate(nonce.length + text.length)
                    .put(nonce)
                    .put(text)
                    .array();
            return VERSION + "." + active + "."
                    + Base64.getUrlEncoder().withoutPadding().encodeToString(whole);
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException("AES-GCM is not available", impossible);
        }
    }

    /**
     * Opens a sealed value of this place. Fails, saying nothing of the value, when it is not sealed, when its key is not
     * configured, or when it was sealed for another place or altered.
     */
    public String open(String sealed, String place) {
        Matcher matcher = SEALED.matcher(sealed == null ? "" : sealed);
        if (!matcher.matches()) {
            throw new IllegalStateException("A secret of " + label(place) + " is not sealed");
        }
        SecretKey key = keys.get(matcher.group(1));
        if (key == null) {
            throw new IllegalStateException("A secret of " + label(place) + " was sealed with the key "
                    + matcher.group(1) + ", which is not configured");
        }
        byte[] whole;
        try {
            whole = Base64.getUrlDecoder().decode(matcher.group(2));
        } catch (IllegalArgumentException malformed) {
            throw new IllegalStateException("A secret of " + label(place) + " does not open");
        }
        if (whole.length < NONCE_BYTES + TAG_BITS / 8) {
            throw new IllegalStateException("A secret of " + label(place) + " does not open");
        }
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, whole, 0, NONCE_BYTES));
            cipher.updateAAD(associated(place));
            byte[] plain = cipher.doFinal(whole, NONCE_BYTES, whole.length - NONCE_BYTES);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException altered) {
            throw new IllegalStateException("A secret of " + label(place) + " does not open");
        }
    }

    /** Whether this sealed value was sealed with the active key. */
    public boolean sealedWithActiveKey(String sealed) {
        return isSealed(sealed) && active.equals(keyOf(sealed));
    }

    private static byte[] associated(String place) {
        return (VERSION + "|" + place).getBytes(StandardCharsets.UTF_8);
    }

    /** The place without its row, to name it in a message. */
    private static String label(String place) {
        int colon = place == null ? -1 : place.indexOf(':');
        return colon < 0 ? String.valueOf(place) : place.substring(0, colon);
    }

    private static byte[] decode(Key key) {
        byte[] material;
        try {
            String value = key.value() == null ? "" : key.value().strip();
            material = value.contains("-") || value.contains("_")
                    ? Base64.getUrlDecoder().decode(value)
                    : Base64.getDecoder().decode(value);
        } catch (IllegalArgumentException malformed) {
            throw new IllegalStateException("The key " + key.id() + " is not written in Base64");
        }
        if (material.length != KEY_BYTES) {
            throw new IllegalStateException("The key " + key.id() + " is not 32 bytes long");
        }
        return material;
    }
}
