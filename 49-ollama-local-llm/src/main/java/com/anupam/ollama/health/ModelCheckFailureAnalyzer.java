package com.anupam.ollama.health;

import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;

/**
 * Prints the model check failure as a startup report without a stack trace. Registered in
 * {@code META-INF/spring.factories}.
 */
public class ModelCheckFailureAnalyzer extends AbstractFailureAnalyzer<ModelCheckException> {

    @Override
    protected FailureAnalysis analyze(Throwable rootFailure, ModelCheckException cause) {
        return new FailureAnalysis(cause.getMessage(),
                "Run the commands above, or start anyway with LLM_STARTUP_CHECK=warn (or off).", cause);
    }
}
