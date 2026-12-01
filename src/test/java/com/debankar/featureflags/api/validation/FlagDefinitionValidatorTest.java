package com.debankar.featureflags.api.validation;

import com.debankar.featureflags.api.dto.FlagRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class FlagDefinitionValidatorTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeFactory() {
        factory.close();
    }

    private FlagRequest request(List<Map<String, Object>> rules, List<Map<String, Object>> variants) {
        FlagRequest request = new FlagRequest();
        request.setKey("checkout-v2");
        request.setName("Checkout V2");
        request.setEnabled(true);
        request.setRolloutPercentage(50);
        request.setTargetingRules(rules);
        request.setVariants(variants);
        return request;
    }

    private static Map<String, Object> rule(Object attribute, Object operator, Object value) {
        Map<String, Object> rule = new java.util.HashMap<>();
        rule.put("attribute", attribute);
        rule.put("operator", operator);
        rule.put("value", value);
        return rule;
    }

    private static Map<String, Object> variant(Object name, Object weight) {
        Map<String, Object> variant = new java.util.HashMap<>();
        variant.put("name", name);
        variant.put("weight", weight);
        return variant;
    }

    private List<String> messages(FlagRequest request) {
        Set<ConstraintViolation<FlagRequest>> violations = validator.validate(request);
        return violations.stream().map(ConstraintViolation::getMessage).toList();
    }

    @Test
    void acceptsAValidDefinition() {
        FlagRequest request = request(
                List.of(rule("plan", "EQUALS", "enterprise"), rule("age", "GREATER_THAN", 18)),
                List.of(variant("control", 50), variant("treatment", 50)));

        assertThat(validator.validate(request)).isEmpty();
    }

    @Test
    void acceptsNoRulesAndNoVariants() {
        assertThat(validator.validate(request(null, null))).isEmpty();
        assertThat(validator.validate(request(List.of(), List.of()))).isEmpty();
    }

    @Test
    void rejectsAnUnknownOperator() {
        List<String> messages = messages(request(List.of(rule("plan", "EQUAL", "pro")), null));

        assertThat(messages).hasSize(1);
        assertThat(messages.get(0)).contains("operator").contains("EQUALS");
    }

    @Test
    void rejectsMissingAttributeAndMissingValue() {
        List<String> messages = messages(request(
                List.of(rule(null, "EQUALS", "pro"), rule("plan", "EQUALS", null)), null));

        assertThat(messages).hasSize(2);
    }

    @Test
    void rejectsWeightsThatDoNotSumTo100() {
        assertThat(messages(request(null, List.of(variant("A", 40), variant("B", 40)))))
                .anyMatch(m -> m.contains("sum to exactly 100"));
        assertThat(messages(request(null, List.of(variant("A", 80), variant("B", 40)))))
                .anyMatch(m -> m.contains("sum to exactly 100"));
    }

    @Test
    void rejectsNegativeFractionalAndNonNumericWeights() {
        assertThat(messages(request(null, List.of(variant("A", -10), variant("B", 110))))).isNotEmpty();
        assertThat(messages(request(null, List.of(variant("A", 50.5), variant("B", 49.5))))).isNotEmpty();
        assertThat(messages(request(null, List.of(variant("A", "fifty"), variant("B", 50))))).isNotEmpty();
    }

    @Test
    void rejectsDuplicateOrBlankVariantNames() {
        assertThat(messages(request(null, List.of(variant("A", 50), variant("A", 50)))))
                .anyMatch(m -> m.contains("unique"));
        assertThat(messages(request(null, List.of(variant(" ", 50), variant("B", 50)))))
                .anyMatch(m -> m.contains("'name'"));
    }

    @Test
    void messagesNeverEchoClientInput() {
        List<String> messages = messages(request(List.of(rule("plan", "${1+1}", "x")), null));

        assertThat(messages).isNotEmpty();
        assertThat(String.join(" ", messages)).doesNotContain("${1+1}");
    }
}
