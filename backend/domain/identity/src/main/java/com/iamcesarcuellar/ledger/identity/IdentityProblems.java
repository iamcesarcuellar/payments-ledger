package com.iamcesarcuellar.ledger.identity;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import org.springframework.http.HttpStatus;

/** The problems the identity module reports. Each slug is documented in docs/api/problems.md. */
public final class IdentityProblems {

    public static final String AUTHENTICATION_REQUIRED = "authentication-required";
    public static final String INVALID_CREDENTIALS = "invalid-credentials";
    public static final String CSRF_TOKEN_INVALID = "csrf-token-invalid";
    public static final String ACCESS_DENIED = "access-denied";
    public static final String PERMISSION_DENIED = "permission-denied";
    public static final String ORGANIZATION_REQUIRED = "organization-required";
    public static final String ORGANIZATION_NOT_FOUND = "organization-not-found";
    public static final String EMAIL_ALREADY_REGISTERED = "email-already-registered";
    public static final String USER_NOT_REGISTERED = "user-not-registered";
    public static final String ALREADY_A_MEMBER = "already-a-member";
    public static final String MEMBER_NOT_FOUND = "member-not-found";
    public static final String LAST_OWNER = "last-owner";
    public static final String PASSWORD_TOO_LONG = "password-too-long";

    private IdentityProblems() {
    }

    public static ApiProblem invalidCredentials() {
        return new ApiProblem(HttpStatus.UNAUTHORIZED, INVALID_CREDENTIALS,
                "Invalid credentials", "The email or the password is not correct.");
    }

    public static ApiProblem passwordTooLong() {
        return new ApiProblem(HttpStatus.BAD_REQUEST, PASSWORD_TOO_LONG,
                "Password too long", "A password may take at most 72 bytes once encoded in UTF-8.");
    }

    public static ApiProblem permissionDenied(Permission permission) {
        return new ApiProblem(HttpStatus.FORBIDDEN, PERMISSION_DENIED,
                "Permission denied", "Your role in this organization does not grant " + permission.code() + ".");
    }

    public static ApiProblem organizationRequired() {
        return new ApiProblem(HttpStatus.BAD_REQUEST, ORGANIZATION_REQUIRED,
                "Organization required", "Send the Organization-Id header with the organization to act on.");
    }

    /** Also used when the organization exists but the caller is not a member: both look the same. */
    public static ApiProblem organizationNotFound() {
        return new ApiProblem(HttpStatus.NOT_FOUND, ORGANIZATION_NOT_FOUND,
                "Organization not found", "No organization with that identifier is available to you.");
    }

    public static ApiProblem emailAlreadyRegistered() {
        return new ApiProblem(HttpStatus.CONFLICT, EMAIL_ALREADY_REGISTERED,
                "Email already registered", "A user with that email address already exists.");
    }

    public static ApiProblem userNotRegistered() {
        return new ApiProblem(HttpStatus.UNPROCESSABLE_CONTENT, USER_NOT_REGISTERED,
                "User not registered", "Only users who have already registered can be added as members.");
    }

    public static ApiProblem alreadyAMember() {
        return new ApiProblem(HttpStatus.CONFLICT, ALREADY_A_MEMBER,
                "Already a member", "That user already belongs to this organization.");
    }

    public static ApiProblem memberNotFound() {
        return new ApiProblem(HttpStatus.NOT_FOUND, MEMBER_NOT_FOUND,
                "Member not found", "That user is not a member of this organization.");
    }

    public static ApiProblem lastOwner() {
        return new ApiProblem(HttpStatus.CONFLICT, LAST_OWNER,
                "Last owner", "An organization always keeps at least one owner.");
    }
}
