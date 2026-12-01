package com.iamcesarcuellar.ledger.common.problem;

import java.time.Instant;
import java.util.List;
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
     * Checks a period [from, to) of a list or a report: when both ends are given, it must start before it ends. Every list
     * and report that takes a period refuses one that does not with this same problem, on {@code to} (ADR 141).
     */
    public static void requirePeriod(Instant from, Instant to) {
        if (from != null && to != null && !from.isBefore(to)) {
            throw invalidParameter("to", "The end of the period comes after its start.");
        }
    }
}
