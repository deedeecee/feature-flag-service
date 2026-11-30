package com.debankar.featureflags.sse;

import com.debankar.featureflags.domain.Flag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

@Component
public class SseFlagBroadcaster {

    private static final Logger log =
            LoggerFactory.getLogger(SseFlagBroadcaster.class);

    private final Map<String, SseEmitter> emitters =
            new ConcurrentHashMap<>();

    /** 0 means "never time out"; set feature-flags.sse.timeout-ms to bound connections. */
    @Value("${feature-flags.sse.timeout-ms:0}")
    private long timeoutMs = 0L;

    public SseEmitter addEmitter() {
        String id = UUID.randomUUID().toString();
        SseEmitter emitter = new SseEmitter(timeoutMs);

        emitters.put(id, emitter);
        log.debug("SSE client connected: {}", id);

        emitter.onCompletion(() -> onEmitterCompletion(id));
        emitter.onTimeout(() -> onEmitterTimeout(id));
        emitter.onError(e -> onEmitterError(id));

        return emitter;
    }

    public void broadcast(Flag flag) {
        send(() -> SseEmitter.event().name("flag-change").data(flag));
    }

    public void broadcastDeleted(String flagKey) {
        send(() -> SseEmitter.event().name("flag-deleted").data(Map.of("key", flagKey)));
    }

    /**
     * Periodic comment line so proxies and load balancers do not close idle
     * connections, and dead clients are detected and removed.
     */
    @Scheduled(fixedRateString = "${feature-flags.sse.heartbeat-ms:15000}")
    public void heartbeat() {
        if (emitters.isEmpty()) return;
        send(() -> SseEmitter.event().comment("keep-alive"));
    }

    public int getActiveConnectionCount() {
        return emitters.size();
    }

    /**
     * An event builder is single-use, so a fresh one is created per emitter.
     * Any failure (disconnect, completed emitter, ...) removes only that emitter.
     */
    private void send(Supplier<SseEmitter.SseEventBuilder> event) {
        emitters.forEach((id, emitter) -> {
            try {
                emitter.send(event.get());
            } catch (Exception e) {
                emitters.remove(id);
                log.debug("Removed stale SSE emitter {}: {}", id, e.toString());
            }
        });
    }

    void onEmitterCompletion(String id) {
        emitters.remove(id);
        log.debug("SSE client disconnected: {}", id);
    }

    void onEmitterTimeout(String id) {
        emitters.remove(id);
        log.debug("SSE client timed out: {}", id);
    }

    void onEmitterError(String id) {
        emitters.remove(id);
        log.debug("SSE client error, removing: {}", id);
    }
}
