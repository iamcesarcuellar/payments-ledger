package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.identity.Role;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * People join an organization through invitations (ADR 156): inviting an address answers the same whether or not
 * somebody registered with it, the invitation becomes a membership when that person registers, signs in or asks who
 * they are, a cancelled one gives nothing, and only an owner invites an owner. Adding a registered user by address,
 * which told who was registered, no longer exists.
 */
@Tag("security")
class InvitationsTest {

    private static Map<String, Object> invitation(String email, Role role) {
        return Map.of("email", email, "role", role.code());
    }

    /** The names of an answer's members, in order. */
    private static List<String> members(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.propertyNames().forEach(names::add);
        return names;
    }

    /** The role the person holds in the organization, as their own list of organizations says, or null. */
    private static String roleIn(Api person, UUID organizationId) {
        for (JsonNode organization :
                person.in(null).get("/api/v1/me").expect(200).at("/organizations")) {
            if (organizationId.toString().equals(organization.path("id").asString(null))) {
                return organization.path("role").asString(null);
            }
        }
        return null;
    }

    @Test
    void invitingAnswersAlikeForAnAddressSomebodyRegisteredAndForOneNobodyDid() {
        TestOrg organization = TestOrg.create();
        TestOrg.Person registered =
                TestOrg.Person.register(TestOrg.Person.newEmail(), "Synthetic organization " + UUID.randomUUID());
        String nobody = TestOrg.Person.newEmail();
        Api.Reply first = organization
                .owner()
                .post("/api/v1/organization/invitations", invitation(registered.email(), Role.VIEWER))
                .expect(201);
        Api.Reply second = organization
                .owner()
                .post("/api/v1/organization/invitations", invitation(nobody, Role.VIEWER))
                .expect(201);
        assertThat(members(second.json())).isEqualTo(members(first.json()));
        assertThat(roleIn(registered.session(), organization.id))
                .as("the registered person joins when they ask who they are")
                .isEqualTo("viewer");
        TestOrg.Person later = TestOrg.Person.register(nobody, "Synthetic organization " + UUID.randomUUID());
        assertThat(roleIn(later.session(), organization.id))
                .as("the other joins when they register")
                .isEqualTo("viewer");
        later.session().in(organization.id).get("/api/v1/organization").expect(200);
    }

    @Test
    void anInvitationBecomesAMembershipWhenThePersonSignsIn() {
        TestOrg organization = TestOrg.create();
        TestOrg.Person person =
                TestOrg.Person.register(TestOrg.Person.newEmail(), "Synthetic organization " + UUID.randomUUID());
        organization
                .owner()
                .post("/api/v1/organization/invitations", invitation(person.email(), Role.OPERATOR))
                .expect(201);
        Api browser = Api.anonymous();
        browser.get("/api/v1/auth/csrf").expect(204);
        JsonNode signedIn = browser.post(
                        "/api/v1/auth/login", Map.of("email", person.email(), "password", TestOrg.PASSWORD))
                .expect(200)
                .json();
        List<String> joined = new ArrayList<>();
        signedIn.at("/organizations").forEach(item -> joined.add(item.path("id").asString("")));
        assertThat(joined).contains(organization.id.toString());
        assertThat(organization
                        .owner()
                        .get("/api/v1/organization/invitations")
                        .expect(200)
                        .at("/items")
                        .size())
                .as("the invitation is no longer open")
                .isZero();
    }

    @Test
    void aCancelledInvitationGivesNoMembership() {
        TestOrg organization = TestOrg.create();
        String email = TestOrg.Person.newEmail();
        UUID invitationId = organization
                .owner()
                .post("/api/v1/organization/invitations", invitation(email, Role.ADMIN))
                .expect(201)
                .id();
        organization
                .owner()
                .delete("/api/v1/organization/invitations/" + invitationId)
                .expect(204);
        TestOrg.Person person = TestOrg.Person.register(email, "Synthetic organization " + UUID.randomUUID());
        assertThat(roleIn(person.session(), organization.id)).isNull();
        assertThat(person.session()
                        .in(organization.id)
                        .get("/api/v1/organization")
                        .status())
                .isEqualTo(404);
    }

    @Test
    void onlyAnOwnerInvitesAnOwner() {
        TestOrg organization = TestOrg.create();
        Api admin = organization.member(Role.ADMIN);
        Api.Reply refused =
                admin.post("/api/v1/organization/invitations", invitation(TestOrg.Person.newEmail(), Role.OWNER));
        assertThat(refused.status()).as(refused.text()).isEqualTo(403);
        assertThat(refused.problem()).isEqualTo("permission-denied");
        admin.post("/api/v1/organization/invitations", invitation(TestOrg.Person.newEmail(), Role.OPERATOR))
                .expect(201);
        Api operator = organization.member(Role.OPERATOR);
        assertThat(operator.post("/api/v1/organization/invitations", invitation(TestOrg.Person.newEmail(), Role.VIEWER))
                        .status())
                .as("an operator manages no members")
                .isEqualTo(403);
    }

    @Test
    void aRegisteredUserIsNoLongerAddedByAddress() {
        TestOrg organization = TestOrg.create();
        TestOrg.Person person =
                TestOrg.Person.register(TestOrg.Person.newEmail(), "Synthetic organization " + UUID.randomUUID());
        Api.Reply added =
                organization.owner().post("/api/v1/organization/members", invitation(person.email(), Role.VIEWER));
        assertThat(added.status()).as(added.text()).isEqualTo(405);
        assertThat(roleIn(person.session(), organization.id)).isNull();
    }
}
