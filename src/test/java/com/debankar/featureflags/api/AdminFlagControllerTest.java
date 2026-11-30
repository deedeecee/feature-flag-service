package com.debankar.featureflags.api;

import com.debankar.featureflags.cache.FlagCacheService;
import com.debankar.featureflags.cache.FlagMapper;
import com.debankar.featureflags.persistence.FlagEntity;
import com.debankar.featureflags.persistence.FlagRepository;
import com.debankar.featureflags.persistence.ImpressionRepository;
import com.debankar.featureflags.pubsub.FlagChangePublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class AdminFlagControllerTest {

    @Mock private FlagRepository flagRepository;
    @Mock private FlagCacheService flagCacheService;
    @Mock private FlagChangePublisher flagChangePublisher;
    @Mock private ImpressionRepository impressionRepository;
    private final FlagMapper flagMapper = new FlagMapper();

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        AdminFlagController controller = new AdminFlagController(
                flagRepository, flagCacheService, flagChangePublisher,
                flagMapper, impressionRepository);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void listFlagsReturnsAllFlags() throws Exception {
        when(flagRepository.findAll()).thenReturn(List.of(sampleEntity("checkout-v2")));

        mockMvc.perform(get("/admin/flags"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].key").value("checkout-v2"));
    }

    @Test
    void getFlagReturnsFlagWhenFound() throws Exception {
        when(flagRepository.findByKey("checkout-v2"))
                .thenReturn(Optional.of(sampleEntity("checkout-v2")));

        mockMvc.perform(get("/admin/flags/checkout-v2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.key").value("checkout-v2"));
    }

    @Test
    void getFlagReturns404WhenMissing() throws Exception {
        when(flagRepository.findByKey("missing")).thenReturn(Optional.empty());

        mockMvc.perform(get("/admin/flags/missing"))
                .andExpect(status().isNotFound());
    }

    @Test
    void createFlagReturns201AndSyncsToCache() throws Exception {
        when(flagRepository.existsByKey("new-flag")).thenReturn(false);
        when(flagRepository.save(any(FlagEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        String body = """
                {"key":"new-flag","name":"New Flag","enabled":true,"rolloutPercentage":25}
                """;

        mockMvc.perform(post("/admin/flags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.key").value("new-flag"));

        verify(flagCacheService).putFlag(any());
        verify(flagChangePublisher).publish(any());
    }

    @Test
    void createFlagReturns409WhenKeyAlreadyExists() throws Exception {
        when(flagRepository.existsByKey("dup-flag")).thenReturn(true);

        String body = """
                {"key":"dup-flag","name":"Dup","enabled":false,"rolloutPercentage":0}
                """;

        mockMvc.perform(post("/admin/flags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict());
    }

    @Test
    void createFlagReturns400OnInvalidKeyPattern() throws Exception {
        String body = """
                {"key":"Invalid Key!","name":"Bad","enabled":false,"rolloutPercentage":0}
                """;

        mockMvc.perform(post("/admin/flags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateFlagReturns200AndAppliesChanges() throws Exception {
        FlagEntity existing = sampleEntity("checkout-v2");
        when(flagRepository.findByKey("checkout-v2")).thenReturn(Optional.of(existing));
        when(flagRepository.save(any(FlagEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        String body = """
                {"key":"checkout-v2","name":"Checkout V2 Renamed","enabled":false,"rolloutPercentage":10}
                """;

        mockMvc.perform(put("/admin/flags/checkout-v2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Checkout V2 Renamed"))
                .andExpect(jsonPath("$.enabled").value(false));

        verify(flagCacheService).putFlag(any());
        verify(flagChangePublisher).publish(any());
    }

    @Test
    void updateFlagReturns404WhenMissing() throws Exception {
        when(flagRepository.findByKey("missing")).thenReturn(Optional.empty());

        String body = """
                {"key":"missing","name":"Whatever","enabled":false,"rolloutPercentage":0}
                """;

        mockMvc.perform(put("/admin/flags/missing")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteFlagReturns204AndInvalidatesCache() throws Exception {
        when(flagRepository.findByKey("old-flag"))
                .thenReturn(Optional.of(sampleEntity("old-flag")));

        mockMvc.perform(delete("/admin/flags/old-flag"))
                .andExpect(status().isNoContent());

        verify(flagCacheService).invalidateFlag("old-flag");
    }

    @Test
    void deleteFlagReturns404WhenMissing() throws Exception {
        when(flagRepository.findByKey("missing")).thenReturn(Optional.empty());

        mockMvc.perform(delete("/admin/flags/missing"))
                .andExpect(status().isNotFound());
    }

    @Test
    void getFlagStatsReturnsStatsWhenFlagExists() throws Exception {
        when(flagRepository.existsByKey("checkout-v2")).thenReturn(true);
        when(impressionRepository.countByFlagKey("checkout-v2")).thenReturn(42L);
        when(impressionRepository.countByVariantSince(eq("checkout-v2"), any()))
                .thenReturn(List.of(Map.of("variant", "control", "count", 20L)));

        mockMvc.perform(get("/admin/flags/checkout-v2/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.flagKey").value("checkout-v2"))
                .andExpect(jsonPath("$.totalImpressions").value(42))
                .andExpect(jsonPath("$.last7Days[0].variant").value("control"));
    }

    @Test
    void getFlagStatsReturns404ForUnknownFlag() throws Exception {
        when(flagRepository.existsByKey("ghost")).thenReturn(false);

        mockMvc.perform(get("/admin/flags/ghost/stats"))
                .andExpect(status().isNotFound());
    }

    private FlagEntity sampleEntity(String key) {
        FlagEntity entity = new FlagEntity();
        entity.setId(UUID.randomUUID());
        entity.setKey(key);
        entity.setName("Sample");
        entity.setEnabled(true);
        entity.setRolloutPercentage(50);
        return entity;
    }

    @Test
    void createFlagReturns400AndStoresNothingForAnUnknownOperator() throws Exception {
        String body = """
                {"key":"bad-rule","name":"Bad","enabled":true,"rolloutPercentage":10,
                 "targetingRules":[{"attribute":"plan","operator":"EQUAL","value":"pro"}]}
                """;

        mockMvc.perform(post("/admin/flags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details[0]").value(org.hamcrest.Matchers.containsString("operator")));

        verify(flagRepository, never()).save(any(FlagEntity.class));
        verify(flagCacheService, never()).putFlag(any());
    }

    @Test
    void createFlagReturns400WhenVariantWeightsDoNotSumTo100() throws Exception {
        String body = """
                {"key":"bad-weights","name":"Bad","enabled":true,"rolloutPercentage":100,
                 "variants":[{"name":"A","weight":60},{"name":"B","weight":60}]}
                """;

        mockMvc.perform(post("/admin/flags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());

        verify(flagRepository, never()).save(any(FlagEntity.class));
    }

    @Test
    void createFlagAcceptsValidRulesAndVariants() throws Exception {
        when(flagRepository.existsByKey("good-flag")).thenReturn(false);
        when(flagRepository.save(any(FlagEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        String body = """
                {"key":"good-flag","name":"Good","enabled":true,"rolloutPercentage":100,
                 "targetingRules":[{"attribute":"plan","operator":"EQUALS","value":"enterprise"}],
                 "variants":[{"name":"A","weight":50},{"name":"B","weight":50}]}
                """;

        mockMvc.perform(post("/admin/flags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());
    }

    @Test
    void updateFlagReturns400WhenTheBodyKeyDiffersFromThePathKey() throws Exception {
        String body = """
                {"key":"another-key","name":"Renamed","enabled":true,"rolloutPercentage":10}
                """;

        mockMvc.perform(put("/admin/flags/checkout-v2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());

        verify(flagRepository, never()).save(any(FlagEntity.class));
        verify(flagCacheService, never()).putFlag(any());
    }

    @Test
    void deleteFlagPublishesADeletionEvent() throws Exception {
        when(flagRepository.findByKey("old-flag")).thenReturn(Optional.of(sampleEntity("old-flag")));

        mockMvc.perform(delete("/admin/flags/old-flag"))
                .andExpect(status().isNoContent());

        verify(flagChangePublisher).publishDeleted("old-flag");
    }

    @Test
    void createFlagReturns409WhenTheDatabaseRejectsADuplicate() throws Exception {
        when(flagRepository.existsByKey("race-flag")).thenReturn(false);
        when(flagRepository.save(any(FlagEntity.class)))
                .thenThrow(new org.springframework.dao.DataIntegrityViolationException("duplicate key"));

        String body = """
                {"key":"race-flag","name":"Race","enabled":false,"rolloutPercentage":0}
                """;

        mockMvc.perform(post("/admin/flags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict());
    }
}
