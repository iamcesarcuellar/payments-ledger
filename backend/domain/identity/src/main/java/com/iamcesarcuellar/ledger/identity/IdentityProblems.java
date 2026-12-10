package com.iamcesarcuellar.ledger.identity;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

/** The problems the identity module reports. Each slug is documented in docs/api/problems.md. */
public final class IdentityProblems {

    public static final String AUTHENTICATION_REQUIRED = "authentication-required";
    public static final String INVALID_CREDENTIALS = "invalid-credentials";
    public static final String CURRENT_PASSWORD_INCORRECT = "current-password-incorrect";
    public static final String SAMPLE_ACCOUNT = "sample-account";
    public static final String CSRF_TOKEN_INVALID = "csrf-token-invalid";
    public static final String ACCESS_DENIED = "access-denied";
    public static final String PERMISSION_DENIED = "permission-denied";
    public static final String ORGANIZATION_REQUIRED = "organization-required";
    public static final String ORGANIZATION_NOT_FOUND = "organization-not-found";
    public static final String EMAIL_ALREADY_REGISTERED = "email-already-registered";
    public static final String ALREADY_A_MEMBER = "already-a-member";
    public static final String MEMBER_NOT_FOUND = "member-not-found";
    public static final String LAST_OWNER = "last-owner";
    public static final String PASSWORD_TOO_LONG = "password-too-long";
    public static final String PASSWORD_TOO_SHORT = "password-too-short";
    public static final String PASSWORD_TOO_COMMON = "password-too-common";
    public static final String ALREADY_INVITED = "already-invited";
    public static final String INVITATION_NOT_FOUND = "invitation-not-found";
    public static final String TOKEN_INVALID = "token-invalid";
    public static final String PERSON_REQUIRED = "person-required";
    public static final String TOKEN_NOT_FOUND = "token-not-found";
    public static final String TOKEN_SCOPE_PEOPLE_ONLY = "token-scope-people-only";
    public static final String TOKEN_SCOPE_NOT_HELD = "token-scope-not-held";
    public static final String TOKEN_NAME_TAKEN = "token-name-taken";
    public static final String TOKEN_EXPIRY_OUT_OF_RANGE = "token-expiry-out-of-range";

    /** The challenge every 401 of the API carries: the Bearer scheme, the one an API token travels in. */
    public static final String CHALLENGE = "Bearer realm=\"payments-ledger\"";

    private IdentityProblems() {}

    public static ApiProblem invalidCredentials() {
        return new ApiProblem(
                        HttpStatus.UNAUTHORIZED,
                        INVALID_CREDENTIALS,
                        "Invalid credentials",
                        "The email or the password is not correct.")
                .header(HttpHeaders.WWW_AUTHENTICATE, CHALLENGE);
    }

    /**
     * The password given as the current one is not the account's (ADR 205). A 403, not a 401: the session is still
     * good, and a 401 would tell the panel that it ended.
     */
    public static ApiProblem currentPasswordIncorrect() {
        return new ApiProblem(
                HttpStatus.FORBIDDEN,
                CURRENT_PASSWORD_INCORRECT,
                "Current password incorrect",
                "The current password given is not this account's. The password was not changed.");
    }

    /**
     * A sample account of the local stack keeps the password the demo publishes (ADR 160, 205): the demo's data and its
     * rehearsals sign in with it.
     */
    public static ApiProblem sampleAccount() {
        return new ApiProblem(
                HttpStatus.FORBIDDEN,
                SAMPLE_ACCOUNT,
                "Sample account",
                "The sample accounts keep the password the demo publishes. Register an account of your own to choose one.");
    }

    public static ApiProblem passwordTooLong(int maxLength) {
        return new ApiProblem(
                        HttpStatus.BAD_REQUEST,
                        PASSWORD_TOO_LONG,
                        "Password too long",
                        "A password may have at most " + maxLength + " characters.")
                .with("maxLength", maxLength);
    }

    public static ApiProblem passwordTooShort(int minLength) {
        return new ApiProblem(
                        HttpStatus.BAD_REQUEST,
                        PASSWORD_TOO_SHORT,
                        "Password too short",
                        "A password needs at least " + minLength
                                + " characters. A phrase of a few words is a good one.")
                .with("minLength", minLength);
    }

    public static ApiProblem passwordTooCommon() {
        return new ApiProblem(
                HttpStatus.BAD_REQUEST,
                PASSWORD_TOO_COMMON,
                "Password too common",
                "That password is among the most used ones, or repeats one, or is the address or the name given. "
                        + "Choose another.");
    }

    /** Too many failed sign-ins of the account or from the address: the wait is in Retry-After (ADR 155). */
    public static ApiProblem tooManySignIns(Duration wait) {
        return CommonProblems.tooManyRequests(
                wait, "Too many failed sign-ins of this account or from this address. Wait before trying again.");
    }

    /** Too many registrations from the address: the wait is in Retry-After (ADR 156). */
    public static ApiProblem tooManyRegistrations(Duration wait) {
        return CommonProblems.tooManyRequests(
                wait, "Too many registrations from this address. Wait before trying again.");
    }

    public static ApiProblem permissionDenied(Permission permission) {
        return new ApiProblem(
                        HttpStatus.FORBIDDEN,
                        PERMISSION_DENIED,
                        "Permission denied",
                        "Your role in this organization does not grant " + permission.code() + ".")
                .with("permission", permission.code());
    }

    /** An API token asked for what only a person does (ADR 102). */
    public static ApiProblem permissionPeopleOnly(Permission permission) {
        return new ApiProblem(
                        HttpStatus.FORBIDDEN,
                        PERMISSION_DENIED,
                        "Permission denied",
                        "Only a person signed in to the panel holds " + permission.code()
                                + ": an API token never does.")
                .with("permission", permission.code());
    }

    /** An API token without the scope the operation asks for. */
    public static ApiProblem scopeMissing(Permission permission) {
        return new ApiProblem(
                        HttpStatus.FORBIDDEN,
                        PERMISSION_DENIED,
                        "Permission denied",
                        "This API token's scopes do not include " + permission.code() + ".")
                .with("permission", permission.code());
    }

    /** An API token whose scope its creator's role no longer grants: a token never does more than its creator. */
    public static ApiProblem creatorLacksPermission(Permission permission) {
        return new ApiProblem(
                        HttpStatus.FORBIDDEN,
                        PERMISSION_DENIED,
                        "Permission denied",
                        "The member who created this API token no longer holds " + permission.code() + ".")
                .with("permission", permission.code());
    }

    /** What a person does for themselves (their profile, their organizations, the tokens) is never done by a token. */
    public static ApiProblem personRequired() {
        return new ApiProblem(
                HttpStatus.FORBIDDEN,
                PERSON_REQUIRED,
                "A person is required",
                "Only a person signed in to the panel does this; an API token cannot.");
    }

    /** The same answer for an unknown, a revoked and an expired token, on purpose: it never says which. */
    public static ApiProblem tokenInvalid() {
        return new ApiProblem(
                HttpStatus.UNAUTHORIZED,
                TOKEN_INVALID,
                "Invalid API token",
                "The API token is not valid: it is unknown, revoked or expired.");
    }

    public static ApiProblem tokenNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                TOKEN_NOT_FOUND,
                "API token not found",
                "No API token with that identifier exists in this organization.");
    }

    public static ApiProblem tokenScopePeopleOnly(Collection<Permission> scopes) {
        List<String> codes = scopes.stream().map(Permission::code).toList();
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        TOKEN_SCOPE_PEOPLE_ONLY,
                        "Scope only for people",
                        "Only a person signed in to the panel does what these permissions allow, so no API token may have them: "
                                + String.join(", ", codes) + ".")
                .with("scopes", codes);
    }

    public static ApiProblem tokenScopeNotHeld(Collection<Permission> scopes) {
        List<String> codes = scopes.stream().map(Permission::code).toList();
        return new ApiProblem(
                        HttpStatus.FORBIDDEN,
                        TOKEN_SCOPE_NOT_HELD,
                        "Scope not held",
                        "Your role does not grant these permissions, so you cannot give them to an API token: "
                                + String.join(", ", codes) + ".")
                .with("scopes", codes);
    }

    public static ApiProblem tokenNameTaken(String name) {
        return new ApiProblem(
                        HttpStatus.CONFLICT,
                        TOKEN_NAME_TAKEN,
                        "Name taken",
                        "An API token of this organization that is not revoked is already called " + name + ".")
                .with("name", name);
    }

    public static ApiProblem tokenExpiryOutOfRange(Duration minimum, Duration maximum) {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        TOKEN_EXPIRY_OUT_OF_RANGE,
                        "Expiry out of range",
                        "An API token expires at least " + minimum.toMinutes() + " minute from now and at most "
                                + maximum.toDays() + " days from now, or never.")
                .with("minimumSeconds", minimum.toSeconds())
                .with("maximumDays", maximum.toDays());
    }

    public static ApiProblem organizationRequired() {
        return new ApiProblem(
                HttpStatus.BAD_REQUEST,
                ORGANIZATION_REQUIRED,
                "Organization required",
                "Send the Organization-Id header with the organization to act on.");
    }

    /** Also used when the organization exists but the caller is not a member: both look the same. */
    public static ApiProblem organizationNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                ORGANIZATION_NOT_FOUND,
                "Organization not found",
                "No organization with that identifier is available to you.");
    }

    public static ApiProblem emailAlreadyRegistered() {
        return new ApiProblem(
                HttpStatus.CONFLICT,
                EMAIL_ALREADY_REGISTERED,
                "Email already registered",
                "A user with that email address already exists.");
    }

    public static ApiProblem alreadyInvited() {
        return new ApiProblem(
                HttpStatus.CONFLICT,
                ALREADY_INVITED,
                "Already invited",
                "That address already has an open invitation to this organization.");
    }

    public static ApiProblem invitationNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                INVITATION_NOT_FOUND,
                "Invitation not found",
                "No open invitation with that identifier in this organization.");
    }

    public static ApiProblem alreadyAMember() {
        return new ApiProblem(
                HttpStatus.CONFLICT,
                ALREADY_A_MEMBER,
                "Already a member",
                "That user already belongs to this organization.");
    }

    public static ApiProblem memberNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                MEMBER_NOT_FOUND,
                "Member not found",
                "That user is not a member of this organization.");
    }

    public static ApiProblem lastOwner() {
        return new ApiProblem(
                HttpStatus.CONFLICT, LAST_OWNER, "Last owner", "An organization always keeps at least one owner.");
    }
}
