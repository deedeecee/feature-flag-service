package com.debankar.featureflags.engine;

import com.debankar.featureflags.domain.EvaluationContext;
import com.debankar.featureflags.domain.TargetingOperator;
import com.debankar.featureflags.domain.TargetingRule;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RuleMatcherServiceNullSafetyTest {

    private final RuleMatcherService matcher = new RuleMatcherService();
    private final EvaluationContext ctx = new EvaluationContext("user-1", Map.of("plan", "pro"));

    @Test
    void ruleWithoutAttributeNeverMatchesAndNeverThrows() {
        TargetingRule rule = new TargetingRule(null, TargetingOperator.EQUALS, "pro");
        assertThat(matcher.matches(List.of(rule), ctx)).isFalse();
    }

    @Test
    void ruleWithoutOperatorNeverMatchesAndNeverThrows() {
        TargetingRule rule = new TargetingRule("plan", null, "pro");
        assertThat(matcher.matches(List.of(rule), ctx)).isFalse();
    }

    @Test
    void ruleWithoutValueNeverMatchesAndNeverThrows() {
        TargetingRule rule = new TargetingRule("plan", TargetingOperator.CONTAINS, null);
        assertThat(matcher.matches(List.of(rule), ctx)).isFalse();
    }

    @Test
    void aBrokenRuleDoesNotPreventAnotherRuleFromMatching() {
        TargetingRule broken = new TargetingRule(null, TargetingOperator.EQUALS, "pro");
        TargetingRule good = new TargetingRule("plan", TargetingOperator.EQUALS, "pro");
        assertThat(matcher.matches(List.of(broken, good), ctx)).isTrue();
    }
}
