package com.anupam.ollama.health;

import com.anupam.ollama.config.LlmProperties.StartupCheck.Mode;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;

/**
 * Checks at startup that Ollama is reachable and that the required models are installed. In {@code FAIL} mode a
 * problem stops the application with a message that says what to run.
 */
public class ModelCheckRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ModelCheckRunner.class);

    private final OllamaTagsClient tagsClient;
    private final RequiredModels required;
    private final String baseUrl;
    private final Mode mode;

    /**
     * Creates the runner.
     *
     * @param tagsClient client for {@code /api/tags}
     * @param required   models the application needs
     * @param baseUrl    the Ollama URL
     * @param mode       what to do on a problem
     */
    public ModelCheckRunner(OllamaTagsClient tagsClient, RequiredModels required, String baseUrl, Mode mode) {
        this.tagsClient = tagsClient;
        this.required = required;
        this.baseUrl = baseUrl;
        this.mode = mode;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (mode == Mode.OFF) {
            log.info("Ollama startup check is off");
            return;
        }
        String problem = findProblem();
        if (problem == null) {
            log.info("Ollama at {} has all required models: {}", baseUrl, required.names());
            return;
        }
        if (mode == Mode.FAIL) {
            throw new ModelCheckException(problem);
        }
        log.warn(problem);
    }

    /**
     * Runs the check.
     *
     * @return a description of the problem, or null if everything is available
     */
    String findProblem() {
        List<String> installed;
        try {
            installed = tagsClient.installedModels();
        } catch (RuntimeException e) {
            return ModelAvailability.unreachableMessage(baseUrl, e.getClass().getSimpleName() + ": "
                    + e.getMessage());
        }
        List<String> missing = ModelAvailability.missing(installed, required.names());
        return missing.isEmpty() ? null : ModelAvailability.missingMessage(baseUrl, missing, installed);
    }
}
