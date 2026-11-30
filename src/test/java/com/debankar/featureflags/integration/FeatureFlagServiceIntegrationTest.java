package com.debankar.featureflags.integration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end tests against real Postgres and Redis (Testcontainers).
 * Skipped automatically when Docker is not available.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@SuppressWarnings({"rawtypes", "unchecked"})
class FeatureFlagServiceIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine");

    @Container
    @ServiceConnection(name = "redis")
    static final GenericContainer<?> REDIS =
            new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    private static final String ADMIN_KEY = "dev-admin-key";
    private static final String CLIENT_KEY = "dev-client-key";

    @Autowired
    private TestRestTemplate rest;

    // ── helpers ────────────────────────────────────────────────────────────

    private static String uniqueKey(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private static HttpHeaders headers(String apiKey) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (apiKey != null) headers.set("X-API-Key", apiKey);
        return headers;
    }

    private static Map<String, Object> flag(String key, boolean enabled, int rollout,
                                            List<Map<String, Object>> rules,
                                            List<Map<String, Object>> variants) {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("key", key);
        body.put("name", key);
        body.put("enabled", enabled);
        body.put("rolloutPercentage", rollout);
        if (rules != null) body.put("targetingRules", rules);
        if (variants != null) body.put("variants", variants);
        return body;
    }

    private ResponseEntity<Map> send(HttpMethod method, String path, String apiKey, Object body) {
        return rest.exchange(path, method, new HttpEntity<>(body, headers(apiKey)), Map.class);
    }

    private Map evaluate(String flagKey, String userId, Map<String, Object> attributes) {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("flagKey", flagKey);
        body.put("userId", userId);
        if (attributes != null) body.put("attributes", attributes);
        return send(HttpMethod.POST, "/evaluate", CLIENT_KEY, body).getBody();
    }

    private void createFlag(Map<String, Object> flag) {
        assertThat(send(HttpMethod.POST, "/admin/flags", ADMIN_KEY, flag).getStatusCode())
                .isEqualTo(HttpStatus.CREATED);
    }

    // ── tests ──────────────────────────────────────────────────────────────

    @Test
    void createEvaluateAndKillswitchEndToEnd() {
        String key = uniqueKey("checkout");
        createFlag(flag(key, true, 100, List.of(), List.of()));

        Map enabled = evaluate(key, "user-1", null);
        assertThat(enabled).containsEntry("enabled", true).containsEntry("reason", "ROLLOUT");

        ResponseEntity<Map> update = send(HttpMethod.PUT, "/admin/flags/" + key, ADMIN_KEY,
                flag(key, false, 100, List.of(), List.of()));
        assertThat(update.getStatusCode()).isEqualTo(HttpStatus.OK);

        Map disabled = evaluate(key, "user-1", null);
        assertThat(disabled).containsEntry("enabled", false).containsEntry("reason", "DISABLED");
    }

    @Test
    void partialRolloutSplitsVariantsEvenly() {
        String key = uniqueKey("experiment");
        createFlag(flag(key, true, 50, List.of(), List.of(
                Map.of("name", "A", "weight", 50),
                Map.of("name", "B", "weight", 50))));

        int enrolled = 0;
        int a = 0;
        int b = 0;
        for (int batch = 0; batch < 6; batch++) {
            List<Map<String, Object>> requests = new ArrayList<>();
            for (int i = 0; i < 100; i++) {
                requests.add(Map.of("flagKey", key, "userId", "user-" + (batch * 100 + i)));
            }
            ResponseEntity<List> response = rest.exchange("/evaluate/batch", HttpMethod.POST,
                    new HttpEntity<>(requests, headers(CLIENT_KEY)), List.class);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);

            for (Object item : response.getBody()) {
                Map result = (Map) item;
                if (Boolean.TRUE.equals(result.get("enabled"))) {
                    enrolled++;
                    if ("A".equals(result.get("variant"))) a++;
                    if ("B".equals(result.get("variant"))) b++;
                }
            }
        }

        assertThat(enrolled).isBetween(240, 360);
        assertThat(a + b).isEqualTo(enrolled);
        assertThat((double) a / enrolled).isBetween(0.35, 0.65);
        assertThat((double) b / enrolled).isBetween(0.35, 0.65);
    }

    @Test
    void invalidTargetingRuleIsRejectedAndNothingIsStored() {
        String key = uniqueKey("bad-rule");
        Map<String, Object> rule = Map.of("attribute", "plan", "operator", "EQUAL", "value", "pro");

        ResponseEntity<Map> created = send(HttpMethod.POST, "/admin/flags", ADMIN_KEY,
                flag(key, true, 10, List.of(rule), null));

        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(send(HttpMethod.GET, "/admin/flags/" + key, ADMIN_KEY, null).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void targetingRuleOverridesTheRollout() {
        String key = uniqueKey("targeted");
        createFlag(flag(key, true, 0, List.of(
                Map.of("attribute", "plan", "operator", "EQUALS", "value", "enterprise")), null));

        Map targeted = evaluate(key, "user-1", Map.of("plan", "enterprise"));
        Map other = evaluate(key, "user-2", Map.of("plan", "free"));

        assertThat(targeted).containsEntry("enabled", true).containsEntry("reason", "TARGETED");
        assertThat(other).containsEntry("enabled", false).containsEntry("reason", "DEFAULT");
    }

    @Test
    void deletedFlagReturns404OnEvaluation() {
        String key = uniqueKey("to-delete");
        createFlag(flag(key, true, 100, List.of(), List.of()));
        assertThat(evaluate(key, "user-1", null)).containsEntry("enabled", true);

        ResponseEntity<Void> deleted = rest.exchange("/admin/flags/" + key, HttpMethod.DELETE,
                new HttpEntity<>(headers(ADMIN_KEY)), Void.class);
        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<Map> after = send(HttpMethod.POST, "/evaluate", CLIENT_KEY,
                Map.of("flagKey", key, "userId", "user-1"));
        assertThat(after.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void anEmptyCacheIsRepopulatedFromPostgres() throws Exception {
        String key = uniqueKey("cache");
        createFlag(flag(key, true, 100, List.of(), List.of()));
        assertThat(evaluate(key, "user-1", null)).containsEntry("enabled", true);

        REDIS.execInContainer("redis-cli", "FLUSHALL");

        assertThat(evaluate(key, "user-1", null)).containsEntry("enabled", true);
    }

    @Test
    void keyCannotBeChangedThroughAnUpdate() {
        String key = uniqueKey("immutable");
        createFlag(flag(key, true, 100, List.of(), List.of()));

        ResponseEntity<Map> rename = send(HttpMethod.PUT, "/admin/flags/" + key, ADMIN_KEY,
                flag(uniqueKey("other"), true, 100, List.of(), List.of()));

        assertThat(rename.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void batchLargerThanTheLimitIsRejected() {
        List<Map<String, Object>> requests = new ArrayList<>();
        for (int i = 0; i < 101; i++) {
            requests.add(Map.of("flagKey", "any-flag", "userId", "user-" + i));
        }

        ResponseEntity<Map> response = rest.exchange("/evaluate/batch", HttpMethod.POST,
                new HttpEntity<>(requests, headers(CLIENT_KEY)), Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void apiKeysAreEnforced() {
        assertThat(send(HttpMethod.POST, "/evaluate", null,
                Map.of("flagKey", "x", "userId", "u")).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);

        assertThat(send(HttpMethod.POST, "/evaluate", "wrong-key",
                Map.of("flagKey", "x", "userId", "u")).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);

        assertThat(rest.exchange("/admin/flags", HttpMethod.GET,
                new HttpEntity<>(headers(CLIENT_KEY)), String.class).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }
}
