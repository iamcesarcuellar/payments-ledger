package com.iamcesarcuellar.ledger.testing;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.common.secrets.SecretBox;
import com.iamcesarcuellar.ledger.payments.rail.simulator.RailSignatures;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * What the stack's tests do against the real services (ADR 143): the rail and the bank are the simulator's, the events
 * travel through Kafka and the workers apply them, so every step waits for its outcome with a limit, never a fixed time.
 * Payments come from the rail's external participant, through the simulator's own API, as the panel's simulator sends
 * them; the bank's and the rail's days are closed through it too.
 */
public final class StackScenario {

    public static final Duration WAIT = Duration.ofSeconds(90);

    /** The source of the synthetic identifiers that must differ from run to run: a strong one, as for any identifier. */
    private static final SecureRandom IDENTIFIERS = new SecureRandom();

    private StackScenario() {}

    /** An account number of ten digits that the simulated bank pays (it ends in none of 0001, 0004, 0006 or 0090). */
    public static String accountNumber() {
        return "40" + String.format("%05d", IDENTIFIERS.nextInt(100_000)) + "201";
    }

    /** A new mobile key of the wallet, registered at the simulated rail and active; answers its value. */
    public static String mobileKey(Api api, TestOrg.Wallet wallet) {
        String value = Synthetic.mobile();
        Api.Reply key = api.post(
                        "/api/v1/wallets/" + wallet.id() + "/payment-keys",
                        Map.of("type", "mobile", "value", value),
                        Keys.fresh())
                .expect(201);
        assertThat(key.string("/status")).as("the key, registered at the rail").isEqualTo("active");
        return value;
    }

    /** The organization's participant at the simulated rail, which it became by registering its first key. */
    public static String participant(UUID organizationId) {
        return Await.value("the organization enrolled at the rail", WAIT, () -> {
            for (JsonNode item : Stack.simulator("GET", "/api/v1/participants", null)
                    .expect(200)
                    .at("/items")) {
                if (organizationId.toString().equals(item.path("reference").asString(null))) {
                    return item.path("id").asString();
                }
            }
            return null;
        });
    }

    /** Sends a payment of the rail's external participant to the key; answers the transfer as the rail first saw it. */
    public static JsonNode send(String key, long amount) {
        Map<String, Object> order = new LinkedHashMap<>();
        order.put("key", Map.of("type", "mobile", "value", key));
        order.put("amount", amount);
        order.put("payerName", "Synthetic payer");
        // Drawn, as every value the check of the logs looks for (ADR 179): a fixed 0000000001 is also the name nginx
        // gives its first temporary file, which a line of its log may name.
        order.put("payerAccount", accountNumber());
        order.put(
                "endToEndId",
                "E2E"
                        + UUID.randomUUID()
                                .toString()
                                .replace("-", "")
                                .substring(0, 24)
                                .toUpperCase(Locale.ROOT));
        return Stack.simulator("POST", "/api/v1/transfers", order).expect(201).json();
    }

    /** Waits until the rail is done with a transfer, and answers it as it ended. */
    public static JsonNode transferEnded(String transferId) {
        return Await.value("the rail ending transfer " + transferId, WAIT, () -> {
            JsonNode transfer = Stack.simulator("GET", "/api/v1/transfers/" + transferId, null)
                    .expect(200)
                    .json();
            return "pending".equals(transfer.path("status").asString(null)) ? null : transfer;
        });
    }

    /** The ledger's payment of a transfer, once it is no longer only accepted. */
    public static JsonNode paymentOf(Api api, String transferId) {
        return Await.value("the ledger's payment of transfer " + transferId, WAIT, () -> {
            for (JsonNode payment :
                    api.get("/api/v1/payments?limit=200").expect(200).at("/items")) {
                if (transferId.equals(payment.path("railTransactionId").asString(null))
                        && !"accepted".equals(payment.path("status").asString(null))) {
                    return payment;
                }
            }
            return null;
        });
    }

    /** A payment to the key that the rail settled and the ledger completed; answers the ledger's payment. */
    public static JsonNode pay(Api api, String key, long amount) {
        JsonNode transfer = transferEnded(send(key, amount).path("id").asString());
        assertThat(transfer.path("status").asString(null))
                .as("the rail settled it: " + transfer)
                .isEqualTo("settled");
        JsonNode payment = paymentOf(api, transfer.path("id").asString());
        assertThat(payment.path("status").asString(null))
                .as("the ledger completed it: " + payment)
                .isEqualTo("completed");
        return payment;
    }

    /** Deposits at the simulated bank, into the organization's account there. */
    public static void deposit(String participant, long amount) {
        Stack.simulator(
                        "POST",
                        "/api/v1/bank/deposits",
                        Map.of(
                                "participantId",
                                participant,
                                "amount",
                                amount,
                                "reference",
                                "DEP-" + UUID.randomUUID().toString().substring(0, 12)))
                .expect(201);
    }

    /** Closes the simulated bank's business day: it answers every batch it holds. */
    public static void closeBankDay() {
        Api.Reply closed = Stack.simulator("POST", "/api/v1/bank/day-closes", null);
        assertThat(closed.status()).as(closed.text()).isIn(200, 201);
    }

    /** Closes the simulated rail's settlement day: every participant gets its settlement file. */
    public static void closeRailDay() {
        Api.Reply closed = Stack.simulator("POST", "/api/v1/settlement/day-closes", null);
        assertThat(closed.status()).as(closed.text()).isIn(200, 201);
    }

    /** Asks the simulator to put so many differences of each kind in the participant's next settlement file. */
    public static void askDifferences(
            String participant, int omitted, int phantom, int altered, int duplicate, int late) {
        Stack.simulator(
                        "PUT",
                        "/api/v1/settlement/requests/" + participant,
                        Map.of(
                                "omitted",
                                omitted,
                                "phantom",
                                phantom,
                                "altered",
                                altered,
                                "duplicate",
                                duplicate,
                                "late",
                                late))
                .expect(200);
    }

    /** Reads the organization's mailbox at the rail until its file of that number is reconciled; answers the file. */
    public static JsonNode reconciled(Api api, int sequence) {
        return Await.value("settlement file " + sequence + " reconciled", WAIT, () -> {
            api.post("/api/v1/reconciliation/mailbox/read", null).expect(200);
            for (JsonNode file : api.get("/api/v1/reconciliation/settlement-files?limit=50")
                    .expect(200)
                    .at("/items")) {
                if (file.path("sequence").asInt() == sequence
                        && "reconciled".equals(file.path("status").asString(null))) {
                    return file;
                }
            }
            return null;
        });
    }

    /** A destination of the wallet at a bank the simulator pays, and a payout to it; answers the payout. */
    public static UUID payout(Api api, TestOrg.Wallet wallet, long amount) {
        UUID destination = api.post(
                        "/api/v1/wallets/" + wallet.id() + "/payout-destinations",
                        Map.of("bankCode", "9001", "accountType", "savings", "accountNumber", accountNumber()),
                        Keys.fresh())
                .expect(201)
                .id();
        return api.post(
                        "/api/v1/payouts",
                        Map.of("walletId", wallet.id(), "destinationId", destination, "amount", amount),
                        Keys.fresh())
                .expect(201)
                .id();
    }

    public static String payoutStatus(Api api, UUID payout) {
        return api.get("/api/v1/payouts/" + payout).expect(200).string("/status");
    }

    /**
     * A message of a participant to the simulator's signed endpoints, signed with its key (ADR 42, 67, 174): the key
     * the stack's ledger keeps for it, read from the stack's database and opened with the stack's own example key.
     */
    public static Api.Reply signed(String participant, String path, byte[] body, String contentType) {
        SecretBox box = SecretBox.of(
                SecretBox.parse(System.getenv()
                        .getOrDefault("LEDGER_SECRETS_KEYS", "local-1:bG9jYWwtb25seS1leGFtcGxlLWtleS1vZi1sZWRnZXI=")),
                System.getenv().getOrDefault("LEDGER_SECRETS_ACTIVEKEY", "local-1"));
        RailSignatures signatures = new RailSignatures(
                id -> Stack.jdbc()
                        .sql("""
                                SELECT k.organization_id, k.signing_key FROM payments.rail_participants p
                                JOIN payments.rail_keys k ON k.organization_id = p.organization_id
                                WHERE p.participant_id = :id""")
                        .param("id", id)
                        .query((rs, row) -> {
                            String key = box.open(
                                    rs.getString("signing_key"),
                                    "payments.rail_keys.signing_key:" + rs.getObject("organization_id", UUID.class));
                            UsedSecrets.note(key);
                            return RailSignatures.keyBytes(key);
                        })
                        .optional(),
                Duration.ofSeconds(30),
                Clock.systemUTC());
        RailSignatures.Signature signature = signatures.signRequest(participant, "POST", path, body);
        return Stack.simulatorSigned(
                path,
                body,
                contentType,
                Map.of(
                        RailSignatures.PARTICIPANT_HEADER, signature.participant(),
                        RailSignatures.TIMESTAMP_HEADER, signature.timestamp(),
                        RailSignatures.SIGNATURE_HEADER, signature.value()));
    }

    /**
     * The invariants of one organization, evaluated now by the stack's worker, as make invariants does: no rule fails,
     * and once the worker has measured its consumers again, none is left that cannot be evaluated: every rule holds.
     */
    public static void invariantsHold(UUID organizationId) {
        Stack.awaitQuiet(WAIT);
        // Each evaluation answers when it has finished, and one over a large history takes minutes: room for two.
        Await.until("every invariant of " + organizationId + " holding", Duration.ofMinutes(30), () -> {
            Api.Reply reply = Stack.worker("POST", "/invariants/" + organizationId);
            if (reply.status() != 200) {
                return false;
            }
            JsonNode answer = reply.json();
            if (answer.path("organizationsFailing").asLong() > 0) {
                throw new AssertionError("An invariant of " + organizationId + " fails: " + reply.text());
            }
            return answer.path("ok").asBoolean(false)
                    && answer.path("rulesNotEvaluable").asLong() == 0;
        });
    }
}
