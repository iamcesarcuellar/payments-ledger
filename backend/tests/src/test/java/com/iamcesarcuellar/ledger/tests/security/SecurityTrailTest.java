package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.identity.Role;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * The security trail (ADR 181): sign-ins and their failures, the waits they impose, sign-outs, tokens created and
 * revoked, invitations, roles changed, members removed and decisions on adjustments, each written in the transaction of
 * what it records, with who did it, when and from which address. Owners and admins read their organization's, in
 * person; a replayed write leaves nothing new; and no row ever changes (its guarantees, with the database's).
 */
@Tag("security")
class SecurityTrailTest {

    private static final String TRAIL = "/api/v1/organization/security-events";

    @Test
    void aPersonsSignInsFailuresWaitsAndSignOutsAreKeptForEachOfTheirOrganizations() {
        TestOrg organization = TestOrg.create();
        TestOrg.Person member = organization.memberPerson(Role.VIEWER);
        Api browser = Api.anonymous();
        browser.get("/api/v1/auth/csrf").expect(204);
        for (int failure = 1; failure <= 6; failure++) {
            assertThat(signIn(browser, member.email(), "not-the-password").status())
                    .as("failure " + failure)
                    .isEqualTo(401);
        }
        assertThat(signIn(browser, member.email(), TestOrg.PASSWORD).status())
                .as("refused while the wait lasts, and not kept")
                .isEqualTo(429);
        TestApplication.CLOCK.advance(Duration.ofSeconds(31));
        signIn(browser, member.email(), TestOrg.PASSWORD).expect(200);
        browser.post("/api/v1/auth/logout", null).expect(204);

        for (Api reader : List.of(organization.owner(), member.session().in(member.organizationId()))) {
            List<JsonNode> theirs = trail(reader).stream()
                    .filter(event -> member.userId()
                            .toString()
                            .equals(event.path("userId").asString(null)))
                    .toList();
            assertThat(count(theirs, "signed_in"))
                    .as("the registration and the sign-in")
                    .isEqualTo(2);
            assertThat(count(theirs, "sign_in_failed")).isEqualTo(6);
            assertThat(count(theirs, "sign_in_wait_imposed")).isEqualTo(1);
            assertThat(count(theirs, "signed_out")).isEqualTo(1);
            for (JsonNode event : theirs) {
                String kind = event.get("kind").asString();
                assertThat(Instant.parse(event.get("occurredAt").asString()))
                        .as("when")
                        .isBefore(Instant.now().plusSeconds(1));
                if (kind.startsWith("sign_in_")) {
                    assertThat(event.get("actorId").isNull())
                            .as("nobody is known to act in " + kind)
                            .isTrue();
                    assertThat(event.get("address").asString()).as("from where").isEqualTo(browser.origin());
                } else if (!kind.equals("invitation_accepted")) {
                    assertThat(event.get("actorId").asString())
                            .isEqualTo(member.userId().toString());
                    assertThat(event.get("actorKind").asString()).isEqualTo("person");
                }
                if (kind.equals("sign_in_wait_imposed")) {
                    assertThat(event.get("waitSeconds").asInt()).isBetween(1, 30);
                } else {
                    assertThat(event.get("waitSeconds").isNull())
                            .as("no wait on " + kind)
                            .isTrue();
                }
            }
            assertThat(theirs)
                    .filteredOn(kind("signed_out"))
                    .allMatch(event ->
                            browser.origin().equals(event.get("address").asString()));
            assertThat(theirs)
                    .filteredOn(kind("signed_in"))
                    .extracting(event -> event.get("address").asString())
                    .containsExactlyInAnyOrder(member.session().origin(), browser.origin());
        }
        assertThat(TestApplication.jdbc()
                        .sql("SELECT count(*) FROM identity.security_events WHERE user_id = :user")
                        .param("user", member.userId())
                        .query(Long.class)
                        .single())
                .as("each of the person's rows, once for each of their two organizations, and the invitation's")
                .isEqualTo(2 * (2 + 6 + 1 + 1) + 1);
    }

    @Test
    void aFailedSignInForAnAddressNobodyRegisteredBelongsToNoOrganization() {
        Api browser = Api.anonymous();
        browser.get("/api/v1/auth/csrf").expect(204);
        long before = nobodys();
        signIn(browser, TestOrg.Person.newEmail(), "not-the-password").expect(401);
        assertThat(nobodys()).as("one row more, which no organization reads").isEqualTo(before + 1);
        assertThat(TestApplication.jdbc()
                        .sql("""
                                SELECT count(*) FROM identity.security_events
                                WHERE address = CAST(:address AS inet) AND kind = 'sign_in_failed'
                                  AND organization_id IS NULL AND user_id IS NULL""")
                        .param("address", browser.origin())
                        .query(Long.class)
                        .single())
                .isEqualTo(1);
    }

    @Test
    void changesToTokensInvitationsRolesAndMembersAreKeptWithWhoMadeThem() {
        TestOrg organization = TestOrg.create();
        Api owner = organization.owner();
        String ownerId = organization.ownerId.toString();
        UUID token = owner.post(
                        "/api/v1/organization/tokens",
                        Map.of("name", "trail token " + UUID.randomUUID(), "scopes", List.of("entries.view")))
                .expect(201)
                .id();
        owner.post("/api/v1/organization/tokens/" + token + "/revoke", null).expect(200);
        owner.post("/api/v1/organization/tokens/" + token + "/revoke", null).expect(200);
        UUID cancelled = owner.post(
                        "/api/v1/organization/invitations",
                        Map.of("email", TestOrg.Person.newEmail(), "role", "viewer"))
                .expect(201)
                .id();
        owner.delete("/api/v1/organization/invitations/" + cancelled).expect(204);
        TestOrg.Person admin = organization.memberPerson(Role.ADMIN);
        Api asAdmin = admin.session().in(organization.id);
        UUID adminsToken = asAdmin.post(
                        "/api/v1/organization/tokens",
                        Map.of("name", "admin's token " + UUID.randomUUID(), "scopes", List.of("entries.view")))
                .expect(201)
                .id();
        owner.patch("/api/v1/organization/members/" + admin.userId(), Map.of("role", "operator"))
                .expect(200);
        owner.delete("/api/v1/organization/members/" + admin.userId()).expect(204);

        List<JsonNode> trail = trail(owner);
        JsonNode created = only(trail, "token_created", token);
        assertThat(created.get("actorId").asString()).isEqualTo(ownerId);
        assertThat(created.get("address").asString()).isEqualTo(owner.origin());
        assertThat(only(trail, "token_revoked", token).get("actorId").asString())
                .as("revoked once, though asked twice")
                .isEqualTo(ownerId);
        JsonNode invited = only(trail, "member_invited", cancelled);
        assertThat(invited.get("role").asString()).isEqualTo("viewer");
        assertThat(only(trail, "invitation_cancelled", cancelled).get("actorId").asString())
                .isEqualTo(ownerId);
        JsonNode accepted = trail.stream()
                .filter(kind("invitation_accepted"))
                .filter(event ->
                        admin.userId().toString().equals(event.path("userId").asString(null)))
                .findFirst()
                .orElseThrow();
        assertThat(accepted.get("role").asString()).isEqualTo("admin");
        assertThat(accepted.get("actorId").asString()).isEqualTo(admin.userId().toString());
        assertThat(only(trail, "token_created", adminsToken).get("actorId").asString())
                .isEqualTo(admin.userId().toString());
        JsonNode changed =
                trail.stream().filter(kind("role_changed")).findFirst().orElseThrow();
        assertThat(changed.get("userId").asString()).isEqualTo(admin.userId().toString());
        assertThat(changed.get("previousRole").asString()).isEqualTo("admin");
        assertThat(changed.get("role").asString()).isEqualTo("operator");
        assertThat(changed.get("actorId").asString()).isEqualTo(ownerId);
        JsonNode removed =
                trail.stream().filter(kind("member_removed")).findFirst().orElseThrow();
        assertThat(removed.get("userId").asString()).isEqualTo(admin.userId().toString());
        assertThat(removed.get("previousRole").asString()).isEqualTo("operator");
        assertThat(removed.get("actorId").asString()).isEqualTo(ownerId);
        assertThat(only(trail, "token_revoked", adminsToken).get("actorId").asString())
                .as("the token goes with its creator, revoked by whoever removed them")
                .isEqualTo(ownerId);
    }

    @Test
    void theDecisionsOnAdjustmentsAreKept() {
        Scenario scenario = Scenario.full();
        // A session of now: the sessions of the scenario's people, its owner's too, may have ended while other tests
        // moved the clock, so its owner, who reads the trail, signs in again.
        List<JsonNode> trail = trail(scenario.org.ownerSignedInAgain());
        JsonNode approved = only(trail, "adjustment_approved", scenario.id("approvedResolution"));
        JsonNode rejected = only(trail, "adjustment_rejected", scenario.id("rejectedResolution"));
        for (JsonNode decision : List.of(approved, rejected)) {
            assertThat(decision.get("actorKind").asString()).isEqualTo("person");
            assertThat(decision.get("address").asString()).isEqualTo(scenario.admin.origin());
        }
        assertThat(trail)
                .filteredOn(event -> scenario.id("pendingResolution")
                        .toString()
                        .equals(event.path("subjectId").asString(null)))
                .as("a proposal is no decision")
                .isEmpty();
    }

    @Test
    void onlyOwnersAndAdminsReadTheTrailInPersonAndOnlyTheirOrganizations() {
        TestOrg organization = TestOrg.create();
        TestOrg other = TestOrg.create();
        UUID token = organization
                .owner()
                .post(
                        "/api/v1/organization/tokens",
                        Map.of("name", "a token " + UUID.randomUUID(), "scopes", List.of("entries.view")))
                .expect(201)
                .id();
        organization.owner().get(TRAIL).expect(200);
        organization.member(Role.ADMIN).get(TRAIL).expect(200);
        for (Api refused :
                List.of(organization.member(Role.OPERATOR), organization.member(Role.VIEWER), organization.api())) {
            Api.Reply reply = refused.get(TRAIL);
            assertThat(reply.status()).as(reply.text()).isEqualTo(403);
            assertThat(reply.problem()).isEqualTo("permission-denied");
        }
        Api.Reply asked = organization
                .owner()
                .post(
                        "/api/v1/organization/tokens",
                        Map.of("name", "a reader " + UUID.randomUUID(), "scopes", List.of("security.view")));
        assertThat(asked.status()).as(asked.text()).isEqualTo(422);
        assertThat(asked.problem()).isEqualTo("token-scope-people-only");
        assertThat(trail(other.owner()))
                .as("another organization's trail")
                .noneMatch(
                        event -> token.toString().equals(event.path("subjectId").asString(null)));
    }

    @Test
    void aReplayedWriteLeavesNothingNew() {
        TestOrg organization = TestOrg.create();
        Api owner = organization.owner();
        String key = Keys.fresh();
        Map<String, String> body = Map.of("email", TestOrg.Person.newEmail(), "role", "viewer");
        UUID invitation = owner.post("/api/v1/organization/invitations", body, key)
                .expect(201)
                .id();
        assertThat(owner.post("/api/v1/organization/invitations", body, key)
                        .expect(201)
                        .replayed())
                .isTrue();
        assertThat(trail(owner))
                .filteredOn(event ->
                        invitation.toString().equals(event.path("subjectId").asString(null)))
                .hasSize(1);
    }

    @Test
    void theTrailPagesNewestFirstAndRefusesWhatItCannotRead() {
        TestOrg organization = TestOrg.create();
        Api owner = organization.owner();
        for (int index = 0; index < 3; index++) {
            owner.post("/api/v1/organization/invitations", Map.of("email", TestOrg.Person.newEmail(), "role", "viewer"))
                    .expect(201);
        }
        List<String> seen = new ArrayList<>();
        String cursor = null;
        do {
            Api.Reply page = owner.get(TRAIL + "?limit=2" + (cursor == null ? "" : "&cursor=" + cursor))
                    .expect(200);
            assertThat(page.at("/items").size()).isBetween(1, 2);
            page.at("/items").forEach(event -> seen.add(event.get("id").asString()));
            cursor = page.at("/nextCursor").isNull() ? null : page.string("/nextCursor");
        } while (cursor != null);
        assertThat(seen)
                .as("every row once")
                .doesNotHaveDuplicates()
                .hasSize(trail(owner).size());
        assertThat(seen).isSortedAccordingTo((one, two) -> UUID.fromString(two).compareTo(UUID.fromString(one)));
        for (String limit : List.of("0", "201", "-1")) {
            Api.Reply refused = owner.get(TRAIL + "?limit=" + limit);
            assertThat(refused.status()).as(limit).isEqualTo(400);
        }
        Api.Reply badCursor = owner.get(TRAIL + "?cursor=not-a-cursor");
        assertThat(badCursor.status()).as(badCursor.text()).isEqualTo(400);
    }

    private static Api.Reply signIn(Api browser, String email, String password) {
        return browser.post("/api/v1/auth/login", Map.of("email", email, "password", password));
    }

    /** The whole trail the reader's organization keeps, newest first. */
    private static List<JsonNode> trail(Api reader) {
        List<JsonNode> events = new ArrayList<>();
        String cursor = null;
        do {
            Api.Reply page = reader.get(TRAIL + "?limit=200" + (cursor == null ? "" : "&cursor=" + cursor))
                    .expect(200);
            page.at("/items").forEach(events::add);
            cursor = page.at("/nextCursor").isNull() ? null : page.string("/nextCursor");
        } while (cursor != null);
        return events;
    }

    private static Predicate<JsonNode> kind(String kind) {
        return event -> kind.equals(event.path("kind").asString(null));
    }

    private static long count(List<JsonNode> events, String kind) {
        return events.stream().filter(kind(kind)).count();
    }

    /** The one row of that kind about that token, invitation or adjustment. */
    private static JsonNode only(List<JsonNode> events, String kind, UUID subject) {
        List<JsonNode> found = events.stream()
                .filter(kind(kind))
                .filter(event ->
                        subject.toString().equals(event.path("subjectId").asString(null)))
                .toList();
        assertThat(found).as(kind + " of " + subject).hasSize(1);
        return found.getFirst();
    }

    /** The rows of no organization. */
    private static long nobodys() {
        return TestApplication.jdbc()
                .sql("SELECT count(*) FROM identity.security_events WHERE organization_id IS NULL")
                .query(Long.class)
                .single();
    }
}
