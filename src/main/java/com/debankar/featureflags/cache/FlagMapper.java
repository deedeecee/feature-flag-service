package com.debankar.featureflags.cache;

import com.debankar.featureflags.domain.Flag;
import com.debankar.featureflags.domain.TargetingOperator;
import com.debankar.featureflags.domain.TargetingRule;
import com.debankar.featureflags.domain.Variant;
import com.debankar.featureflags.persistence.FlagEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Maps persisted flags to the domain model.
 *
 * <p>The JSONB columns hold free-form maps, so this mapper is deliberately
 * tolerant: a malformed rule or variant is skipped and logged instead of
 * throwing. One bad row must never break evaluation or application startup.
 * Strict validation happens at the API boundary.
 */
@Component
public class FlagMapper {

    private static final Logger log = LoggerFactory.getLogger(FlagMapper.class);

    public Flag toDomain(FlagEntity entity) {
        Flag flag = new Flag();
        flag.setId(entity.getId());
        flag.setKey(entity.getKey());
        flag.setName(entity.getName());
        flag.setEnabled(entity.isEnabled());
        flag.setRolloutPercentage(entity.getRolloutPercentage());
        flag.setCreatedAt(entity.getCreatedAt());
        flag.setUpdatedAt(entity.getUpdatedAt());
        flag.setTargetingRules(
                parseTargetingRules(entity.getKey(), entity.getTargetingRules()));
        flag.setVariants(
                parseVariants(entity.getKey(), entity.getVariants()));
        return flag;
    }

    public FlagEntity toEntity(Flag flag) {
        FlagEntity entity = new FlagEntity();
        entity.setId(flag.getId());
        entity.setKey(flag.getKey());
        entity.setName(flag.getName());
        entity.setEnabled(flag.isEnabled());
        entity.setRolloutPercentage(flag.getRolloutPercentage());
        return entity;
    }

    private List<TargetingRule> parseTargetingRules(
            String flagKey, List<Map<String, Object>> raw) {
        if (raw == null || raw.isEmpty()) return Collections.emptyList();

        List<TargetingRule> rules = new ArrayList<>();
        for (Map<String, Object> map : raw) {
            TargetingRule rule = toRule(flagKey, map);
            if (rule != null) rules.add(rule);
        }
        return rules;
    }

    private TargetingRule toRule(String flagKey, Map<String, Object> map) {
        if (map == null) return skipRule(flagKey, "rule is null");

        String attribute = asText(map.get("attribute"));
        String value = asText(map.get("value"));
        String operatorName = asText(map.get("operator"));

        if (attribute == null || attribute.isBlank()) {
            return skipRule(flagKey, "missing attribute");
        }
        if (value == null) {
            return skipRule(flagKey, "missing value");
        }
        if (operatorName == null) {
            return skipRule(flagKey, "missing operator");
        }

        TargetingOperator operator;
        try {
            operator = TargetingOperator.valueOf(operatorName);
        } catch (IllegalArgumentException e) {
            return skipRule(flagKey, "unknown operator");
        }

        return new TargetingRule(attribute, operator, value);
    }

    private TargetingRule skipRule(String flagKey, String reason) {
        log.warn("Skipping malformed targeting rule on flag '{}': {}", flagKey, reason);
        return null;
    }

    private List<Variant> parseVariants(
            String flagKey, List<Map<String, Object>> raw) {
        if (raw == null || raw.isEmpty()) return Collections.emptyList();

        List<Variant> variants = new ArrayList<>();
        for (Map<String, Object> map : raw) {
            String name = map == null ? null : asText(map.get("name"));
            if (name == null || name.isBlank()) {
                log.warn("Skipping variant without a name on flag '{}'", flagKey);
                continue;
            }
            Variant variant = new Variant();
            variant.setName(name);
            if (map.get("weight") instanceof Number weight) {
                variant.setWeight(weight.intValue());
            }
            variants.add(variant);
        }
        return variants;
    }

    /** Accepts strings and scalar numbers/booleans; anything else is "absent". */
    private static String asText(Object value) {
        if (value instanceof String text) return text;
        if (value instanceof Number || value instanceof Boolean) return String.valueOf(value);
        return null;
    }
}
