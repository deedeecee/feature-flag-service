package com.debankar.featureflags.engine;

import com.debankar.featureflags.domain.EvaluateResponse;
import com.debankar.featureflags.domain.EvaluationContext;
import com.debankar.featureflags.domain.Flag;
import com.debankar.featureflags.domain.Variant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end checks of rollout and variant assignment together.
 *
 * <p>The selector's own distribution test cannot catch a correlation between the
 * rollout bucket and the variant bucket; only the composition can.
 */
class RolloutVariantIndependenceTest {

    private static final int USERS = 20_000;

    private final FlagEvaluator evaluator = new FlagEvaluator(
            new RuleMatcherService(), new PercentageRoller(), new VariantSelector());

    private Flag flag(int rolloutPercentage) {
        return new Flag(UUID.randomUUID(), "checkout-redesign", "Checkout redesign",
                true, rolloutPercentage, List.of(),
                List.of(new Variant("A", 50), new Variant("B", 50)), null, null);
    }

    private Map<String, String> enrolledUsers(Flag flag) {
        Map<String, String> variantByUser = new HashMap<>();
        for (int i = 0; i < USERS; i++) {
            String userId = "user-" + i;
            EvaluateResponse response = evaluator.evaluate(flag, new EvaluationContext(userId));
            if (response.isEnabled()) {
                variantByUser.put(userId, response.getVariant());
            }
        }
        return variantByUser;
    }

    @ParameterizedTest
    @ValueSource(ints = {10, 20, 50, 100})
    void partialRolloutStillSplitsVariantsEvenly(int rolloutPercentage) {
        Map<String, String> enrolled = enrolledUsers(flag(rolloutPercentage));

        long a = enrolled.values().stream().filter("A"::equals).count();
        long b = enrolled.values().stream().filter("B"::equals).count();

        assertThat(enrolled.size()).isBetween(
                (int) (USERS * rolloutPercentage / 100.0 * 0.9),
                (int) (USERS * rolloutPercentage / 100.0 * 1.1));
        assertThat(a + b).isEqualTo(enrolled.size());
        assertThat((double) a / enrolled.size()).isBetween(0.45, 0.55);
        assertThat((double) b / enrolled.size()).isBetween(0.45, 0.55);
    }

    @Test
    void raisingTheRolloutOnlyAddsUsers() {
        Set<String> at20 = new HashSet<>(enrolledUsers(flag(20)).keySet());
        Set<String> at30 = new HashSet<>(enrolledUsers(flag(30)).keySet());

        assertThat(at30).containsAll(at20);
        assertThat(at30.size()).isGreaterThan(at20.size());
    }

    @Test
    void aUsersVariantDoesNotChangeWhenTheRolloutChanges() {
        Map<String, String> at30 = enrolledUsers(flag(30));
        Map<String, String> at60 = enrolledUsers(flag(60));

        at30.forEach((user, variant) -> assertThat(at60.get(user)).isEqualTo(variant));
    }
}
