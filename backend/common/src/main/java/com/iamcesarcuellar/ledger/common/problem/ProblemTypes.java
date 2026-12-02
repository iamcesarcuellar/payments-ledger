package com.iamcesarcuellar.ledger.common.problem;

import java.net.URI;

/**
 * Problem type identifiers (RFC 9457). Each type is an absolute URI that points to its entry in the
 * problem catalogue of the API documentation; clients compare the whole URI, or the fragment after '#'.
 */
public final class ProblemTypes {

    public static final String BASE =
            "https://github.com/iamcesarcuellar/payments-ledger/blob/main/docs/api/problems.md#";

    public static final String INVALID_REQUEST = "invalid-request";
    public static final String MALFORMED_REQUEST = "malformed-request";
    public static final String INVALID_PARAMETER = "invalid-parameter";
    public static final String INTERNAL_ERROR = "internal-error";
    public static final String TOO_MANY_REQUESTS = "too-many-requests";
    public static final String REQUEST_TOO_LARGE = "request-too-large";

    private ProblemTypes() {}

    public static URI of(String slug) {
        return URI.create(BASE + slug);
    }
}
