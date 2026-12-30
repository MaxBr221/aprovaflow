package com.aprovaflow.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableConfigurationProperties(CorsProperties.class)
public class SecurityConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(CorsProperties corsProperties) {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(corsProperties.allowedOrigins());
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of(
                HttpHeaders.AUTHORIZATION,
                HttpHeaders.CONTENT_TYPE,
                HttpHeaders.ACCEPT,
                "X-Requested-With"));
        configuration.setExposedHeaders(List.of(HttpHeaders.WWW_AUTHENTICATE, HttpHeaders.LOCATION));
        configuration.setAllowCredentials(false);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtDecoder jwtDecoder,
            ObjectMapper objectMapper,
            Clock clock,
            @Value("${springdoc.api-docs.enabled:false}") boolean openApiEnabled) throws Exception {
        RequestMatcher publicEndpoints = buildPublicRequestMatcher(openApiEnabled);

        DefaultBearerTokenResolver defaultBearerResolver = new DefaultBearerTokenResolver();
        BearerTokenResolver bearerTokenResolver =
                request -> publicEndpoints.matches(request) ? null : defaultBearerResolver.resolve(request);

        AuthenticationEntryPoint entryPoint = (request, response, authException) ->
                writeProblem(
                        request,
                        response,
                        objectMapper,
                        clock,
                        HttpStatus.UNAUTHORIZED,
                        "Não autorizado",
                        "Autenticação obrigatória ou token inválido.",
                        true);

        AccessDeniedHandler accessDeniedHandler = (request, response, accessDeniedException) ->
                writeProblem(
                        request,
                        response,
                        objectMapper,
                        clock,
                        HttpStatus.FORBIDDEN,
                        "Acesso negado",
                        "Você não tem permissão para acessar este recurso.",
                        false);

        return http
                .cors(Customizer.withDefaults())
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(publicEndpoints).permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .bearerTokenResolver(bearerTokenResolver)
                        .jwt(jwt -> jwt.decoder(jwtDecoder))
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .build();
    }

    private RequestMatcher buildPublicRequestMatcher(boolean openApiEnabled) {
        PathPatternRequestMatcher.Builder path = PathPatternRequestMatcher.withDefaults();
        List<RequestMatcher> matchers = new ArrayList<>();
        matchers.add(path.matcher(HttpMethod.GET, "/actuator/health"));
        matchers.add(path.matcher(HttpMethod.GET, "/actuator/health/**"));
        matchers.add(path.matcher(HttpMethod.POST, "/api/v1/auth/register"));
        matchers.add(path.matcher(HttpMethod.POST, "/api/v1/auth/login"));
        matchers.add(path.matcher(HttpMethod.POST, "/api/v1/auth/google"));
        matchers.add(path.matcher(HttpMethod.POST, "/api/v1/billing/webhooks/stripe"));

        if (openApiEnabled) {
            matchers.add(path.matcher(HttpMethod.GET, "/v3/api-docs"));
            matchers.add(path.matcher(HttpMethod.GET, "/v3/api-docs/**"));
            matchers.add(path.matcher(HttpMethod.GET, "/swagger-ui/**"));
            matchers.add(path.matcher(HttpMethod.GET, "/swagger-ui.html"));
        }

        return new OrRequestMatcher(matchers);
    }

    private void writeProblem(
            HttpServletRequest request,
            HttpServletResponse response,
            ObjectMapper objectMapper,
            Clock clock,
            HttpStatus status,
            String title,
            String detail,
            boolean includeBearerChallenge) throws IOException {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("timestamp", clock.instant());

        response.setStatus(status.value());
        if (includeBearerChallenge) {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        }
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), problem);
    }
}
