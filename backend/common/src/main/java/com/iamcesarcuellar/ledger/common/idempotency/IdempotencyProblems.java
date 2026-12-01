package com.iamcesarcuellar.ledger.common.idempotency;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import org.springframework.http.HttpStatus;

/** The problems of the Idempotency-Key header. Each slug is documented in docs/api/problems.md. */
public final class IdempotencyProblems {

    public static final String KEY_REQUIRED = "idempotency-key-required";
    public static final String KEY_INVALID = "idempotency-key-invalid";
    public static final String KEY_REUSED = "idempotency-key-reused";

    private IdempotencyProblems() {}

    public static ApiProblem keyRequired() {
        return new ApiProblem(
                HttpStatus.BAD_REQUEST,
                KEY_REQUIRED,
                "Idempotency key required",
                "This operation records money movements: send an Idempotency-Key header with a new random key, "
                        + "and the same key when you retry the same request.");
    }

    public static ApiProblem keyInvalid() {
        return new ApiProblem(
                HttpStatus.BAD_REQUEST,
                KEY_INVALID,
                "Invalid idempotency key",
                "An idempotency key has 8 to 128 letters, digits, dots, underscores, colons or hyphens, such as a UUID.");
    }

    public static ApiProblem keyReused() {
        return new ApiProblem(
                HttpStatus.UNPROCESSABLE_CONTENT,
                KEY_REUSED,
                "Idempotency key reused",
                "That idempotency key was already used for a different request. Nothing was executed; "
                        + "use a new key for a new request.");
    }
}
