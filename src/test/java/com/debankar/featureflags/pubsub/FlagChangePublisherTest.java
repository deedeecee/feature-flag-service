package com.debankar.featureflags.pubsub;

import com.debankar.featureflags.domain.Flag;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FlagChangePublisherTest {

    @Mock private RedisTemplate<String, String> redisTemplate;
    @Mock private ObjectMapper objectMapper;

    private FlagChangePublisher publisher;

    @BeforeEach
    void setUp() {
        publisher = new FlagChangePublisher(redisTemplate, objectMapper);
    }

    @Test
    void publishSerializesFlagAndSendsToChangesChannel() throws Exception {
        Flag flag = sampleFlag();
        when(objectMapper.writeValueAsString(flag))
                .thenReturn("{\"key\":\"checkout-v2\"}");

        publisher.publish(flag);

        verify(redisTemplate).convertAndSend("flags:changes", "{\"key\":\"checkout-v2\"}");
    }

    @Test
    void publishLogsAndSwallowsSerializationFailure() throws Exception {
        Flag flag = sampleFlag();
        when(objectMapper.writeValueAsString(flag))
                .thenThrow(new JsonProcessingException("boom") {});

        publisher.publish(flag);

        verify(redisTemplate, never()).convertAndSend(anyString(), anyString());
    }

    private Flag sampleFlag() {
        return new Flag(UUID.randomUUID(), "checkout-v2", "Checkout V2",
                true, 100, null, null, OffsetDateTime.now(), OffsetDateTime.now());
    }
}