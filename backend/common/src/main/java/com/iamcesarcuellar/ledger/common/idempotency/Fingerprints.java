package com.iamcesarcuellar.ledger.common.idempotency;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * The fingerprint of a request: SHA-256 over the caller, the method, the path and the body in
 * canonical JSON (object members sorted by name, no insignificant whitespace). Two requests with the
 * same fingerprint ask for the same thing, however their JSON was spelled.
 */
final class Fingerprints {

    private Fingerprints() {}

    static byte[] of(JsonMapper mapper, UUID callerId, String method, String path, byte[] body) {
        MessageDigest sha256;
        try {
            sha256 = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is always available", impossible);
        }
        sha256.update((callerId + "\n" + method + " " + path + "\n").getBytes(StandardCharsets.UTF_8));
        sha256.update(canonical(mapper, body).getBytes(StandardCharsets.UTF_8));
        return sha256.digest();
    }

    static String canonical(JsonMapper mapper, byte[] body) {
        if (body == null || body.length == 0) {
            return "";
        }
        Object tree = mapper.readerFor(Object.class)
                .with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                .readValue(body);
        return mapper.writeValueAsString(sorted(tree));
    }

    private static Object sorted(Object node) {
        if (node instanceof Map<?, ?> map) {
            Map<String, Object> members = new TreeMap<>();
            map.forEach((name, value) -> members.put(String.valueOf(name), sorted(value)));
            return members;
        }
        if (node instanceof List<?> list) {
            return list.stream().map(Fingerprints::sorted).toList();
        }
        return node;
    }
}
