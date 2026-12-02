package com.iamcesarcuellar.ledger.identity.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.function.Supplier;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

/**
 * Takes the CSRF token from the X-XSRF-TOKEN header only, never from a request parameter (ADR 159). A form of another
 * site can send a parameter, and a sibling site that planted a cookie of its own could then pair the two; it can never
 * set a header on a request to this origin. As the handler for single-page applications did, it loads the token on every
 * request, so the cookie is written whenever it is missing.
 */
public final class HeaderOnlyCsrfTokenRequestHandler extends CsrfTokenRequestAttributeHandler {

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, Supplier<CsrfToken> csrfToken) {
        super.handle(request, response, csrfToken);
        var _ = csrfToken.get();
    }

    @Override
    public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken csrfToken) {
        return request.getHeader(csrfToken.getHeaderName());
    }
}
