package com.debankar.featureflags.cache;

import com.debankar.featureflags.analytics.MetricsService;
import com.debankar.featureflags.domain.Flag;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Optional;

/**
 * Redis-backed flag cache.
 *
 * <p>Redis is an optimisation, never a dependency for correctness: every Redis
 * failure is logged, counted and treated as a cache miss (reads) or a no-op
 * (writes), so Postgres stays the source of truth and the service keeps
 * serving when Redis is unavailable.
 */
@Service
public class FlagCacheService {

    private static final Logger log = LoggerFactory.getLogger(FlagCacheService.class);

    private static final String KEY_PREFIX = "flag:";
    static final long DEFAULT_TTL_SECONDS = 3600;

    private final RedisTemplate<String, String> redisTemplate;
    private final ObjectMapper objectMapper;
    private final MetricsService metricsService;
    private final Duration ttl;

    public FlagCacheService(RedisTemplate<String, String> redisTemplate,
                            MetricsService metricsService) {
        this(redisTemplate, metricsService, Duration.ofSeconds(DEFAULT_TTL_SECONDS));
    }

    @Autowired
    public FlagCacheService(
            RedisTemplate<String, String> redisTemplate,
            @Lazy MetricsService metricsService,
            @Value("${feature-flags.cache.ttl-seconds:3600}") long ttlSeconds) {
        this(redisTemplate, metricsService,
                Duration.ofSeconds(ttlSeconds > 0 ? ttlSeconds : DEFAULT_TTL_SECONDS));
    }

    FlagCacheService(RedisTemplate<String, String> redisTemplate,
                     MetricsService metricsService,
                     Duration ttl) {
        this.redisTemplate = redisTemplate;
        this.metricsService = metricsService;
        this.ttl = ttl;
        this.objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    public Optional<Flag> getFlag(String flagKey) {
        String json;
        try {
            json = redisTemplate.opsForValue().get(KEY_PREFIX + flagKey);
        } catch (DataAccessException e) {
            log.warn("Redis read failed for flag '{}', treating as a miss: {}",
                    flagKey, e.getMessage());
            metricsService.recordCacheError();
            return Optional.empty();
        }

        if (json == null) {
            log.debug("Cache miss for flag: {}", flagKey);
            metricsService.recordCacheMiss();
            return Optional.empty();
        }

        metricsService.recordCacheHit();
        try {
            return Optional.of(objectMapper.readValue(json, Flag.class));
        } catch (JsonProcessingException e) {
            log.error("Failed to deserialize flag '{}': {}", flagKey, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Unconditional write, used after an admin change so the new value wins.
     * If the write fails, the key is evicted so an old value cannot linger.
     */
    public void putFlag(Flag flag) {
        String json = serialize(flag);
        if (json == null) return;

        try {
            redisTemplate.opsForValue().set(KEY_PREFIX + flag.getKey(), json, ttl);
            log.debug("Cached flag: {}", flag.getKey());
        } catch (DataAccessException e) {
            log.warn("Redis write failed for flag '{}': {}", flag.getKey(), e.getMessage());
            metricsService.recordCacheError();
            evictQuietly(flag.getKey());
        }
    }

    /**
     * Write only if the key is absent. Used when repopulating after a miss so a
     * slow reader can never overwrite a newer value written by an admin update.
     */
    public void putFlagIfAbsent(Flag flag) {
        String json = serialize(flag);
        if (json == null) return;

        try {
            redisTemplate.opsForValue().setIfAbsent(KEY_PREFIX + flag.getKey(), json, ttl);
        } catch (DataAccessException e) {
            log.warn("Redis write failed for flag '{}': {}", flag.getKey(), e.getMessage());
            metricsService.recordCacheError();
        }
    }

    public void invalidateFlag(String flagKey) {
        try {
            redisTemplate.delete(KEY_PREFIX + flagKey);
            log.debug("Invalidated cache for flag: {}", flagKey);
        } catch (DataAccessException e) {
            log.warn("Redis invalidate failed for flag '{}': {}", flagKey, e.getMessage());
            metricsService.recordCacheError();
        }
    }

    private String serialize(Flag flag) {
        try {
            return objectMapper.writeValueAsString(flag);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize flag '{}' for cache: {}",
                    flag.getKey(), e.getMessage());
            return null;
        }
    }

    private void evictQuietly(String flagKey) {
        try {
            redisTemplate.delete(KEY_PREFIX + flagKey);
        } catch (DataAccessException ignored) {
            // Redis is unreachable: reads fail over to Postgres anyway.
        }
    }
}
