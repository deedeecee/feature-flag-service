package com.debankar.featureflags.domain;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EvaluationContextTest {

    @Test
    void dropsNullValuesAndNullKeysInsteadOfThrowing() {
        Map<String, Object> attributes = new HashMap<>();
        attributes.put("plan", "pro");
        attributes.put("country", null);
        attributes.put(null, "ignored");

        EvaluationContext ctx = new EvaluationContext("user-1", attributes);

        assertThat(ctx.getAttributes()).containsOnlyKeys("plan");
        assertThat(ctx.getAttribute("country")).isNull();
        assertThat(ctx.getAttribute("plan")).isEqualTo("pro");
    }

    @Test
    void lookingUpANullAttributeNameReturnsNull() {
        EvaluationContext ctx = new EvaluationContext("user-1", Map.of("plan", "pro"));

        assertThat(ctx.getAttribute(null)).isNull();
        assertThat(ctx.hasAttribute(null)).isFalse();
        assertThat(new EvaluationContext("user-2").getAttribute(null)).isNull();
    }

    @Test
    void attributesAreImmutableAndDetachedFromTheSource() {
        Map<String, Object> source = new HashMap<>(Map.of("plan", "pro"));
        EvaluationContext ctx = new EvaluationContext("user-1", source);

        source.put("plan", "free");

        assertThat(ctx.getAttribute("plan")).isEqualTo("pro");
        assertThatThrownBy(() -> ctx.getAttributes().put("x", "y"))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
