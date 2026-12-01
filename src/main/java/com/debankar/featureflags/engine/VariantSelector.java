package com.debankar.featureflags.engine;

import com.debankar.featureflags.domain.Variant;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class VariantSelector {

    /**
     * The variant bucket is salted so it is independent of the rollout bucket.
     * If both used the same input, every user enrolled by a partial rollout
     * (bucket below the percentage) would fall in the first variant's range.
     */
    public String select(String flagKey, String userId, List<Variant> variants) {
        if (variants == null || variants.isEmpty()) return null;

        int bucket = Bucketing.bucket(flagKey + ":variant:" + userId);

        int cumulative = 0;
        for (Variant variant : variants) {
            cumulative += variant.getWeight();
            if (bucket < cumulative) {
                return variant.getName();
            }
        }

        return variants.getLast().getName();
    }
}
