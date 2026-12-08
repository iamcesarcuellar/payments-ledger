package com.iamcesarcuellar.rehearsal;

import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.constantpool.StringEntry;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;

/**
 * The entry of the rehearsal's agent (ADR 233). Java appends an agent's jar to the class path, so that the API finds there
 * the fault's auto-configuration and, in a version that brings one, the migration of its own; and before that, it refuses
 * to let any Java program of the image start outside a local environment: the service, and the migration job too, which
 * starts no Spring context and so never reaches the fault's own check. It changes the program's code for one fault alone,
 * {@code acks}. The jar is in no image but the rehearsal's own, which make test-versions and the chaos's bites build and
 * remove.
 */
public final class FaultAgent {

    private FaultAgent() {}

    /**
     * Called by Java before the program's main method. An exception here stops the Java program before its main method
     * runs.
     *
     * @param arguments       the agent's arguments, unused
     * @param instrumentation where a class's code is changed as it is loaded
     * @throws IllegalStateException outside a local environment (LEDGER_ENVIRONMENT other than local)
     */
    public static void premain(String arguments, Instrumentation instrumentation) {
        if (!"local".equals(System.getenv("LEDGER_ENVIRONMENT"))) {
            throw new IllegalStateException(
                    "The rehearsal's versions run only in a local environment (LEDGER_ENVIRONMENT=local, ADR 233)");
        }
        if ("acks".equals(System.getenv("LEDGER_REHEARSAL_FAULT"))) {
            instrumentation.addTransformer(new OneAcknowledgement());
        }
    }

    /**
     * The chaos's bite acks (docs/operations/chaos.md): the API's relay asks Kafka to confirm an event as soon as one
     * broker has it, instead of every one in step, and gives up being idempotent, which Kafka allows only with every one.
     * In {@code RelaySettings.newProducer}, the acknowledgements' value {@code all} becomes {@code 1}, and the name of the
     * idempotence setting one that Kafka does not know, and so ignores.
     */
    private static final class OneAcknowledgement implements ClassFileTransformer {

        @Override
        public byte[] transform(
                Module module, ClassLoader loader, String name, Class<?> type, ProtectionDomain domain, byte[] bytes) {
            if (!"com/iamcesarcuellar/ledger/api/events/RelaySettings".equals(name)) {
                return null;
            }
            ClassFile classFile = ClassFile.of();
            return classFile.transformClass(
                    classFile.parse(bytes),
                    ClassTransform.transformingMethodBodies(
                            method -> method.methodName().equalsString("newProducer"), (code, element) -> {
                                if (element instanceof ConstantInstruction.LoadConstantInstruction load
                                        && load.constantEntry() instanceof StringEntry text) {
                                    switch (text.stringValue()) {
                                        case "all" -> code.loadConstant("1");
                                        case "enable.idempotence" -> code.loadConstant("rehearsal.unknown");
                                        default -> code.with(element);
                                    }
                                } else {
                                    code.with(element);
                                }
                            }));
        }
    }
}
