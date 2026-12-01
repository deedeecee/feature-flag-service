package com.debankar.featureflags.pubsub;

import com.debankar.featureflags.domain.Flag;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class FlagChangePublisher {

    private static final Logger log =
            LoggerFactory.getLogger(FlagChangePublisher.class);

    static final String CHANNEL = "flags:changes";

    private final RedisTemplate<String, String> redisTemplate;
    private final ObjectMapper objectMapper;

    @Autowired
    public FlagChangePublisher(RedisTemplate<String, String> redisTemplate) {
        this(redisTemplate, defaultObjectMapper());
    }

    FlagChangePublisher(RedisTemplate<String, String> redisTemplate,
                        ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper  = objectMapper;
    }

    private static ObjectMapper defaultObjectMapper() {
        return new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    /** Announces a created or updated flag (the message is the full flag JSON). */
    public void publish(Flag flag) {
        try {
            send(objectMapper.writeValueAsString(flag));
            log.debug("Published flag change for: {}", flag.getKey());
        } catch (JsonProcessingException e) {
            log.error("Failed to publish flag change for '{}': {}",
                    flag.getKey(), e.getMessage());
        }
    }

    /** Announces a deletion so every instance and its SSE clients can drop the flag. */
    public void publishDeleted(String flagKey) {
        try {
            send(objectMapper.writeValueAsString(
                    Map.of("type", "deleted", "key", flagKey)));
            log.debug("Published flag deletion for: {}", flagKey);
        } catch (JsonProcessingException e) {
            log.error("Failed to publish flag deletion for '{}': {}",
                    flagKey, e.getMessage());
        }
    }

    private void send(String json) {
        try {
            redisTemplate.convertAndSend(CHANNEL, json);
        } catch (DataAccessException e) {
            // The database already holds the change; subscribers resync on the next
            // update or when the cache entry expires.
            log.warn("Could not publish flag change to Redis: {}", e.getMessage());
        }
    }
}
