package com.iamcesarcuellar.ledger.common.idempotency;

import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/** Resolves {@link IdempotencyKey} parameters from the header, refusing a malformed key and a missing required one. */
final class IdempotencyKeyArgumentResolver implements HandlerMethodArgumentResolver {

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return IdempotencyKey.class.equals(parameter.getParameterType());
    }

    @Override
    public IdempotencyKey resolveArgument(
            MethodParameter parameter,
            ModelAndViewContainer mavContainer,
            NativeWebRequest webRequest,
            WebDataBinderFactory binderFactory) {
        String header = webRequest.getHeader(IdempotencyKey.HEADER);
        if (header == null || header.isBlank()) {
            if (parameter.hasParameterAnnotation(IdempotencyKey.Required.class)) {
                throw IdempotencyProblems.keyRequired();
            }
            return IdempotencyKey.NONE;
        }
        return IdempotencyKey.parse(header);
    }
}
