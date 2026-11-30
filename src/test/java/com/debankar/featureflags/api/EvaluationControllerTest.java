package com.debankar.featureflags.api;

import com.debankar.featureflags.analytics.ImpressionLogger;
import com.debankar.featureflags.analytics.MetricsService;
import com.debankar.featureflags.cache.FlagCacheService;
import com.debankar.featureflags.cache.FlagMapper;
import com.debankar.featureflags.domain.Flag;
import com.debankar.featureflags.engine.FlagEvaluator;
import com.debankar.featureflags.engine.PercentageRoller;
import com.debankar.featureflags.engine.RuleMatcherService;
import com.debankar.featureflags.engine.VariantSelector;
import com.debankar.featureflags.persistence.FlagEntity;
import com.debankar.featureflags.persistence.FlagRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class EvaluationControllerTest {

    @Mock private FlagCacheService flagCacheService;
    @Mock private FlagRepository flagRepository;
    @Mock private ImpressionLogger impressionLogger;
    @Mock private MetricsService metricsService;
    private final FlagEvaluator flagEvaluator = new FlagEvaluator(
            new RuleMatcherService(), new PercentageRoller(), new VariantSelector());
    private final FlagMapper flagMapper = new FlagMapper();

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        EvaluationController controller = new EvaluationController(
                flagCacheService, flagRepository, flagEvaluator, flagMapper, impressionLogger,
                metricsService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void evaluateReturns200ForCachedEnabledFlag() throws Exception {
        Flag flag = new Flag(UUID.randomUUID(), "checkout-v2", "Checkout V2",
                true, 100, null, null, OffsetDateTime.now(), OffsetDateTime.now());
        when(flagCacheService.getFlag("checkout-v2")).thenReturn(Optional.of(flag));

        String body = """
                {"flagKey":"checkout-v2","userId":"user-1"}
                """;

        mockMvc.perform(post("/evaluate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.reason").value("ROLLOUT"));

        verify(impressionLogger).logAsync(eq("checkout-v2"), eq("user-1"), any());
    }

    @Test
    void evaluateFallsBackToRepositoryOnCacheMiss() throws Exception {
        when(flagCacheService.getFlag("checkout-v2")).thenReturn(Optional.empty());

        FlagEntity entity = new FlagEntity();
        entity.setId(UUID.randomUUID());
        entity.setKey("checkout-v2");
        entity.setName("Checkout V2");
        entity.setEnabled(true);
        entity.setRolloutPercentage(100);
        when(flagRepository.findByKey("checkout-v2")).thenReturn(Optional.of(entity));

        String body = """
                {"flagKey":"checkout-v2","userId":"user-1"}
                """;

        mockMvc.perform(post("/evaluate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true));

        verify(flagCacheService).putFlag(any());
    }

    @Test
    void evaluateReturns404WhenFlagDoesNotExistAnywhere() throws Exception {
        when(flagCacheService.getFlag("ghost-flag")).thenReturn(Optional.empty());
        when(flagRepository.findByKey("ghost-flag")).thenReturn(Optional.empty());

        String body = """
                {"flagKey":"ghost-flag","userId":"user-1"}
                """;

        mockMvc.perform(post("/evaluate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNotFound());
    }

    @Test
    void evaluateReturns400WhenUserIdMissing() throws Exception {
        String body = """
                {"flagKey":"checkout-v2"}
                """;

        mockMvc.perform(post("/evaluate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void evaluateBatchReturnsResultForEachRequest() throws Exception {
        Flag flag = new Flag(UUID.randomUUID(), "checkout-v2", "Checkout V2",
                true, 100, null, null, OffsetDateTime.now(), OffsetDateTime.now());
        when(flagCacheService.getFlag("checkout-v2")).thenReturn(Optional.of(flag));

        String body = """
                [{"flagKey":"checkout-v2","userId":"user-1"},
                 {"flagKey":"checkout-v2","userId":"user-2"}]
                """;

        mockMvc.perform(post("/evaluate/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void evaluateRecordsTheEvaluationLatency() throws Exception {
        Flag flag = new Flag(UUID.randomUUID(), "checkout-v2", "Checkout V2",
                true, 100, null, null, OffsetDateTime.now(), OffsetDateTime.now());
        when(flagCacheService.getFlag("checkout-v2")).thenReturn(Optional.of(flag));

        mockMvc.perform(post("/evaluate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"flagKey\":\"checkout-v2\",\"userId\":\"user-1\"}"))
                .andExpect(status().isOk());

        verify(metricsService).recordEvaluation(anyLong());
    }

    @Test
    void evaluateToleratesNullAttributeValues() throws Exception {
        Flag flag = new Flag(UUID.randomUUID(), "checkout-v2", "Checkout V2",
                true, 100, null, null, OffsetDateTime.now(), OffsetDateTime.now());
        when(flagCacheService.getFlag("checkout-v2")).thenReturn(Optional.of(flag));

        mockMvc.perform(post("/evaluate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"flagKey\":\"checkout-v2\",\"userId\":\"user-1\","
                                + "\"attributes\":{\"country\":null,\"plan\":\"pro\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true));
    }

    @Test
    void evaluateRejectsAnOverlongUserId() throws Exception {
        String longUser = "u".repeat(300);

        mockMvc.perform(post("/evaluate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"flagKey\":\"checkout-v2\",\"userId\":\"" + longUser + "\"}"))
                .andExpect(status().isBadRequest());
    }
}
