package com.aprovaflow.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aprovaflow.common.exception.ResourceNotFoundException;
import com.aprovaflow.common.exception.UnauthorizedException;
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.context.request.ServletWebRequest;

@Tag("unit")
class CurrentUserIdArgumentResolverTest {

    private final CurrentUserIdArgumentResolver resolver = new CurrentUserIdArgumentResolver();

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void extractsUserIdStrictlyFromJwtSubjectIgnoringSpoofedQueryAndHeaders() throws Exception {
        UUID realUserId = UUID.randomUUID();
        UUID spoofedUserId = UUID.randomUUID();
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "HS256")
                .subject(realUserId.toString())
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("userId", spoofedUserId.toString());
        request.addHeader("X-User-Id", spoofedUserId.toString());

        MethodParameter parameter = parameterOf("validEndpoint", UUID.class);
        assertThat(resolver.supportsParameter(parameter)).isTrue();

        Object resolved = resolver.resolveArgument(parameter, null, new ServletWebRequest(request), null);
        assertThat(resolved).isEqualTo(realUserId);
    }

    @Test
    void rejectsMissingNonJwtOrMalformedSubjectAuthenticationWith401() throws Exception {
        MethodParameter parameter = parameterOf("validEndpoint", UUID.class);
        ServletWebRequest webRequest = new ServletWebRequest(new MockHttpServletRequest());

        // Sem autenticação
        assertThatThrownBy(() -> resolver.resolveArgument(parameter, null, webRequest, null))
                .isInstanceOf(UnauthorizedException.class);

        // Principal que não é JWT
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken("user", "n/a"));
        assertThatThrownBy(() -> resolver.resolveArgument(parameter, null, webRequest, null))
                .isInstanceOf(UnauthorizedException.class);

        // Subject não é UUID válido
        Jwt malformedSubJwt = Jwt.withTokenValue("token")
                .header("alg", "HS256")
                .subject("not-a-uuid")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(malformedSubJwt));
        assertThatThrownBy(() -> resolver.resolveArgument(parameter, null, webRequest, null))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void failsFastIfCurrentUserIdAnnotatesNonUuidParameter() throws Exception {
        MethodParameter invalidParameter = parameterOf("misconfiguredEndpoint", String.class);

        assertThatThrownBy(() -> resolver.supportsParameter(invalidParameter))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void userOwnedResourcesReturnsOwnedValueOrThrows404AntiEnumeration() {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();

        assertThat(UserOwnedResources.requireOwned(Optional.of("edital-a"), "Edital não encontrado."))
                .isEqualTo("edital-a");

        assertThatThrownBy(() -> UserOwnedResources.requireOwned(Optional.empty(), "Edital não encontrado."))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Edital não encontrado.");

        UserOwnedResources.requireOwnership(userA, userA, "Recurso não encontrado.");

        assertThatThrownBy(() -> UserOwnedResources.requireOwnership(userB, userA, "Recurso não encontrado."))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Recurso não encontrado.");
    }

    private static MethodParameter parameterOf(String methodName, Class<?> paramType) throws Exception {
        Method method = SampleController.class.getDeclaredMethod(methodName, paramType);
        return new MethodParameter(method, 0);
    }

    @SuppressWarnings("unused")
    private static class SampleController {
        void validEndpoint(@CurrentUserId UUID userId) {}

        void misconfiguredEndpoint(@CurrentUserId String userId) {}
    }
}
