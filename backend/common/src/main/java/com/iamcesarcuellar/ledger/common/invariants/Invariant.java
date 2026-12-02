package com.iamcesarcuellar.ledger.common.invariants;

import com.fasterxml.jackson.annotation.JsonValue;
import java.util.List;
import java.util.Optional;

/**
 * The list of invariants (ADR 115): rules the data of an organization must meet at every moment, each with a stable name,
 * the sentence that says what it requires and the modules that check their part of it, each reading only its own schema.
 * It is the one list the API, the worker's job and the make target evaluate. An invariant detects an inconsistency; it
 * does not prevent one (the database's constraints and the way the money path writes do) and it repairs nothing. That
 * they hold says the ledger is consistent with itself; that it matches what happened outside is what the reconciliation
 * says.
 */
public enum Invariant {
    ENTRIES_BALANCE(
            "entries-balance",
            "Every entry balances in each of its currencies, and the ledger's debits equal its credits in each currency.",
            List.of("ledger")),
    BALANCES_MATCH_LINES(
            "balances-match-lines",
            "In every account, the materialized balance plus what waits to be folded into it is the sum of its lines.",
            List.of("ledger")),
    HELD_MATCHES_HOLDS(
            "held-matches-holds", "In every account, what is held is the sum of its active holds.", List.of("ledger")),
    AVAILABLE_NOT_NEGATIVE(
            "available-not-negative",
            "No account that may not go negative has a negative available balance.",
            List.of("ledger")),
    ONE_EVENT_PER_FACT(
            "one-event-per-fact",
            "Every fact has exactly one event written: each line of an entry, each step of a hold, a payment, a return, "
                    + "a refund and a payout, each fact of the reconciliation, and each seal.",
            List.of("ledger", "payments", "payouts", "reconciliation")),
    PROJECTION_MATCHES_LEDGER(
            "projection-matches-ledger",
            "Once the projection has caught up, its movements are the ledger's lines, account by account.",
            List.of("ledger")),
    OPERATIONS_HAVE_ENTRIES(
            "operations-have-entries",
            "Every operation that moves money has its entry, and every entry of an operation has its operation: payments, "
                    + "returns, refunds, payouts and reconciliation adjustments.",
            List.of("payments", "payouts", "reconciliation")),
    RECONCILIATION_EXPLAINED(
            "reconciliation-explained",
            "In an organization enrolled in the reconciliation, what the proof of balance leaves unexplained is zero.",
            List.of("reconciliation")),
    SEAL_CHAIN_VERIFIES(
            "seal-chain-verifies",
            "The organization's chain of seals verifies: every sealed entry is as it was sealed, and every seal follows "
                    + "the one before.",
            List.of("ledger"));

    private final String code;
    private final String requirement;

    // Each constant passes List.of, which cannot change; Error Prone deems only Guava's lists immutable (ADR 148).
    @SuppressWarnings("ImmutableEnumChecker")
    private final List<String> parts;

    Invariant(String code, String requirement, List<String> parts) {
        this.code = code;
        this.requirement = requirement;
        this.parts = parts;
    }

    /** The stable name, such as {@code balances-match-lines}. */
    @JsonValue
    public String code() {
        return code;
    }

    /** What the rule requires, in one sentence. */
    public String requirement() {
        return requirement;
    }

    /** The modules that check a part of it; the rule's outcome joins theirs. */
    public List<String> parts() {
        return parts;
    }

    public static Optional<Invariant> find(String code) {
        for (Invariant invariant : values()) {
            if (invariant.code.equals(code)) {
                return Optional.of(invariant);
            }
        }
        return Optional.empty();
    }
}
