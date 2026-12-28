package com.asthor.coreservice.dto.validation;

import com.asthor.coreservice.domain.enums.AssetStatus;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Rejects {@code DECOMMISSIONED}: decommissioning has its own operation. Null is left to {@code @NotNull}. */
@Documented
@Constraint(validatedBy = AssignableAssetStatus.Validator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface AssignableAssetStatus {

    String message() default "DECOMMISSIONED is not allowed, use the decommission operation";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<AssignableAssetStatus, AssetStatus> {

        @Override
        public boolean isValid(AssetStatus value, ConstraintValidatorContext context) {
            return value != AssetStatus.DECOMMISSIONED;
        }
    }
}
