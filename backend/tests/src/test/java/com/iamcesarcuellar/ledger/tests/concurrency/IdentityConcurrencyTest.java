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
 * Identity at once: the same person added twice at once is one member and one conflict, never a server error; two
 * owners who each demote or remove the other at the same moment leave the organization with an owner; and a token
 * revoked while it is being used stops working: no request that starts after the revocation was answered gets through.
 */
@Tag("concurrency")
class IdentityConcurrencyTest {

    @Test
    void theSamePersonAddedTwiceAtOnceIsOneMemberAndOneConflict() {
        TestOrg organization = TestOrg.create();
        for (int round = 1; round <= Concurrency.rounds(); round++) {
            TestOrg.Person person = organization.memberPerson(Role.VIEWER);
            organization
                    .owner()
                    .delete("/api/v1/organization/members/" + person.userId())
                    .expect(204);
            int tries = Concurrency.threads(8, 16);
            List<Api.Reply> added = Concurrency.round(
                    "one person added several times at once",
                    tries,
                    tries,
                    number -> Concurrency.noServerError(
                            organization
                                    .owner()
                                    .post(
                                            "/api/v1/organization/members",
                                            Map.of("email", person.email(), "role", "operator")),
                            "an addition"));
            assertThat(added.stream().filter(reply -> reply.status() == 201).count())
                    .as("created once")
                    .isEqualTo(1);
            assertThat(added.stream()
                            .filter(reply -> reply.status() != 201)
                            .map(Api.Reply::problem)
                            .distinct()
                            .toList())
                    .as("the others are conflicts")
                    .containsOnly("already-a-member");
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
                Api.Reply reply = Concurrency.noServerError(token.get("/api/v1/entries?limit=1"), "a use of the token");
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
