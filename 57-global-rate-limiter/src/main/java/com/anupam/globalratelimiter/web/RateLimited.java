package com.anupam.globalratelimiter.web;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Applies a named policy (defined under {@code rate-limiter.policies}) to a controller method
 * or to every method of a controller class. A method annotation wins over a class annotation.
 *
 * @author Anupam
 */
@Documented
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RateLimited {

    /**
     * Name of the policy in {@code rate-limiter.policies}.
     *
     * @return the policy name
     */
    String value();
}
