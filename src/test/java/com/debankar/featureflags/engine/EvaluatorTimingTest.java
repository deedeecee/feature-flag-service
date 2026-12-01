package com.debankar.featureflags.engine;

import com.debankar.featureflags.domain.EvaluationContext;
import com.debankar.featureflags.domain.Flag;
import com.debankar.featureflags.domain.TargetingOperator;
import com.debankar.featureflags.domain.TargetingRule;
import com.debankar.featureflags.domain.Variant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Opt-in timing loop for the evaluation engine only (no HTTP, Redis or database).
 * Not a JMH benchmark; use it for an order-of-magnitude figure.
 *
 * <pre>./mvnw -B -ntp test -Dtiming=true -Dtest=EvaluatorTimingTest</pre>
 */
@EnabledIfSystemProperty(named = "timing", matches = "true")
class EvaluatorTimingTest {

    @Test
    void measureEngineTime() {
        FlagEvaluator evaluator = new FlagEvaluator(
                new RuleMatcherService(), new PercentageRoller(), new VariantSelector());
        Flag flag = new Flag(UUID.randomUUID(), "timing-flag", "Timing", true, 50,
                List.of(new TargetingRule("plan", TargetingOperator.EQUALS, "enterprise")),
                List.of(new Variant("A", 50), new Variant("B", 50)), null, null);

        long sink = 0;
        for (int i = 0; i < 300_000; i++) {                       // warm-up for the JIT
            sink += evaluator.evaluate(flag,
                    new EvaluationContext("user-" + i, Map.of("plan", "free"))).isEnabled() ? 1 : 0;
        }

        int runs = 3_000_000;
        long start = System.nanoTime();
        for (int i = 0; i < runs; i++) {
            sink += evaluator.evaluate(flag,
                    new EvaluationContext("user-" + i, Map.of("plan", "free"))).isEnabled() ? 1 : 0;
        }
        long nanos = System.nanoTime() - start;

        System.out.println("ENGINE: " + (nanos / runs) + " ns per evaluation (" + runs
                + " runs, checksum " + sink + ")");
    }
}
