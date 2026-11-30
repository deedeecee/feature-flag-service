package com.debankar.featureflags.cache;

import com.debankar.featureflags.domain.Flag;
import com.debankar.featureflags.domain.TargetingOperator;
import com.debankar.featureflags.domain.TargetingRule;
import com.debankar.featureflags.persistence.FlagEntity;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class FlagMapperTest {

    private final FlagMapper mapper = new FlagMapper();

    @Test
    void toDomainMapsAllScalarFields() {
        FlagEntity entity = new FlagEntity();
        entity.setId(UUID.randomUUID());
        entity.setKey("checkout-v2");
        entity.setName("Checkout V2");
        entity.setEnabled(true);
        entity.setRolloutPercentage(50);

        Flag flag = mapper.toDomain(entity);

        assertThat(flag.getKey()).isEqualTo("checkout-v2");
        assertThat(flag.isEnabled()).isTrue();
        assertThat(flag.getRolloutPercentage()).isEqualTo(50);
    }

    @Test
    void toDomainParsesTargetingRulesFromRawMaps() {
        FlagEntity entity = new FlagEntity();
        entity.setTargetingRules(List.of(
                Map.of("attribute", "plan", "operator", "EQUALS", "value", "enterprise")
        ));

        Flag flag = mapper.toDomain(entity);

        assertThat(flag.getTargetingRules()).hasSize(1);
        TargetingRule rule = flag.getTargetingRules().get(0);
        assertThat(rule.getAttribute()).isEqualTo("plan");
        assertThat(rule.getOperator()).isEqualTo(TargetingOperator.EQUALS);
        assertThat(rule.getValue()).isEqualTo("enterprise");
    }

    @Test
    void toDomainParsesVariantsFromRawMaps() {
        FlagEntity entity = new FlagEntity();
        entity.setVariants(List.of(
                Map.of("name", "control", "weight", 50),
                Map.of("name", "treatment", "weight", 50)
        ));

        Flag flag = mapper.toDomain(entity);

        assertThat(flag.getVariants()).hasSize(2);
        assertThat(flag.getVariants().get(0).getName()).isEqualTo("control");
        assertThat(flag.getVariants().get(0).getWeight()).isEqualTo(50);
    }

    @Test
    void toDomainReturnsEmptyListsWhenRawIsNullOrEmpty() {
        FlagEntity entity = new FlagEntity();
        entity.setTargetingRules(null);
        entity.setVariants(List.of());

        Flag flag = mapper.toDomain(entity);

        assertThat(flag.getTargetingRules()).isEmpty();
        assertThat(flag.getVariants()).isEmpty();
    }

    @Test
    void toEntityMapsScalarFieldsBack() {
        Flag flag = new Flag(UUID.randomUUID(), "checkout-v2", "Checkout V2",
                true, 75, List.of(), List.of(),
                OffsetDateTime.now(), OffsetDateTime.now());

        FlagEntity entity = mapper.toEntity(flag);

        assertThat(entity.getKey()).isEqualTo("checkout-v2");
        assertThat(entity.isEnabled()).isTrue();
        assertThat(entity.getRolloutPercentage()).isEqualTo(75);
    }

    @Test
    void toDomainSkipsRulesWithAnUnknownOperatorInsteadOfThrowing() {
        FlagEntity entity = new FlagEntity();
        entity.setKey("bad-op");
        entity.setTargetingRules(List.of(
                Map.of("attribute", "plan", "operator", "EQUAL", "value", "pro"),
                Map.of("attribute", "plan", "operator", "EQUALS", "value", "pro")));

        Flag flag = mapper.toDomain(entity);

        assertThat(flag.getTargetingRules()).hasSize(1);
        assertThat(flag.getTargetingRules().get(0).getOperator()).isEqualTo(TargetingOperator.EQUALS);
    }

    @Test
    void toDomainSkipsRulesMissingAttributeOperatorOrValue() {
        FlagEntity entity = new FlagEntity();
        entity.setKey("incomplete");
        entity.setTargetingRules(List.of(
                Map.of("operator", "EQUALS", "value", "pro"),
                Map.of("attribute", "plan", "value", "pro"),
                Map.of("attribute", "plan", "operator", "EQUALS")));

        assertThat(mapper.toDomain(entity).getTargetingRules()).isEmpty();
    }

    @Test
    void toDomainAcceptsNumericRuleValues() {
        FlagEntity entity = new FlagEntity();
        entity.setTargetingRules(List.of(
                Map.of("attribute", "age", "operator", "GREATER_THAN", "value", 18)));

        Flag flag = mapper.toDomain(entity);

        assertThat(flag.getTargetingRules()).hasSize(1);
        assertThat(flag.getTargetingRules().get(0).getValue()).isEqualTo("18");
    }

    @Test
    void toDomainSkipsVariantsWithoutAName() {
        FlagEntity entity = new FlagEntity();
        entity.setVariants(List.of(
                Map.of("weight", 50),
                Map.of("name", "control", "weight", 50)));

        Flag flag = mapper.toDomain(entity);

        assertThat(flag.getVariants()).hasSize(1);
        assertThat(flag.getVariants().get(0).getName()).isEqualTo("control");
    }
}
