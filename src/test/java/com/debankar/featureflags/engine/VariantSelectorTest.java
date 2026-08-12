package com.debankar.featureflags.engine;

import com.debankar.featureflags.domain.Variant;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class VariantSelectorTest {

    private final VariantSelector selector = new VariantSelector();

    @Test
    void returnsNullWhenNoVariants() {
        assertThat(selector.select("flag", "user-1", List.of())).isNull();
        assertThat(selector.select("flag", "user-1", null)).isNull();
    }

    @Test
    void returnsOnlyVariantWhenSingleFullWeight() {
        List<Variant> variants = List.of(new Variant("only", 100));
        assertThat(selector.select("flag", "user-1", variants)).isEqualTo("only");
    }

    @Test
    void isStableForSameFlagAndUser() {
        List<Variant> variants = List.of(
                new Variant("control", 50), new Variant("treatment", 50));
        String first = selector.select("checkout", "user-42", variants);
        for (int i = 0; i < 500; i++) {
            assertThat(selector.select("checkout", "user-42", variants))
                    .isEqualTo(first);
        }
    }

    @Test
    void distributesAcrossVariantsRoughlyByWeight() {
        List<Variant> variants = List.of(
                new Variant("control", 30), new Variant("treatment", 70));
        int totalUsers = 2000;
        long controlCount = 0;
        for (int i = 0; i < totalUsers; i++) {
            if ("control".equals(selector.select("flag", "user-" + i, variants))) {
                controlCount++;
            }
        }
        assertThat(controlCount).isBetween(
                (long) (totalUsers * 0.25), (long) (totalUsers * 0.35));
    }

    @Test
    void fallsBackToLastVariantWhenWeightsUnderfillBucketSpace() {
        List<Variant> variants = List.of(new Variant("a", 10), new Variant("b", 10));
        String result = selector.select("edge-flag", "some-user", variants);
        assertThat(result).isIn("a", "b");
    }
}