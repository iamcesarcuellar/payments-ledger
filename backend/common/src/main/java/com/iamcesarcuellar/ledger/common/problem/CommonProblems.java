package com.iamcesarcuellar.ledger.common.problem;

import java.util.List;
import org.springframework.http.HttpStatus;

/** Problems that any module may report. Both types are documented in docs/api/problems.md. */
public final class CommonProblems {

    private CommonProblems() {
    }

    /** One or more fields of the body break a rule that bean validation cannot express on its own. */
    public static ApiProblem invalidRequest(List<InvalidField> errors) {
        return new ApiProblem(HttpStatus.BAD_REQUEST, ProblemTypes.INVALID_REQUEST,
                "The request is not valid", "One or more fields of the request are not valid.")
                .with("errors", List.copyOf(errors));
    }

    /** A query or path parameter is missing, malformed or out of range. */
    public static ApiProblem invalidParameter(String parameter, String detail) {
        return new ApiProblem(HttpStatus.BAD_REQUEST, ProblemTypes.INVALID_PARAMETER, "Invalid parameter", detail)
                .with("parameter", parameter);
    }
}
