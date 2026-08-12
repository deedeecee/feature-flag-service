package com.debankar.featureflags.analytics;

import com.debankar.featureflags.sse.SseFlagBroadcaster;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MetricsServiceTest {

    private SimpleMeterRegistry meterRegistry;
    private SseFlagBroadcaster sseBroadcaster;
    private MetricsService metricsService;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        sseBroadcaster = mock(SseFlagBroadcaster.class);
        metricsService = new MetricsService(meterRegistry, sseBroadcaster);
        metricsService.init();
    }

    @Test
    void recordEvaluationRecordsDurationOnTimer() {
        metricsService.recordEvaluation(TimeUnit.MILLISECONDS.toNanos(5));

        assertThat(meterRegistry.get("feature_flag.evaluation.latency")
                .timer().count()).isEqualTo(1);
    }

    @Test
    void recordCacheMissIncrementsMissCounter() {
        metricsService.recordCacheMiss();
        metricsService.recordCacheMiss();

        assertThat(meterRegistry.get("feature_flag.cache.miss")
                .counter().count()).isEqualTo(2.0);
    }

    @Test
    void recordCacheHitIncrementsHitCounter() {
        metricsService.recordCacheHit();

        assertThat(meterRegistry.get("feature_flag.cache.hit")
                .counter().count()).isEqualTo(1.0);
    }

    @Test
    void activeConnectionGaugeReflectsBroadcasterCount() {
        when(sseBroadcaster.getActiveConnectionCount()).thenReturn(7);

        double gaugeValue = meterRegistry.get("feature_flag.sse.connections.active")
                .gauge().value();

        assertThat(gaugeValue).isEqualTo(7.0);
    }
}