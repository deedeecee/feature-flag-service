package com.debankar.featureflags.sse;

import com.debankar.featureflags.domain.Flag;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.lang.reflect.Field;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SseFlagBroadcasterTest {

    private final SseFlagBroadcaster broadcaster = new SseFlagBroadcaster();

    @Test
    void addEmitterRegistersAndIncrementsConnectionCount() {
        assertThat(broadcaster.getActiveConnectionCount()).isZero();

        SseEmitter emitter = broadcaster.addEmitter();

        assertThat(emitter).isNotNull();
        assertThat(broadcaster.getActiveConnectionCount()).isEqualTo(1);
    }

    @Test
    void multipleEmittersAreTrackedIndependently() {
        broadcaster.addEmitter();
        broadcaster.addEmitter();
        broadcaster.addEmitter();

        assertThat(broadcaster.getActiveConnectionCount()).isEqualTo(3);
    }

    @Test
    void onEmitterCompletionRemovesItFromActiveEmitters() {
        broadcaster.addEmitter();

        broadcaster.onEmitterCompletion(onlyEmitterId());

        assertThat(broadcaster.getActiveConnectionCount()).isZero();
    }

    @Test
    void onEmitterTimeoutRemovesItFromActiveEmitters() {
        broadcaster.addEmitter();

        broadcaster.onEmitterTimeout(onlyEmitterId());

        assertThat(broadcaster.getActiveConnectionCount()).isZero();
    }

    @Test
    void onEmitterErrorRemovesItFromActiveEmitters() {
        broadcaster.addEmitter();

        broadcaster.onEmitterError(onlyEmitterId());

        assertThat(broadcaster.getActiveConnectionCount()).isZero();
    }

    @Test
    void broadcastSendsEventToEveryActiveEmitter() throws Exception {
        SseEmitter mockEmitter = mock(SseEmitter.class);
        seedEmitter("client-1", mockEmitter);

        broadcaster.broadcast(sampleFlag());

        verify(mockEmitter).send(any(SseEmitter.SseEventBuilder.class));
        assertThat(broadcaster.getActiveConnectionCount()).isEqualTo(1);
    }

    @Test
    void broadcastRemovesEmitterWhenSendFailsWithIOException() throws Exception {
        SseEmitter mockEmitter = mock(SseEmitter.class);
        doThrow(new IOException("client disconnected"))
                .when(mockEmitter).send(any(SseEmitter.SseEventBuilder.class));
        seedEmitter("client-1", mockEmitter);

        broadcaster.broadcast(sampleFlag());

        assertThat(broadcaster.getActiveConnectionCount()).isZero();
    }

    @Test
    void broadcastRemovesOnlyTheFailingEmitterWhenSendThrowsIllegalState() throws Exception {
        SseEmitter completed = mock(SseEmitter.class);
        SseEmitter healthy = mock(SseEmitter.class);
        doThrow(new IllegalStateException("already completed"))
                .when(completed).send(any(SseEmitter.SseEventBuilder.class));
        seedEmitter("completed", completed);
        seedEmitter("healthy", healthy);

        broadcaster.broadcast(sampleFlag());

        verify(healthy).send(any(SseEmitter.SseEventBuilder.class));
        assertThat(broadcaster.getActiveConnectionCount()).isEqualTo(1);
    }

    @Test
    void broadcastDeletedSendsToEveryEmitter() throws Exception {
        SseEmitter mockEmitter = mock(SseEmitter.class);
        seedEmitter("client-1", mockEmitter);

        broadcaster.broadcastDeleted("old-flag");

        verify(mockEmitter).send(any(SseEmitter.SseEventBuilder.class));
    }

    @Test
    void heartbeatKeepsHealthyEmittersAndDropsDeadOnes() throws Exception {
        SseEmitter healthy = mock(SseEmitter.class);
        SseEmitter dead = mock(SseEmitter.class);
        doThrow(new IOException("broken pipe"))
                .when(dead).send(any(SseEmitter.SseEventBuilder.class));
        seedEmitter("healthy", healthy);
        seedEmitter("dead", dead);

        broadcaster.heartbeat();

        verify(healthy).send(any(SseEmitter.SseEventBuilder.class));
        assertThat(broadcaster.getActiveConnectionCount()).isEqualTo(1);
    }

    @Test
    void heartbeatDoesNothingWithoutConnections() {
        broadcaster.heartbeat();

        assertThat(broadcaster.getActiveConnectionCount()).isZero();
    }

    private Flag sampleFlag() {
        return new Flag(UUID.randomUUID(), "checkout-v2", "Checkout V2",
                true, 100, null, null, OffsetDateTime.now(), OffsetDateTime.now());
    }

    private String onlyEmitterId() {
        return emittersField().keySet().iterator().next();
    }

    private void seedEmitter(String id, SseEmitter emitter) {
        emittersField().put(id, emitter);
    }

    @SuppressWarnings("unchecked")
    private Map<String, SseEmitter> emittersField() {
        try {
            Field field = SseFlagBroadcaster.class.getDeclaredField("emitters");
            field.setAccessible(true);
            return (Map<String, SseEmitter>) field.get(broadcaster);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }
}