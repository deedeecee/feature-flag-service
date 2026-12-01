package com.debankar.featureflags.api.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Class-level constraint for a flag request: validates the free-form
 * targeting rules and variants so an invalid definition is rejected with a 400
 * before it is stored.
 */
@Documented
@Constraint(validatedBy = FlagDefinitionValidator.class)
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidFlagDefinition {

    String message() default "Invalid flag definition";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
