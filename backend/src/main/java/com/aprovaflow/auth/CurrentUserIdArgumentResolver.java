package com.aprovaflow.auth;

import com.aprovaflow.common.exception.UnauthorizedException;
import java.util.UUID;
import org.springframework.core.MethodParameter;
import org.springframework.lang.NonNull;
import org.springframework.lang.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

public class CurrentUserIdArgumentResolver implements HandlerMethodArgumentResolver {

    private static final String INVALID_SESSION = "Sessão inválida ou expirada.";

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        if (!parameter.hasParameterAnnotation(CurrentUserId.class)) {
            return false;
        }
        if (!UUID.class.equals(parameter.getParameterType())) {
            throw new IllegalStateException(
                    "@CurrentUserId deve anotar apenas parâmetros do tipo java.util.UUID, encontrado: "
                            + parameter.getParameterType().getName());
        }
        return true;
    }

    @Override
    public UUID resolveArgument(
            @NonNull MethodParameter parameter,
            @Nullable ModelAndViewContainer mavContainer,
            @NonNull NativeWebRequest webRequest,
            @Nullable WebDataBinderFactory binderFactory) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return resolveOptionalUserId(authentication)
                .orElseThrow(() -> new UnauthorizedException(INVALID_SESSION));
    }

    public static java.util.Optional<UUID> resolveOptionalUserId(@Nullable Authentication authentication) {
        Jwt jwt = extractJwt(authentication);
        if (jwt == null || jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            return java.util.Optional.empty();
        }
        try {
            return java.util.Optional.of(UUID.fromString(jwt.getSubject().trim()));
        } catch (IllegalArgumentException ex) {
            return java.util.Optional.empty();
        }
    }

    @Nullable
    private static Jwt extractJwt(@Nullable Authentication authentication) {
        if (authentication instanceof JwtAuthenticationToken jwtAuthenticationToken) {
            return jwtAuthenticationToken.getToken();
        }
        if (authentication != null && authentication.getPrincipal() instanceof Jwt jwt) {
            return jwt;
        }
        return null;
    }
}
