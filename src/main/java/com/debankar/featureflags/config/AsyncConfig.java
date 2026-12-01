package com.debankar.featureflags.config;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
@EnableAsync
public class AsyncConfig {

    private static final Logger log = LoggerFactory.getLogger(AsyncConfig.class);

    static final int THREADS = 4;
    static final int QUEUE_CAPACITY = 50_000;

    /**
     * Bounded executor for impression writes.
     *
     * <p>A ThreadPoolExecutor only grows beyond its core size when the queue is
     * full, so a larger "max" would be unreachable. The pool is therefore fixed
     * at {@value #THREADS} threads, which also keeps it from starving the
     * database connection pool. Dropped impressions are counted and the queue
     * depth is exposed as a gauge so overload is visible.
     */
    @Bean(name = "impressionExecutor")
    public ThreadPoolTaskExecutor impressionExecutor(MeterRegistry meterRegistry) {
        Counter dropped = Counter.builder("feature_flag.impression.dropped")
                .description("Impressions dropped because the queue was full")
                .register(meterRegistry);

        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(THREADS);
        executor.setMaxPoolSize(THREADS);
        executor.setQueueCapacity(QUEUE_CAPACITY);
        executor.setThreadNamePrefix("impression-");
        executor.setRejectedExecutionHandler((task, pool) -> {
            dropped.increment();
            if (dropped.count() % 1000 == 1) {
                log.warn("Impression queue full; dropping impressions "
                        + "(total dropped so far: {})", (long) dropped.count());
            }
        });
        executor.initialize();

        Gauge.builder("feature_flag.impression.queue.size", executor,
                        e -> e.getThreadPoolExecutor().getQueue().size())
                .description("Impressions waiting to be written")
                .register(meterRegistry);

        return executor;
    }
}
