package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.identity.Role;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Footprint;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Answers of the API in cases whose behaviour is settled here, one test each: a new wallet for a holder who already
 * has one, identifiers in the paths of the identity endpoints that are not identifiers, and idempotency keys used by
 * another member, replayed by a member who lost the permission, or replayed with the first answer's address.
 */
@Tag("edge-cases")
class ConfirmedAnswersTest {

    /** A new wallet for a holder the organization already has keeps the holder's name: the name asked for is ignored. */
    @Test
    void aNewWalletForAnExistingHolderKeepsTheHoldersName() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String reference = "CUS-" + UUID.randomUUID().toString().substring(0, 12);
        Api.Reply first = api.post(
                        "/api/v1/wallets",
                        Map.of(
                                "holder",
                                Map.of(
                                        "kind",
                                        "customer",
                                        "externalReference",
                                        reference,
                                        "name",
                                        "Synthetic first name"),
                                "currency",
                                "COP"))
                .expect(201);
        Api.Reply second = api.post(
                        "/api/v1/wallets",
                        Map.of(
                                "holder",
                                Map.of(
                                        "kind",
                                        "customer",
                                        "externalReference",
                                        reference,
                                        "name",
                                        "Synthetic other name"),
                                "currency",
                                "USD"))
                .expect(201);
        assertThat(second.string("/holder/id")).isEqualTo(first.string("/holder/id"));
        assertThat(second.string("/holder/name")).isEqualTo("Synthetic first name");
        Api.Reply read = api.get("/api/v1/wallets/" + second.id()).expect(200);
        assertThat(read.string("/holder/name")).isEqualTo("Synthetic first name");
    }

    /** An identifier in the path of a member or a token that is not a UUID is an invalid parameter, named. */
    @Test
    void aMalformedIdentifierInTheIdentityEndpointsIsAnInvalidParameter() {
        TestOrg organization = TestOrg.create();
        Api owner = organization.owner();
        List<Api.Reply> replies = List.of(
                owner.patch("/api/v1/organization/members/not-a-uuid", Map.of("role", "viewer")),
                owner.delete("/api/v1/organization/members/not-a-uuid"),
                owner.get("/api/v1/organization/tokens/not-a-uuid"),
                owner.post("/api/v1/organization/tokens/not-a-uuid/revoke", null));
        for (Api.Reply reply : replies) {
            assertThat(reply.status()).as(reply.text()).isEqualTo(400);
            assertThat(reply.problem()).isEqualTo("invalid-parameter");
        }
        assertThat(replies)
                .extracting(reply -> reply.string("/parameter"))
                .containsExactly("userId", "userId", "tokenId", "tokenId");
    }

    /**
     * A key is kept for the caller who used it: another member who sends the same request with the same key is answered
     * a conflict and changes nothing, because the request's fingerprint includes who sent it.
     */
    @Test
    void theSameKeyAndBodyFromAnotherMemberIsAConflictThatChangesNothing() {
        TestOrg organization = TestOrg.create();
        Api first = organization.member(Role.ADMIN);
        Api second = organization.member(Role.ADMIN);
        TestOrg.Wallet wallet = organization.wallet("customer");
        organization.fund(wallet, 50_000);
        Map<String, Object> hold = Map.of(
                "accountId",
                wallet.accountId(),
                "amount",
                1_000,
                "currency",
                "COP",
                "description",
                "A synthetic hold",
                "expiresIn",
                3600);
        String key = Keys.fresh();
        first.post("/api/v1/holds", hold, key).expect(201);
        Footprint before = Footprint.of(organization.id);
        Api.Reply other = second.post("/api/v1/holds", hold, key);
        assertThat(other.status()).as(other.text()).isEqualTo(422);
        assertThat(other.problem()).isEqualTo("idempotency-key-reused");
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
    }

    /**
     * The permission comes before the key (ADR 113): a member who lost the operation's permission is refused when they
     * send again a request they made with it, and is not answered the stored response.
     */
    @Test
    void aReplayByAMemberWhoLostThePermissionIsRefused() {
        TestOrg organization = TestOrg.create();
        TestOrg.Person person = organization.memberPerson(Role.ADMIN);
        Api operator = person.session().in(organization.id);
        TestOrg.Wallet wallet = organization.wallet("customer");
        organization.fund(wallet, 50_000);
        Map<String, Object> hold = Map.of(
                "accountId",
                wallet.accountId(),
                "amount",
                1_000,
                "currency",
                "COP",
                "description",
                "A synthetic hold",
                "expiresIn",
                3600);
        String key = Keys.fresh();
        operator.post("/api/v1/holds", hold, key).expect(201);
        organization
                .owner()
                .patch("/api/v1/organization/members/" + person.userId(), Map.of("role", "viewer"))
                .expect(200);
        Api.Reply replay = operator.post("/api/v1/holds", hold, key);
        assertThat(replay.status()).as(replay.text()).isEqualTo(403);
        assertThat(replay.problem()).isEqualTo("permission-denied");
        assertThat(replay.replayed()).isFalse();
    }

    /** A replay answers the first answer's status, address and body, and says it is a replay. */
    @Test
    void aReplayAnswersTheFirstAnswersAddress() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        organization.fund(wallet, 50_000);
        Map<String, Object> hold = Map.of(
                "accountId",
                wallet.accountId(),
                "amount",
                1_000,
                "currency",
                "COP",
                "description",
                "A synthetic hold",
                "expiresIn",
                3600);
        String key = Keys.fresh();
        Api.Reply created = api.post("/api/v1/holds", hold, key).expect(201);
        Api.Reply replay = api.post("/api/v1/holds", hold, key).expect(201);
        String location = created.headers().firstValue("Location").orElse(null);
        assertThat(location).isNotBlank();
        assertThat(replay.headers().firstValue("Location")).contains(location);
        assertThat(replay.bytes()).isEqualTo(created.bytes());
        assertThat(replay.replayed()).isTrue();
    }
}
