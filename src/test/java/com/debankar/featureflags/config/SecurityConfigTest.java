package com.debankar.featureflags.config;

import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecurityConfigTest {

    private SecurityConfig config;
    private OncePerRequestFilter filter;

    @BeforeEach
    void setUp() {
        config = new SecurityConfig();
        ReflectionTestUtils.setField(config, "adminApiKey", "admin-secret");
        ReflectionTestUtils.setField(config, "clientApiKey", "client-secret");
        filter = config.apiKeyFilter();
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private MockHttpServletResponse run(MockHttpServletRequest request, MockFilterChain chain)
            throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, chain);
        return response;
    }

    private static MockHttpServletRequest request(String method, String uri, String apiKey) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        if (apiKey != null) request.addHeader("X-API-Key", apiKey);
        return request;
    }

    private static boolean passedThrough(MockFilterChain chain) {
        return chain.getRequest() != null;
    }

    @Test
    void missingKeyOnAProtectedPathIsUnauthorized() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        MockHttpServletResponse response = run(request("POST", "/evaluate", null), chain);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_UNAUTHORIZED);
        assertThat(passedThrough(chain)).isFalse();
    }

    @Test
    void wrongKeyIsUnauthorized() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        MockHttpServletResponse response = run(request("POST", "/evaluate", "nope"), chain);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_UNAUTHORIZED);
        assertThat(passedThrough(chain)).isFalse();
    }

    @Test
    void adminKeyGrantsTheAdminRole() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        run(request("GET", "/admin/flags", "admin-secret"), chain);

        assertThat(passedThrough(chain)).isTrue();
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        assertThat(auth.getAuthorities()).extracting(Object::toString).containsExactly("ROLE_ADMIN");
    }

    @Test
    void clientKeyGrantsTheClientRole() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        run(request("POST", "/evaluate", "client-secret"), chain);

        assertThat(passedThrough(chain)).isTrue();
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        assertThat(auth.getAuthorities()).extracting(Object::toString).containsExactly("ROLE_CLIENT");
    }

    @Test
    void theStreamAcceptsTheKeyAsAQueryParameter() throws Exception {
        MockHttpServletRequest request = request("GET", "/stream", null);
        request.setParameter("api_key", "client-secret");
        MockFilterChain chain = new MockFilterChain();

        run(request, chain);

        assertThat(passedThrough(chain)).isTrue();
    }

    @Test
    void otherPathsDoNotAcceptTheKeyAsAQueryParameter() throws Exception {
        MockHttpServletRequest request = request("GET", "/admin/flags", null);
        request.setParameter("api_key", "admin-secret");
        MockFilterChain chain = new MockFilterChain();

        MockHttpServletResponse response = run(request, chain);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_UNAUTHORIZED);
        assertThat(passedThrough(chain)).isFalse();
    }

    @Test
    void publicPathsNeedNoKey() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        MockHttpServletResponse response = run(request("GET", "/actuator/health", null), chain);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(passedThrough(chain)).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void publicPathsStillRecogniseAValidAdminKey() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        run(request("GET", "/actuator/health", "admin-secret"), chain);

        assertThat(passedThrough(chain)).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
    }

    @Test
    void keysAreComparedExactly() {
        assertThat(SecurityConfig.keysMatch("abc", "abc")).isTrue();
        assertThat(SecurityConfig.keysMatch("abc", "abd")).isFalse();
        assertThat(SecurityConfig.keysMatch("abc", "abcd")).isFalse();
        assertThat(SecurityConfig.keysMatch(null, "abc")).isFalse();
        assertThat(SecurityConfig.keysMatch("abc", null)).isFalse();
    }

    @Test
    void defaultKeysOnlyWarnByDefault() {
        ReflectionTestUtils.setField(config, "adminApiKey", SecurityConfig.DEFAULT_ADMIN_KEY);

        assertThatCode(() -> config.checkForDefaultKeys()).doesNotThrowAnyException();
    }

    @Test
    void defaultKeysRefuseToStartWhenConfiguredToFail() {
        ReflectionTestUtils.setField(config, "adminApiKey", SecurityConfig.DEFAULT_ADMIN_KEY);
        ReflectionTestUtils.setField(config, "failOnDefaultKeys", true);

        assertThatThrownBy(() -> config.checkForDefaultKeys())
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void customKeysNeverFail() {
        ReflectionTestUtils.setField(config, "failOnDefaultKeys", true);

        assertThatCode(() -> config.checkForDefaultKeys()).doesNotThrowAnyException();
    }
}
