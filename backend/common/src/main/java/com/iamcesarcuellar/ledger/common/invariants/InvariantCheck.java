package com.iamcesarcuellar.ledger.common.invariants;

import java.util.UUID;

/**
 * One module's part of an invariant (ADR 115). Each module checks what is its own, reading only its own schema (and the
 * outbox through the common piece, which owns it); what it needs of another module it asks through that module's public
 * interface. A check runs inside the evaluation's transaction, a read-only snapshot in repeatable read, so every figure
 * it compares belongs to one moment and no row is locked (a read-only transaction refuses any lock of a row).
 */
public interface InvariantCheck {

    /** The rule this is a part of. */
    Invariant invariant();

    /** The module that checks it, one of {@link Invariant#parts()}. */
    String part();

    Outcome check(UUID organizationId, CheckContext context);

    /** A check made of a function, for modules that declare several. */
    static InvariantCheck of(
            Invariant invariant, String part, java.util.function.BiFunction<UUID, CheckContext, Outcome> check) {
        return new InvariantCheck() {
            @Override
            public Invariant invariant() {
                return invariant;
            }

            @Override
            public String part() {
                return part;
            }

            @Override
            public Outcome check(UUID organizationId, CheckContext context) {
                return check.apply(organizationId, context);
            }
        };
    }
}
