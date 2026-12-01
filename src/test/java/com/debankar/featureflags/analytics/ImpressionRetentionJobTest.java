package com.debankar.featureflags.analytics;

import com.debankar.featureflags.persistence.ImpressionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

@ExtendWith(MockitoExtension.class)
class ImpressionRetentionJobTest {

    @Mock private ImpressionRepository impressionRepository;

    @Test
    void deletesImpressionsOlderThanTheRetentionWindow() {
        when(impressionRepository.deleteOlderThan(any(OffsetDateTime.class))).thenReturn(42);
        ImpressionRetentionJob job = new ImpressionRetentionJob(impressionRepository, 30);

        job.purgeOldImpressions();

        ArgumentCaptor<OffsetDateTime> cutoff = ArgumentCaptor.forClass(OffsetDateTime.class);
        verify(impressionRepository).deleteOlderThan(cutoff.capture());
        long daysAgo = ChronoUnit.DAYS.between(cutoff.getValue(), OffsetDateTime.now());
        assertThat(daysAgo).isBetween(29L, 30L);
    }
}
