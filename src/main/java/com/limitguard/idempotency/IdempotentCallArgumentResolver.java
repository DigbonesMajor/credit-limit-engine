package com.limitguard.idempotency;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.server.ResponseStatusException;

class IdempotentCallArgumentResolver implements HandlerMethodArgumentResolver {

    private static final int MAX_KEY_LENGTH = 255;

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.getParameterType() == IdempotentCall.class;
    }

    @Override
    public IdempotentCall resolveArgument(
            MethodParameter parameter,
            ModelAndViewContainer container,
            NativeWebRequest request,
            WebDataBinderFactory binderFactory) {
        String clientId = requiredHeader(request, "X-Client-Id");
        String key = requiredHeader(request, "Idempotency-Key");
        if (key.length() > MAX_KEY_LENGTH) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Idempotency-Key must not exceed " + MAX_KEY_LENGTH + " characters");
        }
        HttpServletRequest servletRequest = request.getNativeRequest(HttpServletRequest.class);
        return new IdempotentCall(
                clientId, key, servletRequest.getMethod() + " " + servletRequest.getRequestURI());
    }

    private static String requiredHeader(NativeWebRequest request, String name) {
        String value = request.getHeader(name);
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, name + " header is required");
        }
        return value;
    }
}
