package com.debankar.featureflags.engine;

import org.springframework.stereotype.Component;

@Component
public class PercentageRoller {

    public boolean rollsIn(String flagKey, String userId, int rolloutPercentage) {
        if (rolloutPercentage <= 0)   return false;
        if (rolloutPercentage >= 100) return true;

        return Bucketing.bucket(flagKey + ":" + userId) < rolloutPercentage;
    }
}
