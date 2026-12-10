package com.iamcesarcuellar.ledger.testing;

import com.iamcesarcuellar.ledger.identity.Role;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import tools.jackson.databind.JsonNode;

/**
 * An organization a test creates for itself, through the API as a person does: its owner registers with it, its
 * members are registered and added by the owner, and its API token, with every scope a token may hold, is created by the
 * owner in person. Nothing here is shared between tests: every name, email and reference carries a fresh identifier.
 */
public final class TestOrg {

    public static final String PASSWORD = "password-of-a-test";
    private static final AtomicLong NAMES = new AtomicLong();

    /** A wallet of the organization: its identifier and its ledger account's. */
    public record Wallet(UUID id, UUID accountId, String kind, String reference) {}

    public final UUID id;
    public final UUID ownerId;
    private final String ownerEmail;
    private final Api owner;
    private final Map<String, UUID> systemAccounts = new LinkedHashMap<>();
    private Api api;

    private TestOrg(UUID id, UUID ownerId, String ownerEmail, Api owner) {
        this.id = id;
        this.ownerId = ownerId;
        this.ownerEmail = ownerEmail;
        this.owner = owner;
    }

    /** A new organization, with its owner signed in. */
    public static TestOrg create() {
        long number = NAMES.incrementAndGet();
        Person person = Person.register("Test organization " + number + " "
                + UUID.randomUUID().toString().substring(0, 8));
        return new TestOrg(
                person.organizationId(),
                person.userId(),
                person.email(),
                person.session().in(person.organizationId()));
    }

    /** The owner's session, in this organization. */
    public Api owner() {
        return owner;
    }

    /** The address the owner signs in with. */
    public String ownerEmail() {
        return ownerEmail;
    }

    /**
     * The owner signed in again, in this organization: a session of now, for a test that may run after others moved the
     * tests' clock past the end of the first one.
     */
    public Api ownerSignedInAgain() {
        Api browser = Api.anonymous();
        browser.get("/api/v1/auth/csrf").expect(204);
        browser.post("/api/v1/auth/login", Map.of("email", ownerEmail, "password", PASSWORD))
                .expect(200);
        return browser.in(id);
    }

    /** A system's client with every scope a token may hold, created once by the owner. */
    public synchronized Api api() {
        if (api == null) {
            api = token(grantableScopes());
        }
        return api;
    }

    /** A new API token with these scopes, created by the owner in person. */
    public Api token(List<String> scopes) {
        Api.Reply created = owner.post(
                        "/api/v1/organization/tokens",
                        Map.of(
                                "name",
                                "test token " + UUID.randomUUID().toString().substring(0, 8),
                                "scopes",
                                scopes))
                .expect(201);
        return Api.token(created.string("/secret"), id);
    }

    /** Every scope an API token may hold. */
    public List<String> grantableScopes() {
        JsonNode grantable =
                owner.get("/api/v1/organization/tokens/scopes").expect(200).at("/grantable");
        List<String> scopes = new ArrayList<>();
        grantable.forEach(scope -> scopes.add(scope.asString()));
        return scopes;
    }

    /** A new person, added to the organization with that role by the owner; answers their session in it. */
    public Api member(Role role) {
        return memberPerson(role).session().in(id);
    }

    /**
     * As {@link #member}, with the person's identifiers. The owner invites the address first (ADR 156); the person
     * registers with it, and the invitation becomes their membership.
     */
    public Person memberPerson(Role role) {
        String email = Person.newEmail();
        owner.post("/api/v1/organization/invitations", Map.of("email", email, "role", role.code()))
                .expect(201);
        return Person.register(
                email,
                "Own organization of a member " + UUID.randomUUID().toString().substring(0, 8));
    }

    /** The organization's system posting account of that purpose in COP. */
    public synchronized UUID account(String purpose) {
        return systemAccounts.computeIfAbsent(purpose, wanted -> {
            JsonNode items = api().get("/api/v1/accounts").expect(200).at("/items");
            for (JsonNode account : items) {
                if (wanted.equals(account.path("purpose").asString(null))
                        && "COP".equals(account.path("currency").asString(null))) {
                    return UUID.fromString(account.get("id").asString());
                }
            }
            throw new AssertionError("The chart has no " + wanted + " account in COP");
        });
    }

    /** A new wallet in COP for a holder of that kind (customer or merchant). */
    public Wallet wallet(String kind) {
        String reference = (kind.equals("merchant") ? "MER-" : "CUS-")
                + UUID.randomUUID().toString().substring(0, 12);
        Api.Reply created = api().post(
                        "/api/v1/wallets",
                        Map.of(
                                "holder",
                                Map.of(
                                        "kind",
                                        kind,
                                        "externalReference",
                                        reference,
                                        "name",
                                        "Synthetic holder " + reference),
                                "currency",
                                "COP"))
                .expect(201);
        return new Wallet(created.id(), UUID.fromString(created.string("/account/id")), kind, reference);
    }

    /** Records a two-line entry in COP: debit one account, credit another. */
    public UUID entry(UUID debit, UUID credit, long amount) {
        return api().post("/api/v1/entries", entryBody("Test entry", debit, credit, amount), Keys.fresh())
                .expect(201)
                .id();
    }

    /** Puts money in a wallet: an entry from the payout bank (1200) to the wallet's account. */
    public UUID fund(Wallet wallet, long amount) {
        return entry(account("payout_bank"), wallet.accountId(), amount);
    }

    public static Map<String, Object> entryBody(String description, UUID debit, UUID credit, long amount) {
        return Map.of(
                "description",
                description,
                "lines",
                List.of(
                        Map.of("accountId", debit, "side", "debit", "amount", amount, "currency", "COP"),
                        Map.of("accountId", credit, "side", "credit", "amount", amount, "currency", "COP")));
    }

    /** A registered person: their own organization, their identifier, their email and their session. */
    public record Person(UUID userId, UUID organizationId, String email, Api session) {

        /** An address nobody has registered with. */
        public static String newEmail() {
            return "person-" + UUID.randomUUID() + "@example.test";
        }

        static Person register(String organizationName) {
            return register(newEmail(), organizationName);
        }

        /** Registers with that address and a first organization of that name; answers that organization's person. */
        public static Person register(String email, String organizationName) {
            Api browser = Api.anonymous();
            browser.get("/api/v1/auth/csrf").expect(204);
            Api.Reply registered = browser.post(
                            "/api/v1/auth/register",
                            Map.of(
                                    "email",
                                    email,
                                    "displayName",
                                    "Synthetic person",
                                    "password",
                                    PASSWORD,
                                    "organizationName",
                                    organizationName))
                    .expect(201);
            // The organizations the person belongs to once registered: their own, and those that invited them.
            UUID own = null;
            for (JsonNode organization : registered.json().at("/organizations")) {
                if (organizationName.equals(organization.path("name").asString(null))) {
                    own = UUID.fromString(organization.get("id").asString());
                }
            }
            if (own == null) {
                throw new AssertionError("The registration answered without its organization: " + registered.text());
            }
            return new Person(UUID.fromString(registered.string("/user/id")), own, email, browser);
        }
    }
}
