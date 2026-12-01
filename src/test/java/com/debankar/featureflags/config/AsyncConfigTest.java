package com.debankar.featureflags.config;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class AsyncConfigTest {

    @Test
    void poolIsFixedAndExposesQueueDepthAndDropCounters() throws Exception {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        ThreadPoolTaskExecutor executor = new AsyncConfig().impressionExecutor(registry);
        CountDownLatch release = new CountDownLatch(1);

        try {
            assertThat(executor.getCorePoolSize()).isEqualTo(AsyncConfig.THREADS);
            assertThat(executor.getMaxPoolSize()).isEqualTo(AsyncConfig.THREADS);

            // Occupy every thread, then fill the queue completely.
            for (int i = 0; i < AsyncConfig.THREADS; i++) {
                executor.execute(() -> await(release));
            }
            for (int i = 0; i < AsyncConfig.QUEUE_CAPACITY; i++) {
                executor.execute(() -> { });
            }

            assertThat(registry.get("feature_flag.impression.queue.size").gauge().value())
                    .isEqualTo(AsyncConfig.QUEUE_CAPACITY);
            assertThat(registry.get("feature_flag.impression.dropped").counter().count()).isZero();

            // One more task cannot be queued: it is dropped and counted, not thrown.
            executor.execute(() -> { });

            assertThat(registry.get("feature_flag.impression.dropped").counter().count()).isEqualTo(1.0);
        } finally {
            release.countDown();
            executor.shutdown();
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
