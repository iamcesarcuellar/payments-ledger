package com.iamcesarcuellar.ledger.common.container;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/**
 * Calls one of the worker's operations from inside the worker's container, for the make targets (ADR 178, 188). It
 * reads the operations token from the container's own environment, so that the token never passes through the host's
 * command line, sends it in the {@code Authorization} header, waits as long as the operation takes (an hour at most:
 * evaluating the invariants of a large database takes minutes), prints the answer and ends with 0 when its status was
 * 2xx. Any other status ends it with 8, as wget did, and says which on the error output, without the answer's body.
 *
 * <p>Usage: {@code java -cp /app/tools com.iamcesarcuellar.ledger.common.container.WorkerOperation
 * [--post-data=<json>] <address>}: with {@code --post-data} it sends a POST with that body, and a GET without it.
 */
public final class WorkerOperation {

    /** The setting that holds the operations token, in the worker's environment. */
    static final String TOKEN = "LEDGER_WORKER_OPERATIONSTOKEN";

    private static final String POST_DATA = "--post-data=";
    private static final int CONNECT_TIMEOUT_MILLIS = 10_000;
    private static final int READ_TIMEOUT_MILLIS = 3_600_000;

    private WorkerOperation() {}

    public static void main(String[] arguments) throws IOException {
        String body = null;
        String address = null;
        for (String argument : arguments) {
            if (argument.startsWith(POST_DATA) && body == null) {
                body = argument.substring(POST_DATA.length());
            } else if (!argument.startsWith("--") && address == null) {
                address = argument;
            } else {
                usage();
            }
        }
        if (address == null) {
            usage();
            return;
        }
        String token = System.getenv(TOKEN);
        if (token == null || token.isBlank()) {
            System.err.println(TOKEN + " is not set in this container: the worker's operations ask for it.");
            System.exit(2);
        }
        HttpURLConnection connection =
                (HttpURLConnection) URI.create(address).toURL().openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT_MILLIS);
        connection.setReadTimeout(READ_TIMEOUT_MILLIS);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Content-Type", "application/json");
        connection.setRequestProperty("Authorization", "Bearer " + token);
        if (body != null) {
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
            }
        }
        int status = connection.getResponseCode();
        if (status < 200 || status >= 300) {
            System.err.println("The worker's operation answered with the status " + status + ".");
            System.exit(8);
        }
        try (InputStream answer = connection.getInputStream()) {
            answer.transferTo(System.out);
        }
        System.out.flush();
    }

    private static void usage() {
        System.err.println("Usage: WorkerOperation [--post-data=<json>] <address>");
        System.exit(2);
    }
}
