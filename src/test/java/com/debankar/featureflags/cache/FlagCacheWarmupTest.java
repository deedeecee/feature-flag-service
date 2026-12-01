package com.debankar.featureflags.cache;

import com.debankar.featureflags.domain.Flag;
import com.debankar.featureflags.persistence.FlagEntity;
import com.debankar.featureflags.persistence.FlagRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FlagCacheWarmupTest {

    @Mock private FlagRepository flagRepository;
    @Mock private FlagCacheService flagCacheService;

    private final FlagMapper flagMapper = new FlagMapper();

    private static FlagEntity entity(String key) {
        FlagEntity entity = new FlagEntity();
        entity.setKey(key);
        entity.setName(key);
        entity.setEnabled(true);
        return entity;
    }

    @Test
    void loadsEveryFlagIntoTheCache() throws Exception {
        when(flagRepository.findAll()).thenReturn(List.of(entity("a-flag"), entity("b-flag")));

        new FlagCacheWarmup(flagRepository, flagCacheService, flagMapper).run(null);

        verify(flagCacheService, org.mockito.Mockito.times(2)).putFlag(any(Flag.class));
    }

    @Test
    void aMalformedFlagDoesNotStopStartup() {
        FlagEntity bad = entity("bad-flag");
        bad.setTargetingRules(List.of(Map.of("attribute", "plan", "operator", "EQUAL", "value", "x")));
        when(flagRepository.findAll()).thenReturn(List.of(bad, entity("good-flag")));

        assertThatCode(() -> new FlagCacheWarmup(flagRepository, flagCacheService, flagMapper).run(null))
                .doesNotThrowAnyException();

        verify(flagCacheService, org.mockito.Mockito.times(2)).putFlag(any(Flag.class));
    }

    @Test
    void aFailingCacheWriteForOneFlagDoesNotStopTheRest() {
        FlagEntity first = entity("first-flag");
        FlagEntity second = entity("second-flag");
        when(flagRepository.findAll()).thenReturn(List.of(first, second));
        doThrow(new IllegalStateException("redis write failed"))
                .when(flagCacheService)
                .putFlag(ArgumentMatchers.argThat(f -> f != null && "first-flag".equals(f.getKey())));

        assertThatCode(() -> new FlagCacheWarmup(flagRepository, flagCacheService, flagMapper).run(null))
                .doesNotThrowAnyException();

        verify(flagCacheService, org.mockito.Mockito.times(2)).putFlag(any(Flag.class));
    }
}
