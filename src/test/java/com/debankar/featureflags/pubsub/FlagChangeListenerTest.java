package com.debankar.featureflags.pubsub;

import com.debankar.featureflags.cache.FlagCacheService;
import com.debankar.featureflags.domain.Flag;
import com.debankar.featureflags.sse.SseFlagBroadcaster;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.connection.Message;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FlagChangeListenerTest {

    @Mock private FlagCacheService flagCacheService;
    @Mock private SseFlagBroadcaster sseBroadcaster;
    @Mock private Message message;

    private FlagChangeListener listener;

    @BeforeEach
    void setUp() {
        listener = new FlagChangeListener(flagCacheService, sseBroadcaster);
    }

    @Test
    void onMessageWithValidJsonUpdatesCacheAndBroadcasts() {
        String json = """
                {"key":"checkout-v2","name":"Checkout V2","enabled":true,"rolloutPercentage":50}
                """;
        when(message.getBody()).thenReturn(json.getBytes(StandardCharsets.UTF_8));

        listener.onMessage(message, null);

        ArgumentCaptor<Flag> flagCaptor = ArgumentCaptor.forClass(Flag.class);
        verify(flagCacheService).putFlag(flagCaptor.capture());
        verify(sseBroadcaster).broadcast(flagCaptor.getValue());

        assertThat(flagCaptor.getValue().getKey()).isEqualTo("checkout-v2");
        assertThat(flagCaptor.getValue().isEnabled()).isTrue();
    }

    @Test
    void onMessageWithMalformedJsonDoesNotUpdateCacheOrBroadcast() {
        when(message.getBody())
                .thenReturn("{not-valid-json".getBytes(StandardCharsets.UTF_8));

        listener.onMessage(message, null);

        verify(flagCacheService, never()).putFlag(any());
        verify(sseBroadcaster, never()).broadcast(any());
    }

    @Test
    void onMessageWithEmptyBodyDoesNotThrowAndSkipsBroadcast() {
        when(message.getBody()).thenReturn(new byte[0]);

        listener.onMessage(message, null);

        verify(flagCacheService, never()).putFlag(any());
        verify(sseBroadcaster, never()).broadcast(any());
    }

    @Test
    void deletionMessageInvalidatesTheCacheAndBroadcastsTheDeletion() {
        when(message.getBody()).thenReturn(
                "{\"type\":\"deleted\",\"key\":\"old-flag\"}".getBytes(StandardCharsets.UTF_8));

        listener.onMessage(message, null);

        verify(flagCacheService).invalidateFlag("old-flag");
        verify(sseBroadcaster).broadcastDeleted("old-flag");
        verify(flagCacheService, never()).putFlag(any());
        verify(sseBroadcaster, never()).broadcast(any());
    }

    @Test
    void deletionMessageWithoutAKeyIsIgnored() {
        when(message.getBody()).thenReturn(
                "{\"type\":\"deleted\"}".getBytes(StandardCharsets.UTF_8));

        listener.onMessage(message, null);

        verify(flagCacheService, never()).invalidateFlag(any());
        verify(sseBroadcaster, never()).broadcastDeleted(any());
    }

    @Test
    void messagesAreDecodedAsUtf8() {
        String json = "{\"key\":\"caf\u00e9-flag\",\"name\":\"Caf\u00e9\",\"enabled\":true,\"rolloutPercentage\":10}";
        when(message.getBody()).thenReturn(json.getBytes(StandardCharsets.UTF_8));

        listener.onMessage(message, null);

        ArgumentCaptor<Flag> captor = ArgumentCaptor.forClass(Flag.class);
        verify(flagCacheService).putFlag(captor.capture());
        assertThat(captor.getValue().getName()).isEqualTo("Caf\u00e9");
    }
}
