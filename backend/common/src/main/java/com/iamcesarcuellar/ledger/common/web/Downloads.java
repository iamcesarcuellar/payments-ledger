package com.iamcesarcuellar.ledger.common.web;

import jakarta.servlet.http.HttpServletResponse;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/**
 * How every file the services serve leaves (ADR 167): as an attachment the browser saves and never opens in the page,
 * under a name the service makes of its own values and keeps to letters, digits, dots, hyphens and underscores, with
 * the one content type of its kind, not to be sniffed into another and not to be kept by a cache. No name and no path
 * comes from the request: the bytes come from the database, never from a file named by whoever asks.
 */
public final class Downloads {

    /** The type of every report written as CSV. */
    public static final MediaType CSV = new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8);

    /** The longest name a file is saved under. */
    static final int LONGEST_NAME = 120;

    private Downloads() {}

    /** The name kept to letters, digits, dots, hyphens and underscores: no folder, no hidden file, never empty. */
    public static String fileName(String name) {
        String kept =
                (name == null ? "" : name).replaceAll("[^A-Za-z0-9._-]+", "-").replaceFirst("^[.-]+", "");
        if (kept.length() > LONGEST_NAME) {
            kept = kept.substring(0, LONGEST_NAME);
        }
        return kept.isEmpty() ? "download" : kept;
    }

    /** The headers of a file of this type, saved under this name. */
    public static HttpHeaders headers(MediaType type, String name) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(type);
        headers.setContentDisposition(
                ContentDisposition.attachment().filename(fileName(name)).build());
        headers.setCacheControl("no-store");
        headers.set("X-Content-Type-Options", "nosniff");
        return headers;
    }

    /** The same headers, on a response the file is written to as it is read. */
    public static void apply(HttpServletResponse response, MediaType type, String name) {
        headers(type, name).forEach((header, values) -> response.setHeader(header, values.getFirst()));
    }

    /** The headers every file leaves with, and what each tells its receiver: the API's document declares them. */
    public static Map<String, String> declared() {
        Map<String, String> declared = new LinkedHashMap<>();
        declared.put(
                HttpHeaders.CONTENT_DISPOSITION,
                "attachment, with the file's name in filename: save it, do not open it.");
        declared.put(HttpHeaders.CACHE_CONTROL, "no-store: the file is not to be kept.");
        declared.put("X-Content-Type-Options", "nosniff: the content is of its declared type.");
        return declared;
    }
}
