package com.iamcesarcuellar.ledger.tests.concurrency;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Concurrency;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRun;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The chart of accounts at once (ADR 15, 31): wallets created at the same moment get codes that never collide, one
 * holder's wallet asked for many times at once is made once, a wallet closed while an entry credits it ends one way
 * only: closed with nothing in it, or open with the entry's money; and a group closed while accounts are created and
 * reopened inside it never leaves an active account in a closed group.
 */
@Tag("concurrency")
class ChartConcurrencyTest {

    @Test
    void walletsCreatedAtOnceGetTheirOwnCodesAndOneHolderGetsOneWallet() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        int threads = Concurrency.threads(24, 48);
        int operations = TestRun.scaled(120, 600);
        for (int round = 1; round <= Concurrency.rounds(); round++) {
            String run = UUID.randomUUID().toString().substring(0, 8);
            List<Api.Reply> created = Concurrency.round("wallets created at once", threads, operations, number -> {
                String reference = number % 4 == 0 ? "SAME-" + run : "W-" + run + "-" + number;
                return Concurrency.noServerError(
                        api.post(
                                "/api/v1/wallets",
                                Map.of(
                                        "holder",
                                        Map.of(
                                                "kind",
                                                "customer",
                                                "externalReference",
                                                reference,
                                                "name",
                                                "Synthetic holder"),
                                        "currency",
                                        "COP")),
                        "a wallet");
            });
            long same = created.stream()
                    .filter(reply -> reply.status() == 201
                            && reply.string("/holder/externalReference").equals("SAME-" + run))
                    .count();
            assertThat(same)
                    .as("one holder asked for many times at once has one wallet")
                    .isEqualTo(1);
            assertThat(created.stream()
                            .filter(reply -> reply.status() == 409)
                            .map(Api.Reply::problem)
                            .distinct()
                            .toList())
                    .containsOnly("wallet-already-exists");
            List<String> codes = TestApplication.jdbc()
                    .sql("""
                            SELECT a.code FROM accounts.wallets w JOIN accounts.accounts a ON a.id = w.account_id
                            WHERE w.organization_id = :org""")
                    .param("org", organization.id)
                    .query(String.class)
                    .list();
            assertThat(codes).as("wallet codes").doesNotHaveDuplicates();
            Invariants.hold(organization.id);
        }
    }

    @Test
    void aWalletClosedWhileAnEntryCreditsItEndsOneWayOnly() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID bank = organization.account("payout_bank");
        for (int round = 1; round <= Concurrency.rounds() * 4; round++) {
            TestOrg.Wallet wallet = organization.wallet("customer");
            List<Api.Reply> raced = Concurrency.round(
                    "a wallet closed while it receives an entry",
                    2,
                    2,
                    number -> Concurrency.noServerError(
                            number == 0
                                    ? api.post("/api/v1/wallets/" + wallet.id() + "/close", null)
                                    : api.post(
                                            "/api/v1/entries",
                                            TestOrg.entryBody("Into a closing wallet", bank, wallet.accountId(), 5_000),
                                            Keys.fresh()),
                            number == 0 ? "the closing" : "the entry"));
            Api.Reply closing = raced.get(0);
            Api.Reply entry = raced.get(1);
            Api.Reply now = api.get("/api/v1/wallets/" + wallet.id()).expect(200);
            if (closing.status() == 200) {
                assertThat(entry.status())
                        .as("the entry after the closing → " + entry.text())
                        .isEqualTo(422);
                assertThat(entry.problem()).isEqualTo("account-closed");
                assertThat(now.string("/status")).isEqualTo("closed");
                assertThat(now.number("/account/balance/balance")).isZero();
            } else {
                assertThat(closing.status())
                        .as("the closing after the entry → " + closing.text())
                        .isEqualTo(409);
                assertThat(closing.problem()).isEqualTo("account-has-balance");
                assertThat(entry.status()).isEqualTo(201);
                assertThat(now.number("/account/balance/balance")).isEqualTo(5_000);
            }
        }
        Invariants.hold(organization.id);
    }

    /**
     * A custom group closed while accounts are created inside it and one of its closed accounts is reopened: each of
     * them takes the group's row before its own (ADR 31), and the closing reads the group's active accounts under that
     * lock. It ends one way only: the group closed, and every creation and the reopening refused as parent-account-closed;
     * or the group open, its closing refused as account-has-active-children, and every creation and the reopening done.
     * Never an active account in a closed group.
     */
    @Test
    void aGroupClosedWhileAccountsAreCreatedAndReopenedInsideItEndsOneWayOnly() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID expenses = expensesGroup(api);
        int creations = Concurrency.threads(6, 14);
        for (int round = 1; round <= Concurrency.rounds() * 2; round++) {
            String code = "5000.G"
                    + UUID.randomUUID()
                            .toString()
                            .replace("-", "")
                            .substring(0, 8)
                            .toUpperCase(Locale.ROOT);
            UUID group = account(api, expenses, code, "group").expect(201).id();
            UUID closed =
                    account(api, group, code + ".OLD", "posting").expect(201).id();
            api.post("/api/v1/accounts/" + closed + "/close", null).expect(200);
            List<Api.Reply> raced = Concurrency.round(
                    "a group closed while accounts are created and reopened inside it",
                    creations + 2,
                    creations + 2,
                    number -> Concurrency.noServerError(
                            switch (number) {
                                case 0 -> api.post("/api/v1/accounts/" + group + "/close", null);
                                case 1 -> api.post("/api/v1/accounts/" + closed + "/reopen", null);
                                default -> account(api, group, code + ".N" + number, "posting");
                            },
                            number == 0 ? "the closing" : number == 1 ? "the reopening" : "a creation"));
            Api.Reply closing = raced.getFirst();
            Api.Reply reopening = raced.get(1);
            List<Api.Reply> created = raced.subList(2, raced.size());
            if (closing.status() == 200) {
                assertThat(raced.subList(1, raced.size()))
                        .as("what met the group closed")
                        .allSatisfy(reply -> {
                            assertThat(reply.status()).as(reply.text()).isEqualTo(409);
                            assertThat(reply.problem()).isEqualTo("parent-account-closed");
                        });
            } else {
                assertThat(closing.status())
                        .as("the closing of a group with an account inside → " + closing.text())
                        .isEqualTo(409);
                assertThat(closing.problem()).isEqualTo("account-has-active-children");
                assertThat(reopening.status())
                        .as("the reopening in an open group → " + reopening.text())
                        .isEqualTo(200);
                assertThat(created)
                        .as("creations in an open group")
                        .allSatisfy(reply ->
                                assertThat(reply.status()).as(reply.text()).isEqualTo(201));
            }
            assertThat(activeInClosedGroups(organization.id))
                    .as("active accounts in a closed group")
                    .isZero();
            Invariants.hold(organization.id);
        }
    }

    private static UUID expensesGroup(Api api) {
        for (tools.jackson.databind.JsonNode account :
                api.get("/api/v1/accounts").expect(200).at("/items")) {
            if ("5000".equals(account.get("code").asString())) {
                return UUID.fromString(account.get("id").asString());
            }
        }
        throw new AssertionError("The chart has no expenses group 5000");
    }

    /** Asks for a custom account of that kind under the parent: a posting one in COP that may go negative. */
    private static Api.Reply account(Api api, UUID parent, String code, String kind) {
        Map<String, Object> body = new java.util.HashMap<>(
                Map.of("parentId", parent, "code", code, "name", "Synthetic " + kind + " of the races", "kind", kind));
        if (kind.equals("posting")) {
            body.put("currency", "COP");
        }
        return api.post("/api/v1/accounts", body, Keys.fresh());
    }

    private static long activeInClosedGroups(UUID organizationId) {
        return TestApplication.jdbc()
                .sql("""
                        SELECT count(*) FROM accounts.accounts c JOIN accounts.accounts p ON p.id = c.parent_id
                        WHERE c.organization_id = :org AND c.status = 'active' AND p.status = 'closed'""")
                .param("org", organizationId)
                .query(Long.class)
                .single();
    }
}
