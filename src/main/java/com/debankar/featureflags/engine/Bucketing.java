package com.debankar.featureflags.engine;

import com.google.common.hash.Hashing;

import java.nio.charset.StandardCharsets;

/**
 * Maps a string to a stable bucket in [0, 100).
 *
 * <p>Every decision that must be stable per user (rollout inclusion, variant
 * choice) hashes its own, differently salted input through this class. Using
 * the same input for two decisions would make them perfectly correlated.
 */
final class Bucketing {

    private static final int BUCKETS = 100;

    private Bucketing() {}

    static int bucket(String input) {
        int hash = Hashing
                .murmur3_32_fixed()
                .hashString(input, StandardCharsets.UTF_8)
                .asInt();

        // Math.abs(Integer.MIN_VALUE) is still negative, so map it explicitly.
        return hash == Integer.MIN_VALUE ? 0 : Math.abs(hash) % BUCKETS;
    }
}
