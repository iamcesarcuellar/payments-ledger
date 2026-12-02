package com.iamcesarcuellar.ledger.common.problem;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

/** Problems that any module may report. Both types are documented in docs/api/problems.md. */
public final class CommonProblems {

    private CommonProblems() {}

    /** One or more fields of the body break a rule that bean validation cannot express on its own. */
    public static ApiProblem invalidRequest(List<InvalidField> errors) {
        return new ApiProblem(
                        HttpStatus.BAD_REQUEST,
                        ProblemTypes.INVALID_REQUEST,
                        "The request is not valid",
                        "One or more fields of the request are not valid.")
                .with("errors", List.copyOf(errors));
    }

    /** A query or path parameter is missing, malformed or out of range. */
    public static ApiProblem invalidParameter(String parameter, String detail) {
        return new ApiProblem(HttpStatus.BAD_REQUEST, ProblemTypes.INVALID_PARAMETER, "Invalid parameter", detail)
                .with("parameter", parameter);
    }

    /**
     * Too many requests, or too many failed sign-ins, in a short time (ADR 155, 161): 429 with the wait in seconds, both
     * in the {@code Retry-After} header and in the {@code retryAfter} member. The detail says which limit was reached.
     */
    public static ApiProblem tooManyRequests(Duration wait, String detail) {
        long seconds = Math.max(1, (wait.toMillis() + 999) / 1000);
        return new ApiProblem(HttpStatus.TOO_MANY_REQUESTS, ProblemTypes.TOO_MANY_REQUESTS, "Too many requests", detail)
                .with("retryAfter", seconds)
                .header(HttpHeaders.RETRY_AFTER, Long.toString(seconds));
    }

    /** A request body larger than the API accepts (ADR 163). */
    public static ApiProblem requestTooLarge(long maxBytes) {
        return new ApiProblem(
                        HttpStatus.CONTENT_TOO_LARGE,
                        ProblemTypes.REQUEST_TOO_LARGE,
                        "Request too large",
                        "The request body is larger than this operation accepts.")
                .with("maxBytes", maxBytes);
    }

    /**
     * Checks a period [from, to) of a list or a report: when both ends are given, it must start before it ends. Every list
     * and report that takes a period refuses one that does not with this same problem, on {@code to} (ADR 141).
     */
    public static void requirePeriod(Instant from, Instant to) {
        if (from != null && to != null && !from.isBefore(to)) {
            throw invalidParameter("to", "The end of the period comes after its start.");
        }
    }
}
