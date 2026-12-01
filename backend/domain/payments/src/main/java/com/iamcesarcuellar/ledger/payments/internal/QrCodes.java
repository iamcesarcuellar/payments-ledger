package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.payments.KeyType;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Locale;

/**
 * QR codes for the simulated rail (ADR 41). Their content takes the structure of the EMV QR Code Specification
 * for Payment Systems (EMV QRCPS) in merchant-presented mode: data objects of a two-digit identifier, a two-digit
 * length and a value. EMV® is a registered trademark in the U.S. and other countries and an unregistered
 * trademark elsewhere. The EMV trademark is owned by EMVCo, LLC.
 *
 * <p>The merchant account information template (26) carries an identifier of the simulator's own in its field 00
 * and the key in the field of its type, so only the simulated rail can read it: real payment apps cannot.
 *
 * <pre>
 * 00 "01"                 payload format indicator
 * 01 "11" | "12"          static | dynamic
 * 26 00 GUI, 01..05 key   merchant account information: 01 document, 02 mobile, 03 email, 04 alphanumeric, 05 merchant code
 * 52 "0000"               merchant category, when there is none
 * 53 "170"                COP
 * 54 amount               dynamic only, in pesos with the centavos after a dot
 * 58 "CO"                 country
 * 59 name                 up to 25 characters
 * 60 city                 up to 15 characters
 * 62 05 reference         additional data: the reference label, dynamic only
 * 63 CRC                  CRC-16 (polynomial 0x1021, initial value 0xFFFF) of everything before it, "6304" included
 * </pre>
 */
public final class QrCodes {

    /** The simulator's own globally unique identifier, field 00 of the merchant account template. */
    public static final String SIMULATOR_IDENTIFIER = "SIM.PAYMENTSLEDGER";

    static final String MERCHANT_ACCOUNT_TEMPLATE = "26";
    private static final int NAME_LENGTH = 25;
    private static final int CITY_LENGTH = 15;

    private QrCodes() {}

    /** The content of a static code (no amount, no reference) or a dynamic one (both). */
    public static String content(
            KeyType keyType,
            String keyValue,
            String merchantCategory,
            Long amount,
            String reference,
            String name,
            String city) {
        boolean dynamic = amount != null;
        StringBuilder payload = new StringBuilder()
                .append(object("00", "01"))
                .append(object("01", dynamic ? "12" : "11"))
                .append(object(
                        MERCHANT_ACCOUNT_TEMPLATE,
                        object("00", SIMULATOR_IDENTIFIER) + object(keyField(keyType), keyValue)))
                .append(object("52", merchantCategory))
                .append(object("53", "170"));
        if (dynamic) {
            payload.append(object("54", BigDecimal.valueOf(amount, 2).toPlainString()));
        }
        payload.append(object("58", "CO"))
                .append(object("59", ascii(name, NAME_LENGTH)))
                .append(object("60", ascii(city, CITY_LENGTH)));
        if (reference != null) {
            payload.append(object("62", object("05", reference)));
        }
        payload.append("6304");
        return payload + crc(payload.toString());
    }

    /** The template field that carries a key of this type. */
    static String keyField(KeyType type) {
        return switch (type) {
            case DOCUMENT -> "01";
            case MOBILE -> "02";
            case EMAIL -> "03";
            case ALPHANUMERIC -> "04";
            case MERCHANT_CODE -> "05";
        };
    }

    /** CRC-16 with polynomial 0x1021 and initial value 0xFFFF, as four uppercase hexadecimal digits. */
    public static String crc(String data) {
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

    private static String object(String id, String value) {
        if (value.length() > 99) {
            throw new IllegalArgumentException("A data object holds at most 99 characters");
        }
        return id + String.format(Locale.ROOT, "%02d", value.length()) + value;
    }

    /** Printable ASCII without accents, cut to the length a field allows. */
    static String ascii(String text, int length) {
        String folded = Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replaceAll("[^\\x20-\\x7E]", "")
                .strip();
        String cut =
                folded.length() <= length ? folded : folded.substring(0, length).strip();
        return cut.isEmpty() ? "NA" : cut;
    }
}
