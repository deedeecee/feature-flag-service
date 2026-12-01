package com.debankar.featureflags.pubsub;

import com.debankar.featureflags.cache.FlagCacheService;
import com.debankar.featureflags.domain.Flag;
import com.debankar.featureflags.sse.SseFlagBroadcaster;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

@Component
public class FlagChangeListener implements MessageListener {

    private static final Logger log =
            LoggerFactory.getLogger(FlagChangeListener.class);

    private final FlagCacheService  flagCacheService;
    private final SseFlagBroadcaster sseBroadcaster;
    private final ObjectMapper       objectMapper;

    public FlagChangeListener(FlagCacheService flagCacheService,
                              @Lazy SseFlagBroadcaster sseBroadcaster) {
        this.flagCacheService = flagCacheService;
        this.sseBroadcaster   = sseBroadcaster;
        this.objectMapper     = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        String json = new String(message.getBody(), StandardCharsets.UTF_8);
        try {
            JsonNode node = objectMapper.readTree(json);

            if (node != null && "deleted".equals(node.path("type").asText(null))) {
                handleDeleted(node.path("key").asText(null));
                return;
            }

            Flag flag = objectMapper.readValue(json, Flag.class);
            flagCacheService.putFlag(flag);
            sseBroadcaster.broadcast(flag);
            log.info("Flag change processed and broadcast: {}", flag.getKey());
        } catch (JsonProcessingException e) {
            log.error("Failed to process flag change message: {}", e.getMessage());
        }
    }

    private void handleDeleted(String flagKey) {
        if (flagKey == null || flagKey.isBlank()) {
            log.warn("Ignoring flag deletion message without a key");
            return;
        }
        flagCacheService.invalidateFlag(flagKey);
        sseBroadcaster.broadcastDeleted(flagKey);
        log.info("Flag deletion processed and broadcast: {}", flagKey);
    }
}
