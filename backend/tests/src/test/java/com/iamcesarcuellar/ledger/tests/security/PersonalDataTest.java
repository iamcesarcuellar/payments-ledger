package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.common.privacy.Masks;
import com.iamcesarcuellar.ledger.identity.Role;
import com.iamcesarcuellar.ledger.payments.KeyType;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.StackScenario;
import com.iamcesarcuellar.ledger.testing.Synthetic;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRailDesk;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * People's documents and bank accounts at the API's edge (ADR 180): every answer shows them masked, whoever asks, to
 * their last characters, at most four and never more than half of them; whole only where an answer needs them, each with
 * its permission: the merchant's document on its withholding summary, with personal.data.view, and the batch file for
 * the bank, with payout.batches.close. What idempotency keeps of an answer is the masked answer.
 */
@Tag("security")
class PersonalDataTest {

    private static final ZoneId COLOMBIA = ZoneId.of("America/Bogota");

    @Test
    void aMaskShowsTheLastCharactersAtMostFourAndNeverHalf() {
        assertThat(Masks.masked("9990000123")).isEqualTo("****0123");
        assertThat(Masks.masked("999000222-3")).isEqualTo("****22-3");
        assertThat(Masks.masked("0000000000000000000001")).isEqualTo("****0001");
        assertThat(Masks.masked("1234567")).as("seven characters show three").isEqualTo("****567");
        assertThat(Masks.masked("123")).as("three show one").isEqualTo("****3");
        assertThat(Masks.masked("1")).as("one shows none").isEqualTo("****");
        assertThat(Masks.masked("")).isEqualTo("****");
        assertThat(Masks.masked(null)).isNull();
    }

    @Test
    void documentsAndAccountsLeaveMaskedWhoeverAsks() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        List<Api> readers =
                List.of(api, organization.owner(), organization.member(Role.ADMIN), organization.member(Role.VIEWER));
        TestOrg.Wallet wallet = organization.wallet("customer");
        String document = Synthetic.document();
        String account = StackScenario.accountNumber();
        String wallets = "/api/v1/wallets/" + wallet.id();

        Api.Reply given = api.put(wallets + "/holder/document", Map.of("type", "cc", "number", document))
                .expect(200);
        assertMasked(given, "/holder/document/number", document);
        for (Api reader : readers) {
            assertMasked(reader.get(wallets).expect(200), "/holder/document/number", document);
        }

        Api.Reply key = api.post(wallets + "/payment-keys", Map.of("type", "document"), Keys.fresh())
                .expect(201);
        assertMasked(key, "/value", document);
        for (Api reader : readers) {
            Api.Reply keys = reader.get(wallets + "/payment-keys").expect(200);
            assertMasked(keys, "/items/0/value", document);
        }

        String destinationKey = Keys.fresh();
        Map<String, String> destinationBody =
                Map.of("bankCode", "9001", "accountType", "savings", "accountNumber", account);
        Api.Reply destination = api.post(wallets + "/payout-destinations", destinationBody, destinationKey)
                .expect(201);
        assertMasked(destination, "/accountNumber", account);
        assertMasked(destination, "/holder/documentNumber", document);
        Api.Reply replayed = api.post(wallets + "/payout-destinations", destinationBody, destinationKey)
                .expect(201);
        assertThat(replayed.replayed()).isTrue();
        assertMasked(replayed, "/accountNumber", account);
        for (Api reader : readers) {
            assertMasked(reader.get(wallets + "/payout-destinations").expect(200), "/items/0/accountNumber", account);
        }

        organization.fund(wallet, 400_000);
        UUID payout = api.post(
                        "/api/v1/payouts",
                        Map.of("walletId", wallet.id(), "destinationId", destination.id(), "amount", 150_000),
                        Keys.fresh())
                .expect(201)
                .id();
        for (Api reader : readers) {
            Api.Reply read = reader.get("/api/v1/payouts/" + payout).expect(200);
            assertMasked(read, "/destination/accountNumber", account);
            assertMasked(read, "/destination/holder/documentNumber", document);
        }
        String batch = api.post("/api/v1/payouts/batches", null).expect(201).string("/items/0/id");
        Api.Reply detail = api.get("/api/v1/payouts/batches/" + batch).expect(200);
        assertThat(detail.text()).doesNotContain(account).doesNotContain(document);
        String file = new String(
                api.get("/api/v1/payouts/batches/" + batch + "/file")
                        .expect(200)
                        .bytes(),
                StandardCharsets.UTF_8);
        assertThat(file)
                .as("the batch file for the bank, with payout.batches.close, carries them whole")
                .contains(account)
                .contains(document);
        // Whoever reads payouts but may not close a batch reads the batch, and not its file.
        Api viewer = organization.member(Role.VIEWER);
        viewer.get("/api/v1/payouts/batches/" + batch).expect(200);
        Api.Reply withheld = viewer.get("/api/v1/payouts/batches/" + batch + "/file");
        assertThat(withheld.status()).as(withheld.text()).isEqualTo(403);
        assertThat(withheld.problem()).isEqualTo("permission-denied");

        TestRailDesk.Transfer transfer = TestRailDesk.order(KeyType.DOCUMENT, document, 70_000);
        TestRailDesk.deliver(transfer).expect(200);
        UUID payment = Scenario.paymentOf(api, transfer);
        for (Api reader : readers) {
            Api.Reply read = reader.get("/api/v1/payments/" + payment).expect(200);
            assertThat(read.string("/payer/account")).isEqualTo("****0001");
            assertMasked(read, "/key/value", document);
        }

        assertThat(TestApplication.jdbc()
                        .sql("""
                                SELECT count(*) FROM common.idempotency_keys
                                WHERE scope_id = :organization
                                  AND (position(convert_to(:account, 'UTF8') IN body) > 0
                                    OR position(convert_to(:document, 'UTF8') IN body) > 0)""")
                        .param("organization", organization.id)
                        .param("account", account)
                        .param("document", document)
                        .query(Long.class)
                        .single())
                .as("the answers idempotency keeps carry neither whole")
                .isZero();
    }

    @Test
    void theWithholdingSummaryCarriesTheDocumentWholeOnlyWithItsPermission() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet merchant = organization.wallet("merchant");
        String document = Synthetic.document();
        api.put("/api/v1/wallets/" + merchant.id() + "/holder/document", Map.of("type", "cc", "number", document))
                .expect(200);
        api.post(
                        "/api/v1/pricing/agent",
                        Map.of(
                                "legalName",
                                "Synthetic agent SAS",
                                "nit",
                                "999000111-4",
                                "address",
                                "Calle 10 # 00-00 (synthetic)",
                                "city",
                                "Medellín"),
                        Keys.fresh())
                .expect(201);
        String summary = "/api/v1/reports/withholding-summary?walletId=" + merchant.id() + "&year="
                + LocalDate.ofInstant(TestApplication.CLOCK.instant(), COLOMBIA).getYear();
        Map<String, Api> whole = Map.of(
                "the owner", organization.owner(),
                "an admin", organization.member(Role.ADMIN),
                "a token with personal.data.view", organization.token(List.of("pricing.view", "personal.data.view")));
        Map<String, Api> masked = Map.of(
                "an operator", organization.member(Role.OPERATOR),
                "a viewer", organization.member(Role.VIEWER),
                "a token without it", organization.token(List.of("pricing.view")));
        whole.forEach(
                (who, reader) -> assertThat(reader.get(summary).expect(200).string("/merchant/document/number"))
                        .as(who)
                        .isEqualTo(document));
        masked.forEach((who, reader) -> {
            Api.Reply read = reader.get(summary).expect(200);
            assertThat(read.string("/merchant/document/number")).as(who).isEqualTo(Masks.masked(document));
            assertThat(read.text()).as(who).doesNotContain(document);
        });
    }

    /**
     * An entry never changes, so the ledger names no person (ADR 180): the entries and holds of a payment, its refund and
     * a payout name the payment by the rail's identifier and the destination by its bank, never the payer, the holder,
     * a document or an account.
     */
    @Test
    void theLedgerNamesNoPerson() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        String document = Synthetic.document();
        String account = StackScenario.accountNumber();
        String wallets = "/api/v1/wallets/" + wallet.id();
        api.put(wallets + "/holder/document", Map.of("type", "cc", "number", document))
                .expect(200);
        api.post(wallets + "/payment-keys", Map.of("type", "document"), Keys.fresh())
                .expect(201);
        TestRailDesk.Transfer transfer = TestRailDesk.order(KeyType.DOCUMENT, document, 90_000);
        TestRailDesk.deliver(transfer).expect(200);
        TestRailDesk.settle(transfer).expect(204);
        UUID payment = Scenario.paymentOf(api, transfer);
        api.post(
                        "/api/v1/payments/" + payment + "/refunds",
                        Map.of("amount", 10_000, "reason", "goods_returned"),
                        Keys.fresh())
                .expect(201);
        UUID destination = api.post(
                        wallets + "/payout-destinations",
                        Map.of("bankCode", "9001", "accountType", "savings", "accountNumber", account),
                        Keys.fresh())
                .expect(201)
                .id();
        organization.fund(wallet, 400_000);
        api.post(
                        "/api/v1/payouts",
                        Map.of("walletId", wallet.id(), "destinationId", destination, "amount", 150_000),
                        Keys.fresh())
                .expect(201);

        List<String> descriptions = TestApplication.jdbc()
                .sql("""
                        SELECT description FROM ledger.entries WHERE organization_id = :organization
                        UNION ALL SELECT description FROM ledger.holds WHERE organization_id = :organization""")
                .param("organization", organization.id)
                .query(String.class)
                .list();
        assertThat(descriptions)
                .as("the entries and holds of the payment, its refund and the payout")
                .hasSizeGreaterThanOrEqualTo(3)
                .anySatisfy(description -> assertThat(description).contains(transfer.transactionId()))
                .allSatisfy(description -> assertThat(description)
                        .doesNotContain("Synthetic payer")
                        .doesNotContain("Synthetic holder")
                        .doesNotContain(document)
                        .doesNotContain(account)
                        .doesNotContain("0000000000000000000001"));
    }

    /** The value at the pointer is the masked one, and the whole value appears nowhere in the answer. */
    private static void assertMasked(Api.Reply reply, String pointer, String whole) {
        assertThat(reply.string(pointer)).as(pointer).isEqualTo("****" + whole.substring(whole.length() - 4));
        assertThat(reply.text()).as("the whole value, anywhere in the answer").doesNotContain(whole);
    }
}
