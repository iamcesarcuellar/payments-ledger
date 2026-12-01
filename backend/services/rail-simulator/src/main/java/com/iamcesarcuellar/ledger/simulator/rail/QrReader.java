package com.iamcesarcuellar.ledger.simulator.rail;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Reads the QR codes of the simulated rail. Their content takes the structure of the EMV QR Code Specification
 * for Payment Systems in merchant-presented mode (EMV® is a registered trademark in the U.S. and other countries
 * and an unregistered trademark elsewhere. The EMV trademark is owned by EMVCo, LLC.): data objects of a two-digit
 * identifier, a two-digit length and a value, closed by a CRC-16 (polynomial 0x1021, initial value 0xFFFF) of
 * everything before it, the CRC's own identifier and length included. Only a merchant account template (26 to 51)
 * whose field 00 is the simulator's own identifier names a key: field 01 a document, 02 a mobile number, 03 an
 * email address, 04 an alphanumeric identifier and 05 a merchant code. Codes of real payment systems are not read.
 */
final class QrReader {

    static final String SIMULATOR_IDENTIFIER = "SIM.PAYMENTSLEDGER";
    private static final String[] KEY_TYPES = {null, "document", "mobile", "email", "alphanumeric", "merchant_code"};

    /** What a code says; {@code problem} names what is wrong with it when it cannot be paid. */
    record Content(
            boolean crcValid,
            String initiation,
            String keyType,
            String keyValue,
            Long amount,
            String currency,
            String reference,
            String merchantName,
            String merchantCity,
            String merchantCategory,
            String problem) {}

    private QrReader() {}

    static Content read(String text) {
        String content = text == null ? "" : text.strip();
        if (content.length() < 8
                || !content.substring(content.length() - 8, content.length() - 4)
                        .equals("6304")) {
            return failed("format");
        }
        boolean crcValid = crc(content.substring(0, content.length() - 4))
                .equals(content.substring(content.length() - 4).toUpperCase(Locale.ROOT));
        Map<String, String> objects = objects(content.substring(0, content.length() - 8));
        if (objects == null || !"01".equals(objects.get("00"))) {
            return failed("format");
        }
        String keyType = null;
        String keyValue = null;
        for (int id = 26; id <= 51; id++) {
            String template = objects.get(Integer.toString(id));
            Map<String, String> account = template == null ? null : objects(template);
            if (account != null && SIMULATOR_IDENTIFIER.equals(account.get("00"))) {
                for (int field = 1; field < KEY_TYPES.length; field++) {
                    String value = account.get(String.format(Locale.ROOT, "%02d", field));
                    if (value != null) {
                        keyType = KEY_TYPES[field];
                        keyValue = value;
                    }
                }
            }
        }
        String initiation =
                "12".equals(objects.get("01")) ? "dynamic" : "11".equals(objects.get("01")) ? "static" : null;
        Long amount = amount(objects.get("54"));
        Map<String, String> additional = objects.get("62") == null ? null : objects(objects.get("62"));
        String currency = "170".equals(objects.get("53")) ? "COP" : objects.get("53");
        String problem = !crcValid
                ? "crc"
                : keyType == null
                        ? "not_simulated_rail"
                        : initiation == null
                                ? "format"
                                : "dynamic".equals(initiation) && amount == null ? "amount" : null;
        return new Content(
                crcValid,
                initiation,
                keyType,
                keyValue,
                amount,
                currency,
                additional == null ? null : additional.get("05"),
                objects.get("59"),
                objects.get("60"),
                objects.get("52"),
                problem);
    }

    /** The data objects of a payload, in order; null when it does not split into identifier, length and value. */
    private static Map<String, String> objects(String payload) {
        Map<String, String> objects = new LinkedHashMap<>();
        int index = 0;
        while (index < payload.length()) {
            if (index + 4 > payload.length()) {
                return null;
            }
            String id = payload.substring(index, index + 2);
            int length;
            try {
                length = Integer.parseInt(payload.substring(index + 2, index + 4));
            } catch (NumberFormatException malformed) {
                return null;
            }
            if (index + 4 + length > payload.length()) {
                return null;
            }
            objects.put(id, payload.substring(index + 4, index + 4 + length));
            index += 4 + length;
        }
        return objects;
    }

    private static Long amount(String text) {
        if (text == null || !text.matches("[0-9]{1,10}(\\.[0-9]{1,2})?")) {
            return null;
        }
        return new BigDecimal(text).movePointRight(2).longValueExact();
    }

    static String crc(String data) {
        int crc = 0xFFFF;
        for (byte b : data.getBytes(StandardCharsets.US_ASCII)) {
            crc ^= (b & 0xFF) << 8;
            for (int bit = 0; bit < 8; bit++) {
                crc = (crc & 0x8000) != 0 ? (crc << 1) ^ 0x1021 : crc << 1;
                crc &= 0xFFFF;
            }
        }
        return String.format(Locale.ROOT, "%04X", crc);
    }

    private static Content failed(String problem) {
        return new Content(false, null, null, null, null, null, null, null, null, null, problem);
    }
}
