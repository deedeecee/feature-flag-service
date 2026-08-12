package com.debankar.featureflags.cache;

import com.debankar.featureflags.analytics.MetricsService;
import com.debankar.featureflags.domain.Flag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FlagCacheServiceTest {

    @Mock private RedisTemplate<String, String> redisTemplate;
    @Mock private ValueOperations<String, String> valueOperations;
    @Mock private MetricsService metricsService;

    private FlagCacheService cacheService;

    @BeforeEach
    void setUp() {
        cacheService = new FlagCacheService(redisTemplate, metricsService);
    }

    @Test
    void getFlagReturnsEmptyAndRecordsMissWhenNotCached() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("flag:checkout-v2")).thenReturn(null);

        Optional<Flag> result = cacheService.getFlag("checkout-v2");

        assertThat(result).isEmpty();
        verify(metricsService).recordCacheMiss();
        verify(metricsService, never()).recordCacheHit();
    }

    @Test
    void getFlagDeserializesAndRecordsHitWhenCached() {
        String json = """
                {"key":"checkout-v2","name":"Checkout V2","enabled":true,"rolloutPercentage":50}
                """;
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("flag:checkout-v2")).thenReturn(json);

        Optional<Flag> result = cacheService.getFlag("checkout-v2");

        assertThat(result).isPresent();
        assertThat(result.get().getKey()).isEqualTo("checkout-v2");
        verify(metricsService).recordCacheHit();
    }

    @Test
    void getFlagReturnsEmptyOnMalformedJson() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("flag:broken")).thenReturn("{not-valid-json");

        assertThat(cacheService.getFlag("broken")).isEmpty();
    }

    @Test
    void putFlagSerializesAndSetsWithTtl() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        Flag flag = new Flag(UUID.randomUUID(), "checkout-v2", "Checkout V2",
                true, 50, null, null, OffsetDateTime.now(), OffsetDateTime.now());

        cacheService.putFlag(flag);

        verify(valueOperations).set(eq("flag:checkout-v2"), anyString(), eq(24L), eq(TimeUnit.HOURS));
    }

    @Test
    void invalidateFlagDeletesCacheKey() {
        cacheService.invalidateFlag("checkout-v2");

        verify(redisTemplate).delete("flag:checkout-v2");
    }
}