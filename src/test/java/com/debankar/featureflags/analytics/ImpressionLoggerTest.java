package com.debankar.featureflags.analytics;

import com.debankar.featureflags.persistence.ImpressionEntity;
import com.debankar.featureflags.persistence.ImpressionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ImpressionLoggerTest {

    @Mock private ImpressionRepository impressionRepository;

    private ImpressionLogger logger;

    @BeforeEach
    void setUp() {
        logger = new ImpressionLogger(impressionRepository);
    }

    @Test
    void logAsyncSavesImpressionWithGivenFields() {
        logger.logAsync("checkout-v2", "user-1", "control");

        ArgumentCaptor<ImpressionEntity> captor =
                ArgumentCaptor.forClass(ImpressionEntity.class);
        verify(impressionRepository).save(captor.capture());

        ImpressionEntity saved = captor.getValue();
        assertThat(saved.getFlagKey()).isEqualTo("checkout-v2");
        assertThat(saved.getUserId()).isEqualTo("user-1");
        assertThat(saved.getVariant()).isEqualTo("control");
    }

    @Test
    void logAsyncHandlesNullVariantForNonVariantFlags() {
        logger.logAsync("checkout-v2", "user-1", null);

        ArgumentCaptor<ImpressionEntity> captor =
                ArgumentCaptor.forClass(ImpressionEntity.class);
        verify(impressionRepository).save(captor.capture());

        assertThat(captor.getValue().getVariant()).isNull();
    }

    @Test
    void logAsyncSwallowsExceptionFromRepositoryWithoutThrowing() {
        when(impressionRepository.save(any()))
                .thenThrow(new RuntimeException("DB unavailable"));

        assertThatCode(() -> logger.logAsync("checkout-v2", "user-1", "control"))
                .doesNotThrowAnyException();
    }
}