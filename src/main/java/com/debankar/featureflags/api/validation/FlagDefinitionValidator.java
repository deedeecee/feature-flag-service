package com.debankar.featureflags.api.validation;

import com.debankar.featureflags.api.dto.FlagRequest;
import com.debankar.featureflags.domain.TargetingOperator;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Validates targeting rules and variants.
 *
 * <p>Messages never echo client input: constraint messages are interpolated,
 * so raw user text in a template could be interpreted as an expression.
 */
public class FlagDefinitionValidator
        implements ConstraintValidator<ValidFlagDefinition, FlagRequest> {

    static final int MAX_RULES = 50;
    static final int MAX_VARIANTS = 20;

    private static final String ALLOWED_OPERATORS = Arrays.stream(TargetingOperator.values())
            .map(Enum::name)
            .collect(Collectors.joining(", "));

    @Override
    public boolean isValid(FlagRequest request, ConstraintValidatorContext context) {
        if (request == null) return true;

        context.disableDefaultConstraintViolation();

        boolean rulesOk = validateRules(request.getTargetingRules(), context);
        boolean variantsOk = validateVariants(request.getVariants(), context);
        return rulesOk && variantsOk;
    }

    private boolean validateRules(List<Map<String, Object>> rules,
                                  ConstraintValidatorContext context) {
        if (rules == null || rules.isEmpty()) return true;

        if (rules.size() > MAX_RULES) {
            return fail(context, "targetingRules",
                    "At most " + MAX_RULES + " targeting rules are allowed");
        }

        boolean valid = true;
        for (int i = 0; i < rules.size(); i++) {
            Map<String, Object> rule = rules.get(i);
            String where = "targetingRules[" + i + "]";

            if (rule == null) {
                valid &= fail(context, "targetingRules", where + " must not be null");
                continue;
            }
            if (!isNonBlankText(rule.get("attribute"))) {
                valid &= fail(context, "targetingRules",
                        where + ": 'attribute' must be a non-blank string");
            }
            if (!isScalar(rule.get("value"))) {
                valid &= fail(context, "targetingRules",
                        where + ": 'value' is required and must be a string, number or boolean");
            }
            if (!isKnownOperator(rule.get("operator"))) {
                valid &= fail(context, "targetingRules",
                        where + ": 'operator' must be one of " + ALLOWED_OPERATORS);
            }
        }
        return valid;
    }

    private boolean validateVariants(List<Map<String, Object>> variants,
                                     ConstraintValidatorContext context) {
        if (variants == null || variants.isEmpty()) return true;

        if (variants.size() > MAX_VARIANTS) {
            return fail(context, "variants",
                    "At most " + MAX_VARIANTS + " variants are allowed");
        }

        boolean valid = true;
        Set<String> names = new HashSet<>();
        long total = 0;

        for (int i = 0; i < variants.size(); i++) {
            Map<String, Object> variant = variants.get(i);
            String where = "variants[" + i + "]";

            if (variant == null) {
                valid &= fail(context, "variants", where + " must not be null");
                continue;
            }

            Object name = variant.get("name");
            if (!isNonBlankText(name)) {
                valid &= fail(context, "variants",
                        where + ": 'name' must be a non-blank string");
            } else if (!names.add(((String) name).trim())) {
                valid &= fail(context, "variants",
                        where + ": variant names must be unique");
            }

            Object weight = variant.get("weight");
            if (!isWholeNumberBetween(weight, 0, 100)) {
                valid &= fail(context, "variants",
                        where + ": 'weight' must be a whole number from 0 to 100");
            } else {
                total += ((Number) weight).longValue();
            }
        }

        if (valid && total != 100) {
            valid = fail(context, "variants", "Variant weights must sum to exactly 100");
        }
        return valid;
    }

    private static boolean fail(ConstraintValidatorContext context,
                                String property,
                                String message) {
        context.buildConstraintViolationWithTemplate(message)
                .addPropertyNode(property)
                .addConstraintViolation();
        return false;
    }

    private static boolean isNonBlankText(Object value) {
        return value instanceof String text && !text.isBlank();
    }

    private static boolean isScalar(Object value) {
        if (value instanceof String text) return !text.isBlank();
        return value instanceof Number || value instanceof Boolean;
    }

    private static boolean isKnownOperator(Object value) {
        if (!(value instanceof String name)) return false;
        for (TargetingOperator operator : TargetingOperator.values()) {
            if (operator.name().equals(name)) return true;
        }
        return false;
    }

    private static boolean isWholeNumberBetween(Object value, int min, int max) {
        if (!(value instanceof Number number)) return false;
        double d = number.doubleValue();
        return d == Math.floor(d) && !Double.isInfinite(d) && d >= min && d <= max;
    }
}
