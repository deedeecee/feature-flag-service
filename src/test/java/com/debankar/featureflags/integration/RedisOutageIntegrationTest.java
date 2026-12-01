package com.debankar.featureflags.integration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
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

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Redis is an optimisation, not a dependency: when it disappears the service
 * must keep evaluating and accepting admin changes using Postgres alone.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@SuppressWarnings({"rawtypes", "unchecked"})
class RedisOutageIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine");

    @Container
    @ServiceConnection(name = "redis")
    static final GenericContainer<?> REDIS =
            new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @Autowired
    private TestRestTemplate rest;

    private static HttpHeaders headers(String apiKey) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-API-Key", apiKey);
        return headers;
    }

    private ResponseEntity<Map> send(HttpMethod method, String path, String apiKey, Object body) {
        return rest.exchange(path, method, new HttpEntity<>(body, headers(apiKey)), Map.class);
    }

    private static Map<String, Object> flag(String key, boolean enabled) {
        return Map.of("key", key, "name", key, "enabled", enabled,
                "rolloutPercentage", 100, "targetingRules", List.of(), "variants", List.of());
    }

    @Test
    @Timeout(120)
    void evaluationAndAdminWritesKeepWorkingWhenRedisIsDown() {
        String key = "outage-flag";
        assertThat(send(HttpMethod.POST, "/admin/flags", "dev-admin-key", flag(key, true))
                .getStatusCode()).isEqualTo(HttpStatus.CREATED);

        REDIS.stop();

        // Read path: cache failure is treated as a miss, Postgres answers.
        ResponseEntity<Map> evaluated = send(HttpMethod.POST, "/evaluate", "dev-client-key",
                Map.of("flagKey", key, "userId", "user-1"));
        assertThat(evaluated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(evaluated.getBody()).containsEntry("enabled", true);

        // Write path: the change is stored even though the cache and publish fail.
        ResponseEntity<Map> updated = send(HttpMethod.PUT, "/admin/flags/" + key,
                "dev-admin-key", flag(key, false));
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);

        // The killswitch is honoured from the source of truth.
        ResponseEntity<Map> after = send(HttpMethod.POST, "/evaluate", "dev-client-key",
                Map.of("flagKey", key, "userId", "user-1"));
        assertThat(after.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(after.getBody()).containsEntry("enabled", false).containsEntry("reason", "DISABLED");
    }
}
