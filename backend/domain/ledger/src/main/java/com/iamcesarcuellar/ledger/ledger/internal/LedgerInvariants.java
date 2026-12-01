package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.common.events.OutboxStore;
import com.iamcesarcuellar.ledger.common.invariants.FactEvents;
import com.iamcesarcuellar.ledger.common.invariants.FactEvents.Expectation;
import com.iamcesarcuellar.ledger.common.invariants.Invariant;
import com.iamcesarcuellar.ledger.common.invariants.InvariantCheck;
import com.iamcesarcuellar.ledger.common.invariants.InvariantOrganizations;
import com.iamcesarcuellar.ledger.common.invariants.Outcome;
import com.iamcesarcuellar.ledger.ledger.Seals;
import com.iamcesarcuellar.ledger.ledger.internal.LedgerInvariantRepository.AccountFigures;
import com.iamcesarcuellar.ledger.ledger.internal.LedgerInvariantRepository.CurrencyTotals;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The ledger's part of the invariants (ADR 115): entries that balance, balances that are their lines, what is held as the
 * active holds, available balances never below zero, one event for every line, hold step and seal, and the chain of
 * seals. Each reads only the ledger's schema (and the outbox, through the common piece), in the evaluation's snapshot.
 */
@Configuration(proxyBeanMethods = false)
public class LedgerInvariants {

    static final String PART = "ledger";

    @Bean
    InvariantOrganizations invariantOrganizations(LedgerInvariantRepository repository) {
        return repository::organizations;
    }

    @Bean
    InvariantCheck entriesBalanceCheck(LedgerInvariantRepository repository) {
        return InvariantCheck.of(Invariant.ENTRIES_BALANCE, PART, (organizationId, context) -> {
            List<UUID> unbalanced = repository.unbalancedEntries(organizationId);
            List<UUID> incomplete = repository.entriesWithoutTheirLines(organizationId);
            Map<String, Long> figures = new LinkedHashMap<>();
            figures.put("entries", repository.entries(organizationId));
            figures.put("entriesUnbalanced", (long) unbalanced.size());
            figures.put("entriesWithoutTheirLines", (long) incomplete.size());
            List<String> examples = new ArrayList<>();
            unbalanced.forEach(id -> examples.add(id.toString()));
            incomplete.forEach(id -> examples.add(id.toString()));
            long currenciesUnbalanced = 0;
            for (CurrencyTotals totals : repository.currencyTotals(organizationId)) {
                figures.put(totals.currency() + ".debits", totals.debits());
                figures.put(totals.currency() + ".credits", totals.credits());
                if (totals.debits() != totals.credits()) {
                    currenciesUnbalanced++;
                    examples.add(totals.currency());
                }
            }
            figures.put("currenciesUnbalanced", currenciesUnbalanced);
            return Outcome.of(
                    unbalanced.isEmpty() && incomplete.isEmpty() && currenciesUnbalanced == 0,
                    figures,
                    context.examples(examples));
        });
    }

    @Bean
    InvariantCheck balancesMatchLinesCheck(LedgerInvariantRepository repository) {
        return InvariantCheck.of(Invariant.BALANCES_MATCH_LINES, PART, (organizationId, context) -> {
            List<AccountFigures> different = repository.balancesNotMatchingLines(organizationId);
            Map<String, Long> figures = new LinkedHashMap<>();
            figures.put("accounts", repository.postingAccounts(organizationId));
            figures.put("accountsDifferent", (long) different.size());
            // Over the accounts that differ, on each one's normal side: for one account, its own numbers.
            figures.put(
                    "materialized",
                    different.stream().mapToLong(AccountFigures::first).sum());
            figures.put(
                    "pending",
                    different.stream().mapToLong(AccountFigures::second).sum());
            figures.put(
                    "lines", different.stream().mapToLong(AccountFigures::third).sum());
            return Outcome.of(
                    different.isEmpty(),
                    figures,
                    context.examples(different.stream()
                            .map(account -> account.accountId().toString())
                            .toList()));
        });
    }

    @Bean
    InvariantCheck heldMatchesHoldsCheck(LedgerInvariantRepository repository) {
        return InvariantCheck.of(Invariant.HELD_MATCHES_HOLDS, PART, (organizationId, context) -> {
            List<AccountFigures> different = repository.heldNotMatchingHolds(organizationId);
            long[] totals = repository.heldTotals(organizationId);
            Map<String, Long> figures = new LinkedHashMap<>();
            figures.put("held", totals[0]);
            figures.put("activeHolds", totals[1]);
            figures.put("activeHoldCount", totals[2]);
            figures.put("accountsDifferent", (long) different.size());
            figures.put(
                    "heldOfAccountsDifferent",
                    different.stream().mapToLong(AccountFigures::first).sum());
            figures.put(
                    "activeHoldsOfAccountsDifferent",
                    different.stream().mapToLong(AccountFigures::second).sum());
            return Outcome.of(
                    different.isEmpty(),
                    figures,
                    context.examples(different.stream()
                            .map(account -> account.accountId().toString())
                            .toList()));
        });
    }

    @Bean
    InvariantCheck availableNotNegativeCheck(LedgerInvariantRepository repository) {
        return InvariantCheck.of(Invariant.AVAILABLE_NOT_NEGATIVE, PART, (organizationId, context) -> {
            List<AccountFigures> negative = repository.negativeAvailable(organizationId);
            Object[] constrained = repository.constrained(organizationId);
            Map<String, Long> figures = new LinkedHashMap<>();
            figures.put("accounts", (Long) constrained[0]);
            figures.put("accountsNegative", (long) negative.size());
            if (constrained[1] != null) {
                figures.put("lowestAvailable", (Long) constrained[1]);
            }
            return Outcome.of(
                    negative.isEmpty(),
                    figures,
                    context.examples(negative.stream()
                            .map(account -> account.accountId().toString())
                            .toList()));
        });
    }

    @Bean
    InvariantCheck ledgerEventsCheck(LedgerInvariantRepository repository, OutboxStore outbox) {
        return InvariantCheck.of(Invariant.ONE_EVENT_PER_FACT, PART, (organizationId, context) -> {
            List<Expectation> expectations = new ArrayList<>();
            expectations.add(new Expectation(
                    EventCatalog.MOVEMENT_RECORDED.name(),
                    List.of("entryId", "lineNumber"),
                    repository.lines(organizationId),
                    Set.of()));
            Map<String, Instant> placed = new HashMap<>();
            Map<String, Map<String, Instant>> resolved = new HashMap<>();
            for (Object[] hold : repository.holds(organizationId)) {
                String id = hold[0].toString();
                placed.put(id, (Instant) hold[1]);
                if (!"active".equals(hold[2])) {
                    resolved.computeIfAbsent((String) hold[2], status -> new HashMap<>())
                            .put(id, (Instant) hold[3]);
                }
            }
            expectations.add(new Expectation(EventCatalog.HOLD_PLACED.name(), List.of("holdId"), placed, Set.of()));
            expectations.add(new Expectation(
                    EventCatalog.HOLD_CAPTURED.name(),
                    List.of("holdId"),
                    resolved.getOrDefault("captured", Map.of()),
                    Set.of()));
            expectations.add(new Expectation(
                    EventCatalog.HOLD_RELEASED.name(),
                    List.of("holdId"),
                    resolved.getOrDefault("released", Map.of()),
                    Set.of()));
            expectations.add(new Expectation(
                    EventCatalog.HOLD_EXPIRED.name(),
                    List.of("holdId"),
                    resolved.getOrDefault("expired", Map.of()),
                    Set.of()));
            expectations.add(new Expectation(
                    EventCatalog.SEAL_CREATED.name(), List.of("number"), repository.seals(organizationId), Set.of()));
            return FactEvents.check(outbox, organizationId, context, expectations);
        });
    }

    @Bean
    InvariantCheck sealChainVerifiesCheck(Seals seals) {
        return InvariantCheck.of(Invariant.SEAL_CHAIN_VERIFIES, PART, (organizationId, context) -> {
            Seals.Verification verification = seals.verify(organizationId);
            Map<String, Long> figures = new LinkedHashMap<>();
            figures.put("seals", verification.seals());
            figures.put("entries", verification.entries());
            figures.put("mismatches", (long) verification.mismatches().size());
            figures.put("warnings", (long) verification.warnings().size());
            figures.put("waitingEntries", verification.waiting().entries());
            List<String> examples = new ArrayList<>();
            for (Seals.Mismatch mismatch : verification.mismatches()) {
                examples.add(
                        mismatch.entryId() != null ? mismatch.entryId().toString() : "seal:" + mismatch.sealNumber());
            }
            return Outcome.of(verification.intact(), figures, context.examples(examples));
        });
    }
}
