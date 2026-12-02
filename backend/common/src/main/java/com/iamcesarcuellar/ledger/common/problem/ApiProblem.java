package com.iamcesarcuellar.ledger.common.problem;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * A failure the API reports to its caller as an RFC 9457 problem with a typed, documented identifier.
 * Messages are plain English for developers; interfaces translate them from the type.
 */
public class ApiProblem extends ErrorResponseException {

    private static final long serialVersionUID = 1L;

    private final String slug;

    public ApiProblem(HttpStatus status, String slug, String title, String detail) {
        super(status, problem(status, slug, title, detail), null);
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    /** Adds an extension member, such as the identifier of the resource a conflict is about. */
    public ApiProblem with(String member, Object value) {
        getBody().setProperty(member, value);
        return this;
    }

    /** Adds a header to the answer, such as how long to wait before trying again. */
    public ApiProblem header(String name, String value) {
        getHeaders().set(name, value);
        return this;
    }

    private static ProblemDetail problem(HttpStatus status, String slug, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(ProblemTypes.of(slug));
        problem.setTitle(title);
        return problem;
    }
}
