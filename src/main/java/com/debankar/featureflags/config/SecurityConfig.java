package com.debankar.featureflags.config;

import jakarta.annotation.PostConstruct;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Value("${feature-flags.admin-api-key}")
    private String adminApiKey;

    @Value("${feature-flags.client-api-key}")
    private String clientApiKey;

    @Value("${feature-flags.fail-on-default-keys:false}")
    private boolean failOnDefaultKeys;

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    static final String DEFAULT_ADMIN_KEY = "dev-admin-key";
    static final String DEFAULT_CLIENT_KEY = "dev-client-key";

    /**
     * The built-in development keys are public knowledge. Warn loudly, and refuse
     * to start when feature-flags.fail-on-default-keys=true (set it in production).
     */
    @PostConstruct
    void checkForDefaultKeys() {
        boolean defaults = DEFAULT_ADMIN_KEY.equals(adminApiKey)
                || DEFAULT_CLIENT_KEY.equals(clientApiKey);
        if (!defaults) return;

        if (failOnDefaultKeys) {
            throw new IllegalStateException(
                    "Default API keys are configured. Set ADMIN_API_KEY and CLIENT_API_KEY.");
        }
        log.warn("Default development API keys are in use. "
                + "Set ADMIN_API_KEY and CLIENT_API_KEY before exposing this service.");
    }

    /** Constant-time comparison so response timing does not reveal key prefixes. */
    static boolean keysMatch(String provided, String expected) {
        if (provided == null || expected == null) return false;
        return MessageDigest.isEqual(
                provided.getBytes(StandardCharsets.UTF_8),
                expected.getBytes(StandardCharsets.UTF_8));
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http)
            throws Exception {

        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(
                        apiKeyFilter(),
                        UsernamePasswordAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/actuator/health",
                                "/actuator/prometheus",
                                "/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/error"
                        ).permitAll()
                        .requestMatchers("/admin/**")
                        .hasRole("ADMIN")
                        .requestMatchers("/evaluate/**", "/stream/**")
                        .hasAnyRole("ADMIN", "CLIENT")
                        .anyRequest().authenticated()
                );

        return http.build();
    }

    @Bean
    public OncePerRequestFilter apiKeyFilter() {
        return new OncePerRequestFilter() {

            @Override
            protected void doFilterInternal(HttpServletRequest request,
                                            HttpServletResponse response,
                                            FilterChain filterChain)
                    throws ServletException, IOException {

                String path   = request.getRequestURI();
                String apiKey = request.getHeader("X-API-Key");

                // Browsers' EventSource cannot send custom headers, so the stream
                // (and only the stream) also accepts the key as a query parameter.
                if (apiKey == null && path.startsWith("/stream")) {
                    apiKey = request.getParameter("api_key");
                }

                // Public paths — no key required, but a valid key is still honoured
                // so that, for example, health details can be shown to admins.
                if (isPublicPath(path)) {
                    authenticateIfValid(apiKey);
                    filterChain.doFilter(request, response);
                    return;
                }

                if (apiKey == null) {
                    sendUnauthorized(response,
                            "Missing X-API-Key header");
                    return;
                }

                if (authenticateIfValid(apiKey)) {
                    filterChain.doFilter(request, response);
                    return;
                }

                sendUnauthorized(response, "Invalid API key");
            }

            /** Admin key grants ROLE_ADMIN, client key grants ROLE_CLIENT. */
            private boolean authenticateIfValid(String apiKey) {
                if (apiKey == null) return false;

                if (keysMatch(apiKey, adminApiKey)) {
                    setAuthentication("admin",
                            List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
                    return true;
                }
                if (keysMatch(apiKey, clientApiKey)) {
                    setAuthentication("client",
                            List.of(new SimpleGrantedAuthority("ROLE_CLIENT")));
                    return true;
                }
                return false;
            }

            private boolean isPublicPath(String path) {
                return path.startsWith("/actuator/health")
                        || path.startsWith("/actuator/prometheus")
                        || path.startsWith("/api-docs")
                        || path.startsWith("/swagger-ui")
                        || path.equals("/error");
            }

            private void setAuthentication(
                    String principal,
                    List<SimpleGrantedAuthority> authorities) {

                UsernamePasswordAuthenticationToken auth =
                        new UsernamePasswordAuthenticationToken(
                                principal, null, authorities);
                SecurityContextHolder.getContext()
                        .setAuthentication(auth);
            }

            private void sendUnauthorized(HttpServletResponse response,
                                          String message)
                    throws IOException {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType("application/json");
                response.getWriter().write(
                        "{\"error\": \"" + message + "\"}");
            }
        };
    }
}