package com.aprovaflow.auth;

import io.swagger.v3.oas.annotations.Parameter;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Injeta o {@link java.util.UUID} do Estudante autenticado extraído exclusivamente da claim {@code sub}
 * do Bearer JWT validado no {@code SecurityContext}. Nunca lê query params, headers ou body.
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Parameter(hidden = true)
public @interface CurrentUserId {}
