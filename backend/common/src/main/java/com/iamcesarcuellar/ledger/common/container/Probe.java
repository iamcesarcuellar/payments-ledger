package com.iamcesarcuellar.ledger.common.container;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;

/**
 * Asks a service, from inside its own container, whether it is ready: the health check compose runs in the Java
 * services' containers (ADR 188). The images carry no shell and no HTTP client of the system, so the Java runtime that
 * runs the service runs this too, on a small heap. It ends with 0 when the address answers with a 2xx status and with 1
 * otherwise, and prints nothing. It uses java.base only, so that it starts quickly; an orchestrator asks over HTTP and
 * does not need it.
 *
 * <p>Usage: {@code java -cp /app/tools com.iamcesarcuellar.ledger.common.container.Probe <address>}
 */
public final class Probe {

    private static final int TIMEOUT_MILLIS = 5_000;

    private Probe() {}

    public static void main(String[] arguments) {
        if (arguments.length != 1) {
            System.err.println("Usage: Probe <address>, such as http://127.0.0.1:8080/actuator/health/readiness");
            System.exit(2);
        }
        System.exit(ready(arguments[0]) ? 0 : 1);
    }

    /** Whether the address answers with a 2xx status within the time allowed. */
    static boolean ready(String address) {
        try {
            HttpURLConnection connection =
                    (HttpURLConnection) URI.create(address).toURL().openConnection();
            connection.setConnectTimeout(TIMEOUT_MILLIS);
            connection.setReadTimeout(TIMEOUT_MILLIS);
            connection.setInstanceFollowRedirects(false);
            try {
                int status = connection.getResponseCode();
                return status >= 200 && status < 300;
            } finally {
                connection.disconnect();
            }
        } catch (IOException | IllegalArgumentException e) {
            return false;
        }
    }
}
