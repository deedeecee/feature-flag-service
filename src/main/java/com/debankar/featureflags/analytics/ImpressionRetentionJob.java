package com.debankar.featureflags.analytics;

import com.debankar.featureflags.persistence.ImpressionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;

/** Deletes old impressions so the table does not grow without bound. */
@Component
public class ImpressionRetentionJob {

    private static final Logger log = LoggerFactory.getLogger(ImpressionRetentionJob.class);

    private final ImpressionRepository impressionRepository;
    private final int retentionDays;

    public ImpressionRetentionJob(
            ImpressionRepository impressionRepository,
            @Value("${feature-flags.impressions.retention-days:30}") int retentionDays) {
        this.impressionRepository = impressionRepository;
        this.retentionDays = retentionDays;
    }

    @Scheduled(cron = "${feature-flags.impressions.retention-cron:0 30 3 * * *}")
    public void purgeOldImpressions() {
        OffsetDateTime cutoff = OffsetDateTime.now().minusDays(retentionDays);
        int deleted = impressionRepository.deleteOlderThan(cutoff);
        log.info("Impression retention: deleted {} row(s) older than {} day(s)",
                deleted, retentionDays);
    }
}
