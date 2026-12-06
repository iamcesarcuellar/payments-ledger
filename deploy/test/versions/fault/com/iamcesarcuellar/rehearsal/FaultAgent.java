package com.iamcesarcuellar.rehearsal;

/**
 * The entry of the rehearsal's agent (ADR 233). It transforms nothing: Java appends an agent's jar to the class path,
 * and that is all the rehearsal needs of it, so that the API finds there the fault's auto-configuration and, in a
 * version that brings one, the migration of its own. Before that, it refuses to let any Java program of the image start
 * outside a local environment: the service, and the migration job too, which starts no Spring context and so never
 * reaches the fault's own check. The jar is in no image but the rehearsal's own, which make test-versions builds and
 * removes.
 */
public final class FaultAgent {

    private FaultAgent() {}

    /**
     * Called by Java before the program's main method, with the agent's arguments, which it takes none of. An exception
     * here stops the Java program before its main method runs.
     *
     * @param arguments the agent's arguments, unused
     * @throws IllegalStateException outside a local environment (LEDGER_ENVIRONMENT other than local)
     */
    public static void premain(String arguments) {
        if (!"local".equals(System.getenv("LEDGER_ENVIRONMENT"))) {
            throw new IllegalStateException(
                    "The rehearsal's versions run only in a local environment (LEDGER_ENVIRONMENT=local, ADR 233)");
        }
    }
}
