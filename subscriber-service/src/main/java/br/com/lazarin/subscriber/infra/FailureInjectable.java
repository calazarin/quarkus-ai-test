package br.com.lazarin.subscriber.infra;

import jakarta.interceptor.InterceptorBinding;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a REST resource method whose calls are subject to the configured
 * failure injection (spec S10): a call may be answered with an error status
 * without running the method, or be delayed before it runs.
 */
@InterceptorBinding
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
public @interface FailureInjectable {
}
