package com.aprovaflow.ratelimit;

import com.aprovaflow.auth.CurrentUserIdArgumentResolver;
import com.aprovaflow.config.ProblemResponseWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

public class RateLimitFilter extends OncePerRequestFilter {

    private final RateLimitService rateLimitService;
    private final ClientIpResolver clientIpResolver;
    private final RateLimitProperties properties;
    private final ProblemResponseWriter problemResponseWriter;
    private final List<RateLimitPolicy> policies;

    public RateLimitFilter(
            RateLimitService rateLimitService,
            ClientIpResolver clientIpResolver,
            RateLimitProperties properties,
            ProblemResponseWriter problemResponseWriter) {
        this.rateLimitService = rateLimitService;
        this.clientIpResolver = clientIpResolver;
        this.properties = properties;
        this.problemResponseWriter = problemResponseWriter;

        PathPatternRequestMatcher.Builder path = PathPatternRequestMatcher.withDefaults();
        this.policies = List.of(
                new RateLimitPolicy(
                        path.matcher(HttpMethod.POST, "/api/v1/auth/login"),
                        "auth-login",
                        properties.authLogin(),
                        KeyStrategy.IP),
                new RateLimitPolicy(
                        path.matcher(HttpMethod.POST, "/api/v1/auth/google"),
                        "auth-login",
                        properties.authLogin(),
                        KeyStrategy.IP),
                new RateLimitPolicy(
                        path.matcher(HttpMethod.POST, "/api/v1/auth/verify-email"),
                        "auth-login",
                        properties.authLogin(),
                        KeyStrategy.IP),
                new RateLimitPolicy(
                        path.matcher(HttpMethod.POST, "/api/v1/auth/reset-password"),
                        "auth-login",
                        properties.authLogin(),
                        KeyStrategy.IP),
                new RateLimitPolicy(
                        path.matcher(HttpMethod.POST, "/api/v1/auth/register"),
                        "auth-sensitive-write",
                        properties.authSensitiveWrite(),
                        KeyStrategy.IP),
                new RateLimitPolicy(
                        path.matcher(HttpMethod.POST, "/api/v1/auth/forgot-password"),
                        "auth-sensitive-write",
                        properties.authSensitiveWrite(),
                        KeyStrategy.IP),
                new RateLimitPolicy(
                        path.matcher(HttpMethod.POST, "/api/v1/auth/resend-verification"),
                        "auth-sensitive-write",
                        properties.authSensitiveWrite(),
                        KeyStrategy.AUTHENTICATED_USER_OR_IP),
                new RateLimitPolicy(
                        path.matcher(HttpMethod.POST, "/api/v1/support/tickets"),
                        "support-ticket",
                        properties.authSensitiveWrite(),
                        KeyStrategy.AUTHENTICATED_USER_OR_IP),
                new RateLimitPolicy(
                        path.matcher(HttpMethod.POST, "/api/v1/billing/webhooks/stripe"),
                        "billing-webhook",
                        properties.billingWebhook(),
                        KeyStrategy.IP),
                new RateLimitPolicy(
                        path.matcher(HttpMethod.POST, "/api/v1/billing/checkout"),
                        "billing-checkout",
                        properties.billingCheckout(),
                        KeyStrategy.AUTHENTICATED_USER_OR_IP),
                new RateLimitPolicy(
                        path.matcher(HttpMethod.POST, "/api/v1/billing/portal"),
                        "billing-checkout",
                        properties.billingCheckout(),
                        KeyStrategy.AUTHENTICATED_USER_OR_IP),
                new RateLimitPolicy(
                        path.matcher(HttpMethod.POST, "/api/v1/plans/ai-extract"),
                        "ai",
                        properties.ai(),
                        KeyStrategy.AUTHENTICATED_USER_OR_IP),
                new RateLimitPolicy(
                        path.matcher("/api/v1/ai/**"),
                        "ai",
                        properties.ai(),
                        KeyStrategy.AUTHENTICATED_USER_OR_IP));
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !properties.enabled();
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        RateLimitPolicy matchedPolicy = findMatchingPolicy(request);
        if (matchedPolicy == null) {
            filterChain.doFilter(request, response);
            return;
        }

        String key = resolveKey(request, matchedPolicy.keyStrategy());
        RateLimitDecision decision =
                rateLimitService.tryConsume(matchedPolicy.bucketName(), key, matchedPolicy.rule());

        if (!decision.allowed()) {
            String detail = "Limite de requisições atingido. Aguarde "
                    + decision.retryAfterSeconds()
                    + "s e tente novamente.";
            problemResponseWriter.write(
                    request,
                    response,
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Muitas requisições",
                    detail,
                    Map.of(
                            HttpHeaders.RETRY_AFTER, Long.toString(decision.retryAfterSeconds()),
                            "X-RateLimit-Remaining", "0"));
            return;
        }

        filterChain.doFilter(request, response);
    }

    private RateLimitPolicy findMatchingPolicy(HttpServletRequest request) {
        for (RateLimitPolicy policy : policies) {
            if (policy.matcher().matches(request)) {
                return policy;
            }
        }
        return null;
    }

    private String resolveKey(HttpServletRequest request, KeyStrategy strategy) {
        if (strategy == KeyStrategy.AUTHENTICATED_USER_OR_IP) {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            Optional<UUID> userId = CurrentUserIdArgumentResolver.resolveOptionalUserId(authentication);
            if (userId.isPresent()) {
                return "user:" + userId.get();
            }
        }
        return "ip:" + clientIpResolver.resolve(request);
    }

    private enum KeyStrategy {
        IP,
        AUTHENTICATED_USER_OR_IP
    }

    private record RateLimitPolicy(
            RequestMatcher matcher,
            String bucketName,
            RateLimitRule rule,
            KeyStrategy keyStrategy) {}
}
