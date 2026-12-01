package com.iamcesarcuellar.ledger.tests.properties;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.Role;
import com.iamcesarcuellar.ledger.identity.RolePermissions;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Operations;
import com.iamcesarcuellar.ledger.testing.RunCounters;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestFactory;

/**
 * Permissions, complete and not at random (ADR 102, 112, 113): for every operation that declares its permission,
 * every role, a person who is not a member, and an API token with each scope alone, the answer is the one the table of
 * permissions says. Whoever lacks the permission gets 403 even with an invalid body, since the permission is checked
 * before the content; a non-member gets 404; whoever holds it gets past the check (anything but 401, 403 or a server
 * error); and no operation that only a person may do passes with a token, whatever its scopes.
 */
@Tag("properties")
class PermissionsTest {

    private static TestOrg organization;
    private static final Map<Role, Api> roles = new LinkedHashMap<>();
    private static final Map<String, Api> tokens = new LinkedHashMap<>();
    private static Api stranger;

    @BeforeAll
    static void callers() {
        organization = TestOrg.create();
        roles.put(Role.OWNER, organization.owner());
        for (Role role : List.of(Role.ADMIN, Role.OPERATOR, Role.VIEWER)) {
            roles.put(role, organization.member(role));
        }
        for (String scope : organization.grantableScopes()) {
            tokens.put(scope, organization.token(List.of(scope)));
        }
        stranger = TestOrg.create().owner().in(organization.id);
    }

    @TestFactory
    Stream<DynamicTest> everyOperationAnswersEveryCallerAsTheTableSays() {
        List<Operations.Operation> operations = Operations.all();
        assertThat(operations).as("operations found").hasSizeGreaterThan(90);
        List<DynamicTest> tests = new ArrayList<>();
        for (Operations.Operation operation : operations) {
            tests.add(DynamicTest.dynamicTest(operation.toString(), () -> check(operation)));
        }
        return tests.stream();
    }

    private static void check(Operations.Operation operation) {
        Map<String, String> values = new HashMap<>();
        operation
                .variables()
                .forEach((name, type) -> values.put(
                        name, type == UUID.class ? UUID.randomUUID().toString() : type == String.class ? "x" : "1"));
        String path = Operations.fill(operation, values);
        List<String> wrong = new ArrayList<>();
        for (Map.Entry<Role, Api> role : roles.entrySet()) {
            boolean allowed = operation.personOnly() || RolePermissions.grants(role.getKey(), operation.permission());
            judge(
                    wrong,
                    "role " + role.getKey().code(),
                    send(role.getValue(), operation, path),
                    allowed ? "pass" : "403");
        }
        if (!operation.personOnly()) {
            judge(wrong, "a person of another organization", send(stranger, operation, path), "404");
        }
        for (Map.Entry<String, Api> token : tokens.entrySet()) {
            Permission scope = Permission.find(token.getKey()).orElseThrow();
            boolean allowed =
                    !operation.personOnly() && operation.permission() == scope && !RolePermissions.isPeopleOnly(scope);
            judge(
                    wrong,
                    "a token with " + token.getKey(),
                    send(token.getValue(), operation, path),
                    allowed ? "pass" : "403");
        }
        assertThat(wrong)
                .as(operation + " (permission " + (operation.personOnly() ? "a person's" : operation.permission())
                        + ")")
                .isEmpty();
    }

    private static Api.Reply send(Api caller, Operations.Operation operation, String path) {
        RunCounters.property("permissions (every operation, role and scope)", 1, 0);
        Api.Request request = caller.request(operation.method(), path);
        if (operation.writes()) {
            // An invalid body: whoever lacks the permission must get 403 all the same (ADR 113).
            request.body("{\"invalid\":").key("test-permission-" + UUID.randomUUID());
        }
        return request.send();
    }

    private static void judge(List<String> wrong, String caller, Api.Reply reply, String expected) {
        boolean right = switch (expected) {
            case "403" -> reply.status() == 403;
            case "404" -> reply.status() == 404;
            default -> reply.status() != 401 && reply.status() != 403 && reply.status() < 500;
        };
        if (!right) {
            wrong.add(caller + ": expected " + expected + ", got " + reply.status() + " " + reply.problem());
        }
    }
}
