package com.asthor.coreservice.dto.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import jakarta.validation.ReportAsSingleViolation;
import jakarta.validation.constraints.Pattern;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Rejects text that PostgreSQL cannot keep as sent: the null character (U+0000) and unpaired surrogates
 * (U+D800 to U+DFFF), which the driver would store as {@code ?}. Surrogate pairs are one code point and pass.
 */
@Documented
@Constraint(validatedBy = {})
@Pattern(regexp = "[^\\x00\\x{D800}-\\x{DFFF}]*")
@ReportAsSingleViolation
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface StorableText {

    String message() default "Null characters and unpaired surrogates are not allowed";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
