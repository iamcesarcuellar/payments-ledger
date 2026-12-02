package com.iamcesarcuellar.ledger.tests.concurrency;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.identity.Role;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Concurrency;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Identity at once: the same address invited several times at once is one invitation and conflicts, never a server
 * error, and an invitation accepted by several requests at once is one membership; two owners who each demote or remove
 * the other at the same moment leave the organization with an owner; and a token revoked while it is being used stops
 * working: no request that starts after the revocation was answered gets through.
 */
@Tag("concurrency")
class IdentityConcurrencyTest {

    @Test
    void theSameAddressInvitedSeveralTimesAtOnceIsOneInvitationAndConflicts() {
        TestOrg organization = TestOrg.create();
        for (int round = 1; round <= Concurrency.rounds(); round++) {
            String email = TestOrg.Person.newEmail();
            int tries = Concurrency.threads(8, 16);
            List<Api.Reply> invited = Concurrency.round(
                    "one address invited several times at once",
                    tries,
                    tries,
                    number -> Concurrency.noServerError(
                            organization
                                    .owner()
                                    .post(
                                            "/api/v1/organization/invitations",
                                            Map.of("email", email, "role", "operator")),
                            "an invitation"));
            assertThat(invited.stream().filter(reply -> reply.status() == 201).count())
                    .as("created once")
                    .isEqualTo(1);
            assertThat(invited.stream()
                            .filter(reply -> reply.status() != 201)
                            .map(Api.Reply::problem)
                            .distinct()
                            .toList())
                    .as("the others are conflicts")
                    .containsOnly("already-invited");
        }
    }

    /** The person's first requests at once, each of which accepts the open invitation, make one membership. */
    @Test
    void anInvitationAcceptedBySeveralRequestsAtOnceIsOneMembership() {
        TestOrg organization = TestOrg.create();
        for (int round = 1; round <= Concurrency.rounds(); round++) {
            TestOrg.Person person = TestOrg.Person.register(
                    TestOrg.Person.newEmail(), "Synthetic own organization " + round + " " + organization.id);
            organization
                    .owner()
                    .post("/api/v1/organization/invitations", Map.of("email", person.email(), "role", "viewer"))
                    .expect(201);
            int tries = Concurrency.threads(8, 16);
            List<Api.Reply> answers = Concurrency.round(
                    "one invitation accepted by several requests at once",
                    tries,
                    tries,
                    number -> Concurrency.noServerError(person.session().get("/api/v1/me"), "who am I"));
            assertThat(answers).allSatisfy(answer -> assertThat(answer.status()).isEqualTo(200));
            long memberships = 0;
            for (var member : organization
                    .owner()
                    .get("/api/v1/organization/members")
                    .expect(200)
                    .at("/items")) {
                if (person.email().equals(member.path("email").asString(null))) {
                    memberships++;
                }
            }
            assertThat(memberships).as("one membership").isEqualTo(1);
            assertThat(organization
                            .owner()
                            .get("/api/v1/organization/invitations")
                            .expect(200)
                            .at("/items")
                            .size())
                    .as("no invitation left open")
                    .isZero();
        }
    }

    @Test
    void twoOwnersDemotingEachOtherAtOnceLeaveAnOwner() {
        for (int round = 1; round <= Concurrency.rounds(); round++) {
            TestOrg organization = TestOrg.create();
            TestOrg.Person second = organization.memberPerson(Role.OWNER);
            Api secondOwner = second.session().in(organization.id);
            boolean removes = round % 2 == 0;
            List<Api.Reply> changes = Concurrency.round(
                    "two owners demoting each other at once",
                    2,
                    2,
                    number -> number == 0
                            ? Concurrency.noServerError(
                                    organization
                                            .owner()
                                            .patch(
                                                    "/api/v1/organization/members/" + second.userId(),
                                                    Map.of("role", "admin")),
                                    "the first owner's change")
                            : Concurrency.noServerError(
                                    removes
                                            ? secondOwner.delete("/api/v1/organization/members/" + organization.ownerId)
                                            : secondOwner.patch(
                                                    "/api/v1/organization/members/" + organization.ownerId,
                                                    Map.of("role", "viewer")),
                                    "the second owner's change"));
            long owners = TestApplication.jdbc()
                    .sql("""
                            SELECT count(*) FROM identity.memberships WHERE organization_id = :org AND role = 'owner'""")
                    .param("org", organization.id)
                    .query(Long.class)
                    .single();
            assertThat(owners)
                    .as("owners left after "
                            + changes.stream().map(Api.Reply::status).toList())
                    .isPositive();
        }
    }

    @Test
    void aTokenRevokedWhileItIsUsedStopsWorking() {
        TestOrg organization = TestOrg.create();
        for (int round = 1; round <= Concurrency.rounds(); round++) {
            Api.Reply created = organization
                    .owner()
                    .post(
                            "/api/v1/organization/tokens",
                            Map.of("name", "revoked in use " + round, "scopes", List.of("entries.view")))
                    .expect(201);
            Api token = Api.token(created.string("/secret"), organization.id);
            AtomicBoolean revoked = new AtomicBoolean();
            List<String> passedAfter = java.util.Collections.synchronizedList(new ArrayList<>());
            Concurrency.round("a token revoked while it is used", 16, 400, number -> {
                if (number == 200) {
                    organization
                            .owner()
                            .post("/api/v1/organization/tokens/" + created.id() + "/revoke", null)
                            .expect(200);
                    revoked.set(true);
                    return null;
                }
                boolean afterRevocation = revoked.get();
                // Each use from an address of its own: a token that no longer works spends its address's count of
                // requests (ADR 161), which its own test tries; here every refusal must be the token's.
                Api.Reply reply = Concurrency.noServerError(
                        token.from(Api.nextOrigin()).get("/api/v1/entries?limit=1"), "a use of the token");
                if (afterRevocation && reply.status() != 401) {
                    passedAfter.add(number + " → " + reply.status());
                }
                return null;
            });
            assertThat(passedAfter)
                    .as("requests that started after the revocation was answered and got through")
                    .isEmpty();
            assertThat(token.get("/api/v1/entries?limit=1").status()).isEqualTo(401);
            Invariants.hold(organization.id);
        }
    }
}
