package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.common.jobs.JobStatusMonitor;
import com.iamcesarcuellar.ledger.identity.Role;
import com.iamcesarcuellar.ledger.payments.KeyType;
import com.iamcesarcuellar.ledger.simulator.messages.StatementMessages;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Footprint;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Jobs;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.SettlementDay;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestEvents;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRail;
import com.iamcesarcuellar.ledger.testing.TestRailDesk;
import com.iamcesarcuellar.ledger.testing.TestSettlementFiles;
import com.iamcesarcuellar.ledger.testing.WebhookReceiver;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Answers of webhooks, movements and reconciliation that no other test asks for, one test each.
 *
 * <p>Webhooks: destinations and deliveries that are not found, addresses and types a destination does not take, a
 * destination that is not active, and a creation or a rotation replayed without the secret. Movements: the parameters
 * they cannot read. Reconciliation: what it does not have, an organization that is no participant of the rail or
 * whose rail does not answer, the filters and pages of its lists, an organization with one member, a proposal
 * cancelled because its difference closed on its own, late differences caused by the ledger and by a reversal, and
 * the settlement files the simulated rail never writes: files that do not add up or declare a document type, files
 * that conflict with one kept, and files that arrive before the one they follow.
 */
@Tag("edge-cases")
class WebhookAndReconciliationAnswersTest {

    private static final String UNREACHABLE = "http://127.0.0.1:9/synthetic-hook";
    private static final String MAILBOX = "/api/v1/reconciliation/mailbox/read";
    private static final String FILES = "/api/v1/reconciliation/settlement-files";
    private static final String DIFFERENCES = "/api/v1/reconciliation/differences";
    private static final ZoneId COLOMBIA = ZoneId.of("America/Bogota");

    /** A destination that does not exist, or that is another organization's, is not found by any of its actions. */
    @Test
    void aDestinationTheOrganizationDoesNotHaveIsNotFoundByAnyAction() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg other = TestOrg.create();
        UUID foreign = other.api()
                .post("/api/v1/webhooks", destination(UNREACHABLE), Keys.fresh())
                .expect(201)
                .id();
        for (UUID webhook : List.of(UUID.randomUUID(), foreign)) {
            String path = "/api/v1/webhooks/" + webhook;
            refused(api.get(path), 404, "webhook-not-found");
            refused(api.get(path + "/deliveries"), 404, "webhook-not-found");
            refused(api.get(path + "/deliveries/" + UUID.randomUUID()), 404, "webhook-not-found");
            for (String action : List.of("/pause", "/resume", "/disable")) {
                refused(leavesNothing(organization.id, () -> api.post(path + action, null)), 404, "webhook-not-found");
            }
            refused(
                    leavesNothing(organization.id, () -> api.post(path + "/secret", null, Keys.fresh())),
                    404,
                    "webhook-not-found");
            String resend = path + "/deliveries/" + UUID.randomUUID() + "/resend";
            refused(
                    leavesNothing(organization.id, () -> api.post(resend, null, Keys.fresh())),
                    404,
                    "webhook-not-found");
        }
        assertThat(other.api().get("/api/v1/webhooks/" + foreign).expect(200).string("/status"))
                .as("the other organization's destination is as it was")
                .isEqualTo("active");
    }

    /** A delivery is found only under its own destination: another destination's, or none at all, is not found. */
    @Test
    void aDeliveryIsFoundOnlyUnderItsOwnDestination() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        UUID first = api.post("/api/v1/webhooks", destination(UNREACHABLE), Keys.fresh())
                .expect(201)
                .id();
        UUID second = api.post("/api/v1/webhooks", destination(UNREACHABLE), Keys.fresh())
                .expect(201)
                .id();
        try {
            Scenario.pay(api, key, 36_000);
            TestEvents.publish();
            UUID ofFirst = onlyDelivery(api, first);
            assertThat(onlyDelivery(api, second))
                    .as("each destination has its own delivery")
                    .isNotEqualTo(ofFirst);
            for (UUID delivery : List.of(ofFirst, UUID.randomUUID())) {
                String path = "/api/v1/webhooks/" + second + "/deliveries/" + delivery;
                refused(api.get(path), 404, "webhook-delivery-not-found");
                refused(
                        leavesNothing(organization.id, () -> api.post(path + "/resend", null, Keys.fresh())),
                        404,
                        "webhook-delivery-not-found");
            }
            assertThat(api.get("/api/v1/webhooks/" + first + "/deliveries/" + ofFirst)
                            .expect(200)
                            .string("/delivery/id"))
                    .isEqualTo(ofFirst.toString());
        } finally {
            // Nothing is left for the sender: both destinations end disabled, and their deliveries failed.
            api.post("/api/v1/webhooks/" + first + "/disable", null);
            api.post("/api/v1/webhooks/" + second + "/disable", null);
        }
        Invariants.hold(organization.id);
    }

    /**
     * A destination is an absolute http or https URL of at most 2000 characters, with a host and without user
     * information, a fragment or spaces: any other address is refused and nothing is created. 2000 characters are
     * taken.
     */
    @Test
    void aDestinationWhoseAddressIsNotAPlainWebUrlIsRefused() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String base = "http://127.0.0.1:9/";
        List<String> addresses = List.of(
                "http://synthetic-user:synthetic-password@127.0.0.1:9/hook",
                "https://synthetic-user@127.0.0.1:9/hook",
                "http://127.0.0.1:9/hook#synthetic-fragment",
                "http://127.0.0.1:9/synthetic hook",
                "http://127.0.0.1:9/hook?name=synthetic value",
                base + "a".repeat(2001 - base.length()),
                "ftp://127.0.0.1:9/hook",
                "/hook",
                "http:///hook",
                "");
        for (String address : addresses) {
            Api.Reply reply = leavesNothing(
                    organization.id, () -> api.post("/api/v1/webhooks", destination(address), Keys.fresh()));
            assertThat(reply.status()).as("%s → %s", address, reply.text()).isEqualTo(422);
            assertThat(reply.problem()).as(address).isEqualTo("webhook-url-invalid");
        }
        assertThat(api.get("/api/v1/webhooks").expect(200).at("/items").size())
                .as("nothing was created")
                .isZero();
        String longest = base + "a".repeat(2000 - base.length());
        assertThat(api.post("/api/v1/webhooks", destination(longest), Keys.fresh())
                        .expect(201)
                        .string("/url"))
                .hasSize(2000);
    }

    /** Movements, holds, seals and names outside the catalogue are not offered: the answer names what it refused. */
    @Test
    void aDestinationThatAsksForTypesNotOfferedIsRefusedAndTheAnswerNamesThem() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        Api.Reply movements = refused(
                leavesNothing(
                        organization.id,
                        () -> api.post(
                                "/api/v1/webhooks",
                                destination(UNREACHABLE, List.of("movement.recorded")),
                                Keys.fresh())),
                422,
                "webhook-event-type-not-offered");
        assertThat(strings(movements.at("/eventTypes"))).containsExactly("movement.recorded");
        Api.Reply mixed = refused(
                leavesNothing(
                        organization.id,
                        () -> api.post(
                                "/api/v1/webhooks",
                                destination(
                                        UNREACHABLE,
                                        List.of(
                                                "payment.completed",
                                                "hold.placed",
                                                "seal.created",
                                                "payment.imaginary")),
                                Keys.fresh())),
                422,
                "webhook-event-type-not-offered");
        assertThat(strings(mixed.at("/eventTypes")))
                .as("only the types refused")
                .containsExactly("hold.placed", "seal.created", "payment.imaginary");
        assertThat(api.get("/api/v1/webhooks").expect(200).at("/items").size())
                .as("nothing was created")
                .isZero();
        List<String> offered =
                field(api.get("/api/v1/webhooks/event-types").expect(200).at("/items"), "type");
        assertThat(offered)
                .contains("payment.completed", "settlement_file.rejected")
                .doesNotContain("movement.recorded", "hold.placed", "seal.created");
    }

    /**
     * A paused or a disabled destination takes no resend, and a disabled one is not paused: each answer says how it
     * stands. Pausing a paused one answers it as it is; once resumed, the resend is taken and delivered.
     */
    @Test
    void aDestinationThatIsNotActiveTakesNoResendAndADisabledOneIsNotPaused() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        WebhookReceiver receiver = WebhookReceiver.start();
        try {
            UUID webhook = api.post("/api/v1/webhooks", destination(receiver.url()), Keys.fresh())
                    .expect(201)
                    .id();
            Scenario.pay(api, key, 39_000);
            TestEvents.publish();
            UUID delivery = onlyDelivery(api, webhook);
            String path = "/api/v1/webhooks/" + webhook;
            String resend = path + "/deliveries/" + delivery + "/resend";
            assertThat(api.post(path + "/pause", null).expect(200).string("/status"))
                    .isEqualTo("paused");
            assertThat(api.post(path + "/pause", null).expect(200).string("/status"))
                    .as("paused again, as it is")
                    .isEqualTo("paused");
            notActive(leavesNothing(organization.id, () -> api.post(resend, null, Keys.fresh())), webhook, "paused");
            assertThat(api.post(path + "/disable", null).expect(200).string("/status"))
                    .isEqualTo("disabled");
            notActive(leavesNothing(organization.id, () -> api.post(resend, null, Keys.fresh())), webhook, "disabled");
            notActive(leavesNothing(organization.id, () -> api.post(path + "/pause", null)), webhook, "disabled");
            assertThat(api.get(path + "/deliveries/" + delivery).expect(200).string("/delivery/status"))
                    .as("disabling ended the waiting delivery")
                    .isEqualTo("failed");
            assertThat(receiver.received()).as("nothing was sent meanwhile").isEmpty();
            assertThat(api.post(path + "/resume", null).expect(200).string("/status"))
                    .isEqualTo("active");
            assertThat(api.post(resend, null, Keys.fresh()).expect(202).string("/delivery/status"))
                    .isEqualTo("pending");
            Jobs.sendWebhooks();
            assertThat(api.get(path + "/deliveries/" + delivery).expect(200).string("/delivery/status"))
                    .isEqualTo("delivered");
            assertThat(receiver.received()).hasSize(1);
        } finally {
            receiver.stop();
        }
        Invariants.hold(organization.id);
    }

    /**
     * Creating a destination and rotating its secret, sent again with the same key, answer the first answer again,
     * marked as a replay and without the secret, and do nothing twice: one destination, one rotation.
     */
    @Test
    void aReplayedCreationOrRotationAnswersWithoutTheSecretAndDoesNothingTwice() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        Map<String, Object> body = destination(UNREACHABLE);
        String creationKey = Keys.fresh();
        Api.Reply created = api.post("/api/v1/webhooks", body, creationKey).expect(201);
        assertThat(created.replayed()).isFalse();
        assertThat(created.string("/secret")).isNotBlank();
        Api.Reply createdAgain = api.post("/api/v1/webhooks", body, creationKey).expect(201);
        assertThat(createdAgain.replayed()).isTrue();
        assertThat(createdAgain.id()).isEqualTo(created.id());
        assertThat(createdAgain.at("/secret").isMissingNode())
                .as("a replay never shows the secret")
                .isTrue();
        assertThat(createdAgain.headers().firstValue("Location"))
                .isEqualTo(created.headers().firstValue("Location"));
        assertThat(api.get("/api/v1/webhooks").expect(200).at("/items").size())
                .as("one destination")
                .isEqualTo(1);
        String rotation = "/api/v1/webhooks/" + created.id() + "/secret";
        String rotationKey = Keys.fresh();
        Api.Reply rotated = api.post(rotation, null, rotationKey).expect(200);
        assertThat(rotated.replayed()).isFalse();
        assertThat(rotated.string("/secret")).isNotBlank().isNotEqualTo(created.string("/secret"));
        TestApplication.CLOCK.advance(Duration.ofSeconds(2));
        Api.Reply rotatedAgain = api.post(rotation, null, rotationKey).expect(200);
        assertThat(rotatedAgain.replayed()).isTrue();
        assertThat(rotatedAgain.at("/secret").isMissingNode())
                .as("a replay never shows the secret")
                .isTrue();
        assertThat(rotatedAgain.string("/secretRotatedAt")).isEqualTo(rotated.string("/secretRotatedAt"));
        assertThat(api.get("/api/v1/webhooks/" + created.id()).expect(200).string("/secretRotatedAt"))
                .as("the replay rotated nothing")
                .isEqualTo(rotated.string("/secretRotatedAt"));
        Api.Reply rotatedOnceMore = api.post(rotation, null, Keys.fresh()).expect(200);
        assertThat(rotatedOnceMore.string("/secretRotatedAt"))
                .as("another key rotates it, later")
                .isNotEqualTo(rotated.string("/secretRotatedAt"));
    }

    /**
     * The movements of an account answer invalid-parameter, naming it, for a date that is not an instant, a period
     * that does not end after it starts, a cursor no page of movements gave, a limit outside 1 to 200, an account
     * identifier that is not one, and a group, whose movements belong to its posting accounts.
     */
    @Test
    void theMovementsOfAnAccountRefuseWhatTheyCannotReadAndGroups() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        organization.fund(wallet, 10_000);
        organization.fund(wallet, 20_000);
        TestEvents.publish();
        String movements = "/api/v1/accounts/" + wallet.accountId() + "/movements";
        Api.Reply page = api.get(movements + "?limit=1").expect(200);
        assertThat(page.at("/items").size()).isEqualTo(1);
        String cursor = page.string("/nextCursor");
        assertThat(cursor).isNotNull();
        assertThat(api.get(movements + "?limit=1&cursor=" + cursor)
                        .expect(200)
                        .at("/items")
                        .size())
                .isEqualTo(1);
        String now = TestApplication.CLOCK.instant().toString();
        invalidParameter(api.get(movements + "?from=yesterday"), "from");
        invalidParameter(api.get(movements + "?from=2026-11-28"), "from");
        invalidParameter(api.get(movements + "?to=2026-13-01T00:00:00Z"), "to");
        invalidParameter(api.get(movements + "/summary?to=2026-11-28T25:00:00Z"), "to");
        invalidParameter(api.get(movements + "/summary?from=" + now + "&to=" + now), "to");
        invalidParameter(api.get(movements + "?cursor=not-a-cursor"), "cursor");
        invalidParameter(api.get(movements + "?cursor=" + sixteenByteCursor()), "cursor");
        invalidParameter(api.get(movements + "?limit=0"), "limit");
        invalidParameter(api.get(movements + "?limit=201"), "limit");
        invalidParameter(api.get(movements + "?limit=ten"), "limit");
        UUID group = firstGroup(api);
        invalidParameter(api.get("/api/v1/accounts/" + group + "/movements"), "accountId");
        invalidParameter(api.get("/api/v1/accounts/" + group + "/movements/summary"), "accountId");
        invalidParameter(api.get("/api/v1/accounts/not-an-identifier/movements"), "accountId");
        refused(api.get("/api/v1/accounts/" + UUID.randomUUID() + "/movements"), 404, "account-not-found");
        Invariants.hold(organization.id);
    }

    /**
     * What the organization's reconciliation does not have is not found: a settlement file and its content, a
     * difference and a proposal on it, and a proposed adjustment, read, approved, rejected or withdrawn.
     */
    @Test
    void whatTheReconciliationDoesNotHaveIsNotFound() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        Api owner = organization.owner();
        Scenario.mobileKey(api, organization.wallet("customer"));
        api.post(MAILBOX, null).expect(200);
        UUID unknown = UUID.randomUUID();
        Map<String, String> note = Map.of("note", "A synthetic note");
        refused(api.get(FILES + "/" + unknown), 404, "settlement-file-not-found");
        refused(api.get(FILES + "/" + unknown + "/content"), 404, "settlement-file-not-found");
        refused(api.get(DIFFERENCES + "/" + unknown), 404, "difference-not-found");
        refused(
                leavesNothing(organization.id, () -> api.post(adjustments(unknown), note, Keys.fresh())),
                404,
                "difference-not-found");
        refused(api.get("/api/v1/reconciliation/adjustments/" + unknown), 404, "adjustment-not-found");
        refused(
                leavesNothing(organization.id, () -> owner.post(adjustment(unknown, "approve"), note, Keys.fresh())),
                404,
                "adjustment-not-found");
        refused(
                leavesNothing(organization.id, () -> owner.post(adjustment(unknown, "reject"), note, Keys.fresh())),
                404,
                "adjustment-not-found");
        refused(
                leavesNothing(organization.id, () -> owner.post(adjustment(unknown, "withdraw"), null, Keys.fresh())),
                404,
                "adjustment-not-found");
    }

    /** An organization that never had a payment key is no participant of the rail, and its mailbox is not read. */
    @Test
    void theMailboxOfAnOrganizationThatIsNoParticipantOfTheRailIsNotRead() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        refused(leavesNothing(organization.id, () -> api.post(MAILBOX, null)), 409, "not-a-rail-participant");
        assertThat(api.get("/api/v1/reconciliation/proof")
                        .expect(200)
                        .at("/reconciled")
                        .asBoolean())
                .isFalse();
        Scenario.mobileKey(api, organization.wallet("customer"));
        Api.Reply read = api.post(MAILBOX, null).expect(200);
        assertThat(read.at("/answered").asBoolean())
                .as("a participant from its first key")
                .isTrue();
        assertThat(read.number("/entries")).isZero();
    }

    /**
     * Before the ledger first reads the organization's mailbox, the proof shows what the clearing account holds, all in
     * transit, as it does after a read with no file yet (ADR 295). Before, every figure was zero until that read, even
     * with money in the account, and the proof held all the same.
     */
    @Test
    void theProofBeforeTheFirstMailboxReadShowsTheClearingBalanceInTransit() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        Scenario.pay(api, key, 25_000);
        JsonNode proof = api.get("/api/v1/reconciliation/proof").expect(200).json();
        assertThat(proof.get("reconciled").asBoolean()).isFalse();
        assertThat(proof.get("ledgerBalance").asLong())
                .as("the clearing account's balance, with no read of the mailbox yet: " + proof)
                .isEqualTo(25_000);
        assertThat(proof.get("inTransit").asLong()).isEqualTo(25_000);
        assertThat(proof.get("unexplained").asLong()).isZero();
        assertThat(proof.get("holds").asBoolean()).isTrue();
        Invariants.hold(organization.id);
    }

    /** A read of the mailbox the rail does not answer is 503 rail-unavailable; the next read takes the file. */
    @Test
    void aMailboxReadTheRailDoesNotAnswerIsUnavailableAndTheNextOneTakesTheFile() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        String participant = participant(organization);
        Scenario.pay(api, key, 27_000);
        TestEvents.publish();
        SettlementDay.of(participant).publish();
        TestApplication.bean(TestSettlementFiles.class).silenceNextRead(participant);
        refused(leavesNothing(organization.id, () -> api.post(MAILBOX, null)), 503, "rail-unavailable");
        assertThat(files(api, "").size())
                .as("nothing was taken while the rail was silent")
                .isZero();
        assertThat(api.post(MAILBOX, null).expect(200).number("/stored")).isEqualTo(1);
        TestEvents.publish();
        TestApplication.CLOCK.advance(Duration.ofSeconds(6));
        Jobs.reconcile();
        assertThat(files(api, "?status=reconciled").size()).isEqualTo(1);
        assertThat(differences(api, "").size()).isZero();
        Invariants.hold(organization.id);
    }

    /**
     * A run of the reconciliation's job in which the rail answers no read of one organization's mailbox is a failed run,
     * told as MailboxesUnread by the system's health; the next run, answered, ends well again (ADR 220).
     */
    @Test
    void aRunOfTheMailboxesTheRailLeavesUnansweredIsAFailedRun() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        Scenario.mobileKey(api, organization.wallet("customer"));
        JobStatusMonitor monitor = TestApplication.bean(JobStatusMonitor.class);
        TestApplication.bean(TestSettlementFiles.class).silenceNextRead(participant(organization));
        Jobs.readMailboxes();
        monitor.measure();
        JsonNode silent = mailboxJob(api);
        assertThat(silent.get("lastFailure").asString()).isEqualTo("MailboxesUnread");
        Instant failedAt = Instant.parse(silent.get("lastFailedAt").asString());
        TestApplication.CLOCK.advance(Duration.ofSeconds(1));
        Jobs.readMailboxes();
        monitor.measure();
        JsonNode answered = mailboxJob(api);
        assertThat(Instant.parse(answered.get("lastSucceededAt").asString()))
                .as("the next run, which the rail answered")
                .isAfter(failedAt);
        assertThat(Instant.parse(answered.get("lastFailedAt").asString())).isEqualTo(failedAt);
    }

    private static JsonNode mailboxJob(Api api) {
        for (JsonNode job : api.get("/api/v1/health").expect(200).json().get("jobs")) {
            if ("reconciliation-mailbox".equals(job.get("job").asString())) {
                return job;
            }
        }
        throw new AssertionError("The system's health shows no job reconciliation-mailbox");
    }

    /**
     * The differences filter by type, status and file, alone or together, and page by cursor, each once; the files
     * filter by status and page the same way. A code that is not documented, a file that is not an identifier, a
     * cursor no page gave and a limit outside 1 to 200 are invalid-parameter, naming the parameter.
     */
    @Test
    void theListsOfReconciliationFilterPageAndRefuseWhatTheyCannotRead() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        String participant = participant(organization);
        Scenario.pay(api, key, 31_001);
        Scenario.pay(api, key, 31_002);
        TestEvents.publish();
        SettlementDay first = SettlementDay.of(participant);
        first.omit(0);
        first.addPhantom(11_111);
        first.publish();
        reconcile(api);
        Scenario.pay(api, key, 31_003);
        TestEvents.publish();
        SettlementDay.of(participant).addPhantom(22_222).publish();
        reconcile(api);
        Map<String, UUID> found = new HashMap<>();
        for (JsonNode difference : differences(api, "")) {
            String name = "missing_in_rail".equals(difference.path("type").asString(null))
                    ? "omitted"
                    : "phantom " + difference.path("amount").asLong();
            assertThat(found.put(name, id(difference)))
                    .as("one difference each")
                    .isNull();
        }
        assertThat(found).containsOnlyKeys("omitted", "phantom 11111", "phantom 22222");
        UUID omitted = found.get("omitted");
        UUID firstPhantom = found.get("phantom 11111");
        UUID secondPhantom = found.get("phantom 22222");
        decide(organization.owner(), organization.member(Role.ADMIN), firstPhantom);
        Map<Integer, UUID> fileOfNumber = new HashMap<>();
        for (JsonNode file : files(api, "")) {
            fileOfNumber.put(file.path("sequence").asInt(), id(file));
        }
        UUID firstFile = fileOfNumber.get(1);
        UUID secondFile = fileOfNumber.get(2);

        assertThat(ids(differences(api, "?type=missing_in_ledger")))
                .containsExactlyInAnyOrder(firstPhantom, secondPhantom);
        assertThat(ids(differences(api, "?type=missing_in_rail"))).containsExactly(omitted);
        assertThat(ids(differences(api, "?type=duplicate"))).isEmpty();
        assertThat(ids(differences(api, "?status=open"))).containsExactlyInAnyOrder(omitted, secondPhantom);
        assertThat(ids(differences(api, "?status=closed"))).containsExactly(firstPhantom);
        assertThat(ids(differences(api, "?fileId=" + firstFile))).containsExactlyInAnyOrder(omitted, firstPhantom);
        assertThat(ids(differences(api, "?fileId=" + secondFile))).containsExactly(secondPhantom);
        assertThat(ids(differences(api, "?fileId=" + UUID.randomUUID()))).isEmpty();
        assertThat(ids(differences(api, "?type=missing_in_ledger&status=open&fileId=" + secondFile)))
                .containsExactly(secondPhantom);
        assertThat(pagedIds(api, DIFFERENCES, 1))
                .as("one by one, each once")
                .containsExactlyInAnyOrder(omitted, firstPhantom, secondPhantom);
        assertThat(pagedIds(api, DIFFERENCES, 2))
                .as("two by two, each once")
                .containsExactlyInAnyOrder(omitted, firstPhantom, secondPhantom);
        assertThat(ids(files(api, "?status=reconciled"))).containsExactlyInAnyOrder(firstFile, secondFile);
        assertThat(ids(files(api, "?status=rejected"))).isEmpty();
        assertThat(pagedIds(api, FILES, 1)).containsExactlyInAnyOrder(firstFile, secondFile);

        invalidParameter(api.get(DIFFERENCES + "?type=lost"), "type");
        invalidParameter(api.get(DIFFERENCES + "?status=pending"), "status");
        invalidParameter(api.get(DIFFERENCES + "?fileId=not-an-identifier"), "fileId");
        invalidParameter(api.get(DIFFERENCES + "?cursor=not-a-cursor"), "cursor");
        invalidParameter(api.get(DIFFERENCES + "?limit=0"), "limit");
        invalidParameter(api.get(DIFFERENCES + "?limit=201"), "limit");
        invalidParameter(api.get(DIFFERENCES + "?limit=many"), "limit");
        invalidParameter(api.get(FILES + "?status=sleeping"), "status");
        invalidParameter(api.get(FILES + "?cursor=not-a-cursor"), "cursor");
        invalidParameter(api.get(FILES + "?limit=0"), "limit");
        invalidParameter(api.get(FILES + "?limit=201"), "limit");
        Invariants.hold(organization.id);
    }

    /**
     * In an organization with a single member nobody approves an adjustment. The owner's approval or rejection of
     * their own proposal is 403 own-proposal; its API token cannot be given reconciliation.approve (422
     * token-scope-people-only) and is 403 permission-denied when it tries; and a proposal the token makes is the
     * owner's own as well (403 own-proposal). The proposal waits, the difference stays open, no entry is recorded.
     */
    @Test
    void inAnOrganizationWithOneMemberNoAdjustmentIsApproved() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        Api owner = organization.owner();
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        String participant = participant(organization);
        Scenario.pay(api, key, 46_000);
        TestEvents.publish();
        SettlementDay.of(participant).addPhantom(13_000).publish();
        reconcile(api);
        UUID difference = id(onlyOpen(api));
        Map<String, String> note = Map.of("note", "A synthetic note");
        UUID own = owner.post(adjustments(difference), note, Keys.fresh())
                .expect(201)
                .id();
        refused(
                leavesNothing(organization.id, () -> owner.post(adjustment(own, "approve"), note, Keys.fresh())),
                403,
                "own-proposal");
        refused(
                leavesNothing(organization.id, () -> owner.post(adjustment(own, "reject"), note, Keys.fresh())),
                403,
                "own-proposal");
        refused(
                leavesNothing(organization.id, () -> api.post(adjustment(own, "approve"), note, Keys.fresh())),
                403,
                "permission-denied");
        refused(
                owner.post(
                        "/api/v1/organization/tokens",
                        Map.of(
                                "name",
                                "approver " + UUID.randomUUID().toString().substring(0, 8),
                                "scopes",
                                List.of("reconciliation.approve"))),
                422,
                "token-scope-people-only");
        owner.post(adjustment(own, "withdraw"), null, Keys.fresh()).expect(200);
        UUID byToken = api.post(adjustments(difference), note, Keys.fresh())
                .expect(201)
                .id();
        refused(
                leavesNothing(organization.id, () -> owner.post(adjustment(byToken, "approve"), note, Keys.fresh())),
                403,
                "own-proposal");
        assertThat(api.get("/api/v1/reconciliation/adjustments/" + byToken)
                        .expect(200)
                        .string("/status"))
                .isEqualTo("pending");
        assertThat(api.get(DIFFERENCES + "/" + difference).expect(200).string("/difference/status"))
                .isEqualTo("open");
        assertThat(adjustingEntries(organization.id)).isZero();
        Invariants.hold(organization.id);
    }

    /** A difference that its approved adjustment closed takes no other proposal, and that proposal is decided. */
    @Test
    void aDifferenceClosedByItsAdjustmentTakesNoOtherProposal() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        Api owner = organization.owner();
        Api admin = organization.member(Role.ADMIN);
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        String participant = participant(organization);
        Scenario.pay(api, key, 52_000);
        TestEvents.publish();
        SettlementDay.of(participant).addPhantom(14_000).publish();
        reconcile(api);
        UUID difference = id(onlyOpen(api));
        UUID approved = decide(owner, admin, difference).id();
        Map<String, String> note = Map.of("note", "A synthetic note");
        Api.Reply again = refused(
                leavesNothing(organization.id, () -> owner.post(adjustments(difference), note, Keys.fresh())),
                409,
                "difference-not-open");
        assertThat(again.string("/differenceId")).isEqualTo(difference.toString());
        assertThat(again.string("/closedHow")).isEqualTo("adjusted");
        Api.Reply twice = refused(
                leavesNothing(organization.id, () -> admin.post(adjustment(approved, "approve"), note, Keys.fresh())),
                409,
                "adjustment-not-pending");
        assertThat(twice.string("/adjustmentStatus")).isEqualTo("approved");
        refused(
                leavesNothing(organization.id, () -> owner.post(adjustment(approved, "withdraw"), null, Keys.fresh())),
                409,
                "adjustment-not-pending");
        assertThat(adjustingEntries(organization.id)).isEqualTo(1);
        Invariants.hold(organization.id);
    }

    /**
     * A proposal that waits for its decision is cancelled when its difference closes on its own: the line the rail
     * lacked arrives late, in the next day's file. The proposal says why, it is no longer decided or withdrawn, the
     * closed difference takes no other proposal, the event that closed it names the proposal, and no entry is
     * recorded.
     */
    @Test
    void aPendingProposalIsCancelledWhenItsDifferenceClosesOnItsOwn() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        Api owner = organization.owner();
        Api admin = organization.member(Role.ADMIN);
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        String participant = participant(organization);
        Scenario.pay(api, key, 53_001);
        Scenario.pay(api, key, 53_002);
        TestEvents.publish();
        SettlementDay day = SettlementDay.of(participant);
        day.late(day.settled().size() - 1);
        day.publish();
        reconcile(api);
        JsonNode open = onlyOpen(api);
        assertThat(open.path("type").asString(null)).isEqualTo("missing_in_rail");
        UUID difference = id(open);
        Map<String, String> note = Map.of("note", "A synthetic note");
        UUID proposal = owner.post(adjustments(difference), note, Keys.fresh())
                .expect(201)
                .id();
        SettlementDay.of(participant).publish();
        reconcile(api);

        Api.Reply cancelled =
                api.get("/api/v1/reconciliation/adjustments/" + proposal).expect(200);
        assertThat(cancelled.string("/status")).isEqualTo("cancelled");
        assertThat(cancelled.string("/cancelReason")).isEqualTo("late");
        assertThat(cancelled.string("/entryId")).isNull();
        Api.Reply closed = api.get(DIFFERENCES + "/" + difference).expect(200);
        assertThat(closed.string("/difference/status")).isEqualTo("closed");
        assertThat(closed.string("/difference/closedHow")).isEqualTo("late");
        assertThat(closed.number("/difference/lateByMs"))
                .as("how long the line took")
                .isPositive();
        JsonNode step = historyStep(closed, "cancelled");
        assertThat(step.path("detail").asString(null)).isEqualTo("late");
        assertThat(step.path("adjustmentId").asString(null)).isEqualTo(proposal.toString());

        Api.Reply approval = refused(
                leavesNothing(organization.id, () -> admin.post(adjustment(proposal, "approve"), note, Keys.fresh())),
                409,
                "adjustment-not-pending");
        assertThat(approval.string("/adjustmentStatus")).isEqualTo("cancelled");
        refused(
                leavesNothing(organization.id, () -> owner.post(adjustment(proposal, "withdraw"), null, Keys.fresh())),
                409,
                "adjustment-not-pending");
        Api.Reply again = refused(
                leavesNothing(organization.id, () -> owner.post(adjustments(difference), note, Keys.fresh())),
                409,
                "difference-not-open");
        assertThat(again.string("/closedHow")).isEqualTo("late");

        List<JsonNode> closings = outboxEvents(organization.id, "reconciliation_difference.closed");
        assertThat(closings).hasSize(1);
        JsonNode closing = closings.getFirst().at("/data");
        assertThat(closing.path("differenceId").asString(null)).isEqualTo(difference.toString());
        assertThat(closing.path("closedHow").asString(null)).isEqualTo("late");
        assertThat(closing.path("cancelledAdjustmentId").asString(null)).isEqualTo(proposal.toString());
        assertThat(adjustingEntries(organization.id)).isZero();
        Invariants.hold(organization.id);
    }

    /**
     * The events of an adjustment called it {@code resolutionId} until version 1 of their bodies was frozen (ADR 140). An
     * event written under that name, as a local topic may still hold, still counts as the adjustment's event: the rule of
     * events finds it, neither missing nor unexplained.
     */
    @Test
    void anAdjustmentsEventWrittenUnderTheFieldsEarlierNameStillCounts() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        Api owner = organization.owner();
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        String participant = participant(organization);
        Scenario.pay(api, key, 54_000);
        TestEvents.publish();
        SettlementDay.of(participant).addPhantom(15_000).publish();
        reconcile(api);
        UUID difference = id(onlyOpen(api));
        UUID proposal = owner.post(adjustments(difference), Map.of("note", "A synthetic note"), Keys.fresh())
                .expect(201)
                .id();
        TestEvents.publish();

        // The proposal's event, published, is written again as an event of before the rename: its envelope as it was,
        // its body with the field's earlier name.
        String type = "reconciliation_adjustment.proposed";
        Map<String, Object> row = TestApplication.jdbc()
                .sql("""
                        SELECT event_id, topic, schema_version, event_key, occurred_at, traceparent, message, published_at
                        FROM common.outbox WHERE organization_id = :org AND event_type = :type""")
                .param("org", organization.id)
                .param("type", type)
                .query()
                .singleRow();
        String renamed = ((String) row.get("message")).replace("\"adjustmentId\":", "\"resolutionId\":");
        assertThat(renamed).contains("\"resolutionId\":\"" + proposal + "\"").doesNotContain("adjustmentId");
        TestApplication.jdbc()
                .sql("DELETE FROM common.outbox WHERE event_id = :id")
                .param("id", row.get("event_id"))
                .update();
        TestApplication.jdbc()
                .sql("""
                        INSERT INTO common.outbox (event_id, topic, event_type, schema_version, organization_id, event_key,
                                                   occurred_at, traceparent, message, published_at)
                        VALUES (:id, :topic, :type, :version, :org, :key, :occurredAt, :traceparent, :message, :publishedAt)""")
                .param("id", row.get("event_id"))
                .param("topic", row.get("topic"))
                .param("type", type)
                .param("version", row.get("schema_version"))
                .param("org", organization.id)
                .param("key", row.get("event_key"))
                .param("occurredAt", row.get("occurred_at"))
                .param("traceparent", row.get("traceparent"))
                .param("message", renamed)
                .param("publishedAt", row.get("published_at"))
                .update();

        assertThat(outboxEvents(organization.id, type))
                .singleElement()
                .satisfies(event -> assertThat(event.at("/data/resolutionId").asString(null))
                        .isEqualTo(proposal.toString()));
        Invariants.hold(organization.id);
    }

    /**
     * A transfer the rail settled without telling the ledger is in the file and missing in the ledger. Once its
     * adjustment is approved and the ledger records the payment after the cut, a late difference caused by the ledger
     * opens, whose entry is the inverse of that adjustment.
     */
    @Test
    void aPaymentTheLedgerRecordsAfterItsAdjustmentOpensALateDifferenceCausedByTheLedger() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        Api owner = organization.owner();
        Api admin = organization.member(Role.ADMIN);
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        String participant = participant(organization);
        TestRailDesk.Transfer transfer = TestRailDesk.order(KeyType.MOBILE, key, 58_000);
        assertThat(TestRailDesk.decision(TestRailDesk.deliver(transfer).expect(200)))
                .isEqualTo("ACCP");
        TestRailDesk.settleSilently(transfer);
        TestEvents.publish();
        SettlementDay.of(participant).publish();
        reconcile(api);
        JsonNode missing = onlyOpen(api);
        assertThat(missing.path("type").asString(null)).isEqualTo("missing_in_ledger");
        assertThat(missing.path("reference").asString(null)).isEqualTo(transfer.transactionId());
        assertThat(missing.path("amount").asLong()).isEqualTo(58_000);
        Api.Reply adjusted = decide(owner, admin, id(missing));

        // The worker asks the rail, which says it settled: the ledger records the payment after the file's cut.
        TestApplication.CLOCK.advance(Duration.ofMinutes(1));
        Jobs.resolveAwaitingPayments();
        UUID payment = Scenario.paymentOf(api, transfer);
        assertThat(api.get("/api/v1/payments/" + payment).expect(200).string("/status"))
                .isEqualTo("completed");
        TestEvents.publish();
        TestApplication.CLOCK.advance(Duration.ofSeconds(6));
        Jobs.reconcile();
        TestEvents.publish();

        JsonNode late = onlyOpen(api);
        assertThat(late.path("type").asString(null)).isEqualTo("late");
        assertThat(late.path("cause").asString(null)).isEqualTo("ledger");
        assertThat(late.path("amount").asLong()).isEqualTo(-58_000);
        assertThat(late.path("reference").asString(null)).isEqualTo(transfer.transactionId());
        assertThat(late.path("undoesDifferenceId").asString(null))
                .isEqualTo(id(missing).toString());
        approveTheUndoing(owner, admin, id(late), adjusted);
        Invariants.hold(organization.id);
    }

    /**
     * A manual line on the rail clearing account, which no file carries, is missing in the rail. Once its adjustment
     * is approved, the line's reversal opens a late difference caused by the reversal, whose entry is the inverse of
     * that adjustment.
     */
    @Test
    void theReversalOfALineAfterItsAdjustmentOpensALateDifferenceCausedByTheReversal() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        Api owner = organization.owner();
        Api admin = organization.member(Role.ADMIN);
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        String participant = participant(organization);
        Scenario.pay(api, key, 44_000);
        UUID manual =
                organization.entry(organization.account("rail_clearing"), organization.account("capital"), 25_000);
        TestEvents.publish();
        SettlementDay.of(participant).publish();
        reconcile(api);
        JsonNode missing = onlyOpen(api);
        assertThat(missing.path("type").asString(null)).isEqualTo("missing_in_rail");
        assertThat(missing.path("amount").asLong()).isEqualTo(-25_000);
        assertThat(missing.path("reference").asString(null))
                .as("a manual line has no rail reference")
                .isNull();
        Api.Reply adjusted = decide(owner, admin, id(missing));

        api.post(
                        "/api/v1/entries/" + manual + "/reverse",
                        Map.of("description", "Reversal of a synthetic entry"),
                        Keys.fresh())
                .expect(201);
        TestEvents.publish();
        TestApplication.CLOCK.advance(Duration.ofSeconds(6));
        Jobs.reconcile();
        TestEvents.publish();

        JsonNode late = onlyOpen(api);
        assertThat(late.path("type").asString(null)).isEqualTo("late");
        assertThat(late.path("cause").asString(null)).isEqualTo("reversal");
        assertThat(late.path("amount").asLong()).isEqualTo(25_000);
        assertThat(late.path("undoesDifferenceId").asString(null))
                .isEqualTo(id(missing).toString());
        approveTheUndoing(owner, admin, id(late), adjusted);
        Invariants.hold(organization.id);
    }

    /**
     * Files the simulated rail never writes: one whose counts, one whose sums and one whose closing balance do not
     * add up, and one with a document type declaration. Each is kept rejected with its reason and never applied, and
     * each rejection leaves as a settlement_file.rejected event. A rejected file holds no number: the right file 1 is
     * taken afterwards and reconciled.
     */
    @Test
    void filesThatDoNotAddUpOrDeclareADocumentTypeAreKeptRejectedAndNeverApplied() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        String participant = participant(organization);
        TestSettlementFiles mailbox = TestApplication.bean(TestSettlementFiles.class);
        Scenario.pay(api, key, 61_000);
        TestEvents.publish();
        Instant cut = cut();
        LocalDate date = LocalDate.ofInstant(cut, COLOMBIA);
        List<StatementMessages.Line> lines = settledLines(participant, null, cut, date);
        StatementMessages.Header right = header(participant, 1, date, startOf(lines, cut), cut, 0, lines);
        StatementMessages.Header counts =
                withTotals(right, right.creditCount() + 1, right.creditSum(), right.closingBalance());
        StatementMessages.Header sums =
                withTotals(right, right.creditCount(), right.creditSum() + 100, right.closingBalance());
        StatementMessages.Header closing =
                withTotals(right, right.creditCount(), right.creditSum(), right.closingBalance() + 100);
        StatementMessages.Header unsafe = renamed(right, messageId());
        mailbox.publish(counts, lines);
        mailbox.publish(sums, lines);
        mailbox.publish(closing, lines);
        mailbox.put(participant, unsafe.messageId(), withDoctype(StatementMessages.statement(unsafe, lines)));

        Footprint before = Footprint.of(organization.id);
        Api.Reply read = api.post(MAILBOX, null).expect(200);
        assertThat(read.number("/entries")).isEqualTo(4);
        assertThat(read.number("/rejected")).isEqualTo(4);
        assertThat(Footprint.of(organization.id))
                .as("four rejections leave four events and nothing else")
                .isEqualTo(new Footprint(
                        before.entries(),
                        before.lines(),
                        before.holds(),
                        before.events() + 4,
                        before.keys(),
                        before.totals(),
                        before.held()));
        Map<String, String> reasons = Map.of(
                counts.messageId(),
                "says it has",
                sums.messageId(),
                "are not those of its lines",
                closing.messageId(),
                "closes at",
                unsafe.messageId(),
                "not a camt.053.001.08");
        List<JsonNode> rejected = new ArrayList<>();
        for (Map.Entry<String, String> reason : reasons.entrySet()) {
            JsonNode file = fileOf(api, reason.getKey());
            assertThat(file.path("status").asString(null)).as(file.toString()).isEqualTo("rejected");
            assertThat(file.path("rejectionReason").asString(null)).contains(reason.getValue());
            JsonNode detail = api.get(FILES + "/" + id(file)).expect(200).json();
            assertThat(detail.at("/file/reconciledAt").asString(null))
                    .as("never applied")
                    .isNull();
            detail.at("/lines")
                    .forEach(line -> assertThat(line.path("role").asString(null))
                            .as("a line of a rejected file belongs to nothing")
                            .isNull());
            assertThat(detail.at("/differences").size()).isZero();
            rejected.add(file);
        }
        assertThat(fileOf(api, unsafe.messageId()).path("sequence").asString(null))
                .as("unread, it has no number")
                .isNull();
        rejectionsLeftTheirEvents(organization.id, rejected);

        mailbox.publish(right, lines);
        reconcile(api);
        assertThat(ids(files(api, "?status=reconciled"))).containsExactly(id(fileOf(api, right.messageId())));
        assertThat(differences(api, "").size()).isZero();
        Invariants.hold(organization.id);
    }

    /**
     * A file that opens at another balance than the file before it closed at is kept rejected, with both figures, and
     * leaves its event; a correction with that number, opening where the file before closed, is taken and reconciled.
     */
    @Test
    void aFileThatOpensAtAnotherBalanceThanTheOneBeforeClosedIsRejectedAndItsCorrectionIsTaken() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        String participant = participant(organization);
        TestSettlementFiles mailbox = TestApplication.bean(TestSettlementFiles.class);
        Scenario.pay(api, key, 62_000);
        Instant firstCut = cut();
        LocalDate firstDate = LocalDate.ofInstant(firstCut, COLOMBIA);
        List<StatementMessages.Line> firstLines = settledLines(participant, null, firstCut, firstDate);
        StatementMessages.Header first =
                header(participant, 1, firstDate, startOf(firstLines, firstCut), firstCut, 0, firstLines);
        TestApplication.CLOCK.advance(Duration.ofMinutes(1));
        Scenario.pay(api, key, 63_000);
        Instant secondCut = cut();
        LocalDate secondDate = firstDate.plusDays(1);
        List<StatementMessages.Line> secondLines = settledLines(participant, firstCut, secondCut, secondDate);
        StatementMessages.Header wrong =
                header(participant, 2, secondDate, firstCut, secondCut, first.closingBalance() + 5_000, secondLines);
        mailbox.publish(first, firstLines);
        mailbox.publish(wrong, secondLines);
        Api.Reply read = api.post(MAILBOX, null).expect(200);
        assertThat(read.number("/stored")).isEqualTo(2);
        assertThat(read.number("/rejected")).isEqualTo(1);
        JsonNode rejected = fileOf(api, wrong.messageId());
        assertThat(rejected.path("status").asString(null)).isEqualTo("rejected");
        assertThat(rejected.path("rejectionReason").asString(null))
                .contains("opens at " + wrong.openingBalance())
                .contains("file 1 closed at " + first.closingBalance());
        rejectionsLeftTheirEvents(organization.id, List.of(rejected));

        StatementMessages.Header corrected =
                header(participant, 2, secondDate, firstCut, secondCut, first.closingBalance(), secondLines);
        mailbox.publish(corrected, secondLines);
        reconcile(api);
        assertThat(fileOf(api, first.messageId()).path("status").asString(null)).isEqualTo("reconciled");
        assertThat(fileOf(api, corrected.messageId()).path("status").asString(null))
                .isEqualTo("reconciled");
        assertThat(fileOf(api, wrong.messageId()).path("status").asString(null)).isEqualTo("rejected");
        assertThat(differences(api, "").size()).isZero();
        Invariants.hold(organization.id);
    }

    /**
     * Files that arrive before the one they follow wait for it, and nothing is reconciled meanwhile. When it arrives
     * they are validated in order, and the one that does not open where the file before it closed is rejected then;
     * the others are reconciled in their order.
     */
    @Test
    void filesThatArriveBeforeTheOneTheyFollowWaitAndAreThenValidatedInOrderOrRejected() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        String participant = participant(organization);
        TestSettlementFiles mailbox = TestApplication.bean(TestSettlementFiles.class);
        Scenario.pay(api, key, 64_001);
        Instant firstCut = cut();
        LocalDate firstDate = LocalDate.ofInstant(firstCut, COLOMBIA);
        List<StatementMessages.Line> firstLines = settledLines(participant, null, firstCut, firstDate);
        StatementMessages.Header first =
                header(participant, 1, firstDate, startOf(firstLines, firstCut), firstCut, 0, firstLines);
        TestApplication.CLOCK.advance(Duration.ofMinutes(1));
        Scenario.pay(api, key, 64_002);
        Instant secondCut = cut();
        List<StatementMessages.Line> secondLines =
                settledLines(participant, firstCut, secondCut, firstDate.plusDays(1));
        StatementMessages.Header second =
                header(participant, 2, firstDate.plusDays(1), firstCut, secondCut, first.closingBalance(), secondLines);
        TestApplication.CLOCK.advance(Duration.ofMinutes(1));
        Instant thirdCut = cut();
        StatementMessages.Header third = header(
                participant, 3, firstDate.plusDays(2), secondCut, thirdCut, second.closingBalance() + 7_000, List.of());

        mailbox.publish(second, secondLines);
        mailbox.publish(third, List.of());
        Api.Reply early = api.post(MAILBOX, null).expect(200);
        assertThat(early.number("/stored")).isEqualTo(2);
        assertThat(early.number("/rejected")).isZero();
        assertThat(sequences(files(api, "?status=waiting_previous"))).containsExactlyInAnyOrder(2, 3);
        TestEvents.publish();
        TestApplication.CLOCK.advance(Duration.ofSeconds(6));
        Jobs.reconcile();
        assertThat(files(api, "?status=reconciled").size())
                .as("nothing is reconciled before file 1")
                .isZero();

        mailbox.publish(first, firstLines);
        api.post(MAILBOX, null).expect(200);
        assertThat(fileOf(api, first.messageId()).path("status").asString(null)).isEqualTo("validated");
        assertThat(fileOf(api, second.messageId()).path("status").asString(null))
                .as("it no longer waits")
                .isEqualTo("validated");
        JsonNode rejected = fileOf(api, third.messageId());
        assertThat(rejected.path("status").asString(null)).isEqualTo("rejected");
        assertThat(rejected.path("rejectionReason").asString(null))
                .contains("opens at " + third.openingBalance())
                .contains("file 2 closed at " + second.closingBalance());
        rejectionsLeftTheirEvents(organization.id, List.of(rejected));

        reconcile(api);
        assertThat(fileOf(api, first.messageId()).path("status").asString(null)).isEqualTo("reconciled");
        assertThat(fileOf(api, second.messageId()).path("status").asString(null))
                .isEqualTo("reconciled");
        assertThat(fileOf(api, third.messageId()).path("status").asString(null)).isEqualTo("rejected");
        assertThat(differences(api, "").size())
                .as("both days say what the ledger says")
                .isZero();
        Invariants.hold(organization.id);
    }

    /**
     * The same message again with the same bytes is a repetition with no effect; the same message, or the same
     * number, with other content is a conflict, refused. Nothing is written, and the file kept stays as it was, byte
     * for byte.
     */
    @Test
    void theSameMessageOrTheSameNumberWithOtherContentIsAConflictThatChangesNothing() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        String participant = participant(organization);
        TestSettlementFiles mailbox = TestApplication.bean(TestSettlementFiles.class);
        Scenario.pay(api, key, 65_000);
        Instant cut = cut();
        LocalDate date = LocalDate.ofInstant(cut, COLOMBIA);
        List<StatementMessages.Line> lines = settledLines(participant, null, cut, date);
        StatementMessages.Header file = header(participant, 1, date, startOf(lines, cut), cut, 0, lines);
        mailbox.publish(file, lines);
        assertThat(api.post(MAILBOX, null).expect(200).number("/stored")).isEqualTo(1);
        UUID kept = id(fileOf(api, file.messageId()));
        byte[] original = StatementMessages.statement(file, lines);
        assertThat(api.get(FILES + "/" + kept + "/content").expect(200).bytes()).isEqualTo(original);

        mailbox.publish(file, lines);
        mailbox.publish(endingAt(file, file.periodTo().plusMillis(1)), lines);
        mailbox.publish(renamed(file, messageId()), lines);
        Footprint before = Footprint.of(organization.id);
        Api.Reply again = api.post(MAILBOX, null).expect(200);
        assertThat(Footprint.of(organization.id))
                .as("a repetition and two conflicts")
                .isEqualTo(before);
        assertThat(again.number("/entries")).isEqualTo(3);
        assertThat(again.number("/stored")).isZero();
        assertThat(again.number("/repeated")).isEqualTo(1);
        assertThat(again.number("/conflicts")).isEqualTo(2);
        assertThat(again.number("/rejected")).isZero();
        assertThat(ids(files(api, ""))).containsExactly(kept);
        assertThat(api.get(FILES + "/" + kept + "/content").expect(200).bytes())
                .as("the file kept, byte for byte")
                .isEqualTo(original);
        assertThat(field(api.get(FILES + "/" + kept).expect(200).at("/receipts"), "outcome"))
                .containsExactlyInAnyOrder("stored", "repeated");

        reconcile(api);
        assertThat(ids(files(api, "?status=reconciled"))).containsExactly(kept);
        assertThat(differences(api, "").size()).isZero();
        Invariants.hold(organization.id);
    }

    // What every test checks of a refusal.

    /** The answer, after checking that it refused the request with that status and problem. */
    private static Api.Reply refused(Api.Reply reply, int status, String problem) {
        assertThat(reply.status()).as(reply.text()).isEqualTo(status);
        assertThat(reply.problem()).as(reply.text()).isEqualTo(problem);
        return reply;
    }

    private static void invalidParameter(Api.Reply reply, String parameter) {
        refused(reply, 400, "invalid-parameter");
        assertThat(reply.string("/parameter")).as(reply.text()).isEqualTo(parameter);
    }

    /** Sends a write that is refused, and checks that it left nothing of the organization written. */
    private static Api.Reply leavesNothing(UUID organizationId, Supplier<Api.Reply> write) {
        Footprint before = Footprint.of(organizationId);
        Api.Reply reply = write.get();
        assertThat(Footprint.of(organizationId))
                .as("a refused write leaves nothing written: " + reply.text())
                .isEqualTo(before);
        return reply;
    }

    // Webhooks.

    private static Map<String, Object> destination(String url) {
        return destination(url, List.of("payment.completed"));
    }

    private static Map<String, Object> destination(String url, List<String> eventTypes) {
        return Map.of("url", url, "description", "Synthetic destination of the tests", "eventTypes", eventTypes);
    }

    private static UUID onlyDelivery(Api api, UUID webhook) {
        JsonNode items = api.get("/api/v1/webhooks/" + webhook + "/deliveries")
                .expect(200)
                .at("/items");
        assertThat(items.size()).as(items.toString()).isEqualTo(1);
        return id(items.get(0));
    }

    private static void notActive(Api.Reply reply, UUID webhook, String status) {
        refused(reply, 409, "webhook-not-active");
        assertThat(reply.string("/webhookId")).isEqualTo(webhook.toString());
        assertThat(reply.string("/webhookStatus")).isEqualTo(status);
    }

    // Movements.

    /** A cursor of 16 bytes: the cursors of a page of movements have 18, so no page of movements gave this one. */
    private static String sixteenByteCursor() {
        UUID any = UUID.randomUUID();
        ByteBuffer bytes = ByteBuffer.allocate(16);
        bytes.putLong(any.getMostSignificantBits()).putLong(any.getLeastSignificantBits());
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.array());
    }

    private static UUID firstGroup(Api api) {
        for (JsonNode account : api.get("/api/v1/accounts").expect(200).at("/items")) {
            if ("group".equals(account.path("kind").asString(null))) {
                return id(account);
            }
        }
        throw new AssertionError("The chart has no group");
    }

    // Reconciliation.

    private static String participant(TestOrg organization) {
        return TestApplication.bean(TestRail.class).participantOf(organization.id);
    }

    /** Reads the mailbox now, hands the events to the consumers, and reconciles once the copy is complete. */
    private static void reconcile(Api api) {
        api.post(MAILBOX, null).expect(200);
        TestEvents.publish();
        TestApplication.CLOCK.advance(Duration.ofSeconds(6));
        Jobs.reconcile();
        TestEvents.publish();
    }

    private static JsonNode files(Api api, String query) {
        return api.get(FILES + query).expect(200).at("/items");
    }

    private static JsonNode fileOf(Api api, String messageId) {
        for (JsonNode file : files(api, "?limit=200")) {
            if (messageId.equals(file.path("messageId").asString(null))) {
                return file;
            }
        }
        throw new AssertionError("No settlement file of message " + messageId);
    }

    private static JsonNode differences(Api api, String query) {
        return api.get(DIFFERENCES + query).expect(200).at("/items");
    }

    private static JsonNode onlyOpen(Api api) {
        JsonNode open = differences(api, "?status=open");
        assertThat(open.size()).as(open.toString()).isEqualTo(1);
        return open.get(0);
    }

    private static String adjustments(UUID difference) {
        return DIFFERENCES + "/" + difference + "/adjustments";
    }

    private static String adjustment(UUID adjustment, String action) {
        return "/api/v1/reconciliation/adjustments/" + adjustment + "/" + action;
    }

    /** One member proposes the difference's adjusting entry and another approves it; answers the approval. */
    private static Api.Reply decide(Api proposer, Api approver, UUID difference) {
        UUID proposal = proposer.post(
                        adjustments(difference), Map.of("note", "Adjust the synthetic difference"), Keys.fresh())
                .expect(201)
                .id();
        Api.Reply approved = approver.post(adjustment(proposal, "approve"), Map.of("note", "Approved"), Keys.fresh())
                .expect(200);
        assertThat(approved.string("/status")).isEqualTo("approved");
        assertThat(approved.string("/entryId"))
                .as("its entry is recorded at once")
                .isNotNull();
        TestEvents.publish();
        return approved;
    }

    /** Approves the late difference's entry, and checks that it is the inverse of the adjustment it undoes. */
    private static void approveTheUndoing(Api proposer, Api approver, UUID late, Api.Reply undone) {
        Api.Reply undoing = decide(proposer, approver, late);
        assertThat(undoing.string("/debitAccountId")).isEqualTo(undone.string("/creditAccountId"));
        assertThat(undoing.string("/creditAccountId")).isEqualTo(undone.string("/debitAccountId"));
        assertThat(undoing.number("/amount")).isEqualTo(undone.number("/amount"));
    }

    private static JsonNode historyStep(Api.Reply difference, String what) {
        for (JsonNode step : difference.at("/history")) {
            if (what.equals(step.path("what").asString(null))) {
                return step;
            }
        }
        throw new AssertionError("The difference's history has no " + what + ": " + difference.text());
    }

    private static long adjustingEntries(UUID organizationId) {
        return TestApplication.jdbc()
                .sql("""
                        SELECT count(*) FROM ledger.entries
                        WHERE organization_id = :org AND kind = 'reconciliation_adjustment'""")
                .param("org", organizationId)
                .query(Long.class)
                .single();
    }

    /** The events of that type that the organization's facts wrote into the outbox, oldest first, as published. */
    private static List<JsonNode> outboxEvents(UUID organizationId, String type) {
        List<String> messages = TestApplication.jdbc()
                .sql("""
                        SELECT message::text FROM common.outbox WHERE organization_id = :org AND event_type = :type
                        ORDER BY position""")
                .param("org", organizationId)
                .param("type", type)
                .query(String.class)
                .list();
        List<JsonNode> events = new ArrayList<>();
        messages.forEach(message -> events.add(Api.JSON.readTree(message)));
        return events;
    }

    /** Each rejected file left one settlement_file.rejected event in the outbox, naming it and giving its reason. */
    private static void rejectionsLeftTheirEvents(UUID organizationId, List<JsonNode> rejected) {
        Map<String, String> told = new HashMap<>();
        for (JsonNode event : outboxEvents(organizationId, "settlement_file.rejected")) {
            assertThat(told.put(
                            event.at("/data/fileId").asString(null),
                            event.at("/data/reason").asString(null)))
                    .as("one event per rejected file")
                    .isNull();
        }
        Map<String, String> expected = new HashMap<>();
        rejected.forEach(file -> expected.put(
                file.path("id").asString(null), file.path("rejectionReason").asString(null)));
        assertThat(told).isEqualTo(expected);
    }

    // Settlement files written by the test, with the simulator's own writer.

    /** The instant a file is cut at: a moment after everything it carries was recorded. */
    private static Instant cut() {
        TestApplication.CLOCK.advance(Duration.ofSeconds(1));
        return TestApplication.CLOCK.instant();
    }

    /** What the rail settled for the participant after {@code after} (from the start when null) and up to the cut. */
    private static List<StatementMessages.Line> settledLines(
            String participant, Instant after, Instant cut, LocalDate date) {
        List<StatementMessages.Line> lines = new ArrayList<>();
        for (SettlementDay.Line line : SettlementDay.of(participant).settled()) {
            if ((after == null || line.settledAt().isAfter(after))
                    && !line.settledAt().isAfter(cut)) {
                lines.add(new StatementMessages.Line(
                        lines.size() + 1,
                        line.kind(),
                        line.direction(),
                        line.amount(),
                        date,
                        line.settledAt(),
                        line.reference(),
                        line.endToEndId(),
                        line.originalTransactionId()));
            }
        }
        return lines;
    }

    /** Where a participant's first file starts: a second before the first line it carries. */
    private static Instant startOf(List<StatementMessages.Line> lines, Instant cut) {
        return (lines.isEmpty() ? cut : lines.getFirst().settledAt()).minusSeconds(1);
    }

    /** The header of a new file that says exactly what its lines add up to, opening at {@code opening}. */
    private static StatementMessages.Header header(
            String participant,
            int sequence,
            LocalDate date,
            Instant from,
            Instant to,
            long opening,
            List<StatementMessages.Line> lines) {
        int credits = 0;
        long creditSum = 0;
        int debits = 0;
        long debitSum = 0;
        for (StatementMessages.Line line : lines) {
            if ("credit".equals(line.direction())) {
                credits++;
                creditSum += line.amount();
            } else {
                debits++;
                debitSum += line.amount();
            }
        }
        return new StatementMessages.Header(
                messageId(),
                participant,
                sequence,
                date,
                from,
                to,
                opening,
                opening + creditSum - debitSum,
                credits,
                creditSum,
                debits,
                debitSum);
    }

    /** The same file under a new message, stating other totals. */
    private static StatementMessages.Header withTotals(
            StatementMessages.Header file, int creditCount, long creditSum, long closingBalance) {
        return new StatementMessages.Header(
                messageId(),
                file.participantId(),
                file.sequence(),
                file.settlementDate(),
                file.periodFrom(),
                file.periodTo(),
                file.openingBalance(),
                closingBalance,
                creditCount,
                creditSum,
                file.debitCount(),
                file.debitSum());
    }

    /** The same file under another message. */
    private static StatementMessages.Header renamed(StatementMessages.Header file, String messageId) {
        return new StatementMessages.Header(
                messageId,
                file.participantId(),
                file.sequence(),
                file.settlementDate(),
                file.periodFrom(),
                file.periodTo(),
                file.openingBalance(),
                file.closingBalance(),
                file.creditCount(),
                file.creditSum(),
                file.debitCount(),
                file.debitSum());
    }

    /** The same message cut at another instant: other content under the same identifier. */
    private static StatementMessages.Header endingAt(StatementMessages.Header file, Instant periodTo) {
        return new StatementMessages.Header(
                file.messageId(),
                file.participantId(),
                file.sequence(),
                file.settlementDate(),
                file.periodFrom(),
                periodTo,
                file.openingBalance(),
                file.closingBalance(),
                file.creditCount(),
                file.creditSum(),
                file.debitCount(),
                file.debitSum());
    }

    private static String messageId() {
        return "STMT" + UUID.randomUUID().toString().replace("-", "").substring(0, 28);
    }

    /** The statement with a document type declaration that names an external entity: XML a reader must refuse. */
    private static byte[] withDoctype(byte[] statement) {
        String text = new String(statement, StandardCharsets.UTF_8);
        String doctype = "<!DOCTYPE Document [<!ENTITY outside SYSTEM \"file:///nonexistent/synthetic-entity\">]>";
        int declaration = text.indexOf("?>");
        String unsafe = declaration < 0
                ? doctype + text
                : text.substring(0, declaration + 2) + doctype + text.substring(declaration + 2);
        return unsafe.getBytes(StandardCharsets.UTF_8);
    }

    // Reading lists.

    private static UUID id(JsonNode item) {
        return UUID.fromString(item.path("id").asString(null));
    }

    private static List<UUID> ids(JsonNode items) {
        List<UUID> ids = new ArrayList<>();
        items.forEach(item -> ids.add(id(item)));
        return ids;
    }

    private static List<Integer> sequences(JsonNode files) {
        List<Integer> sequences = new ArrayList<>();
        files.forEach(file -> sequences.add(file.path("sequence").asInt()));
        return sequences;
    }

    private static List<String> strings(JsonNode values) {
        List<String> strings = new ArrayList<>();
        values.forEach(value -> strings.add(value.asString()));
        return strings;
    }

    private static List<String> field(JsonNode items, String name) {
        List<String> values = new ArrayList<>();
        items.forEach(item -> values.add(item.path(name).asString(null)));
        return values;
    }

    /** Every identifier of a list, read page by page of {@code limit}, following each page's cursor to the end. */
    private static List<UUID> pagedIds(Api api, String path, int limit) {
        List<UUID> all = new ArrayList<>();
        String cursor = null;
        for (int page = 0; page < 50; page++) {
            String query = "?limit=" + limit + (cursor == null ? "" : "&cursor=" + cursor);
            Api.Reply reply = api.get(path + query).expect(200);
            assertThat(reply.at("/items").size()).isBetween(1, limit);
            all.addAll(ids(reply.at("/items")));
            cursor = reply.string("/nextCursor");
            if (cursor == null) {
                return all;
            }
        }
        throw new AssertionError("The pages of " + path + " did not end");
    }
}
