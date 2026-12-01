package com.anupam.ollama.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.anupam.ollama.config.LlmProperties.StartupCheck.Mode;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;

class ModelCheckTest {

    /** A tags client that returns a fixed list or throws, without any HTTP. */
    static class FakeTags extends OllamaTagsClient {
        final List<String> models;
        final boolean unreachable;
        final AtomicInteger calls = new AtomicInteger();

        FakeTags(List<String> models, boolean unreachable) {
            super(null);
            this.models = models;
            this.unreachable = unreachable;
        }

        @Override
        public List<String> installedModels() {
            calls.incrementAndGet();
            if (unreachable) {
                throw new IllegalStateException("Connection refused");
            }
            return models;
        }
    }

    private static final String URL = "http://localhost:11434";

    private ModelCheckRunner runner(FakeTags tags, Mode mode, String... required) {
        return new ModelCheckRunner(tags, new RequiredModels(List.of(required)), URL, mode);
    }

    @Test
    void namesWithoutATagMeanLatest() {
        assertThat(ModelAvailability.normalize("nomic-embed-text")).isEqualTo("nomic-embed-text:latest");
        assertThat(ModelAvailability.normalize("llama3.1:8b")).isEqualTo("llama3.1:8b");
        assertThat(ModelAvailability.missing(List.of("nomic-embed-text:latest"), List.of("nomic-embed-text")))
                .isEmpty();
    }

    @Test
    void aTaggedVariantDoesNotSatisfyADifferentTag() {
        assertThat(ModelAvailability.missing(List.of("llama3.1:8b"), List.of("llama3.1:70b", "llama3.1")))
                .containsExactly("llama3.1:70b", "llama3.1");
    }

    @Test
    void passesWhenEverythingIsInstalled() {
        FakeTags tags = new FakeTags(List.of("llama3.1:8b", "nomic-embed-text:latest"), false);

        assertThat(runner(tags, Mode.FAIL, "llama3.1:8b", "nomic-embed-text").findProblem()).isNull();
        assertThatCode(() -> runner(tags, Mode.FAIL, "llama3.1:8b").run(new DefaultApplicationArguments()))
                .doesNotThrowAnyException();
    }

    @Test
    void failModeThrowsWithTheExactPullCommand() {
        FakeTags tags = new FakeTags(List.of("llama3.1:8b"), false);

        assertThatThrownBy(() -> runner(tags, Mode.FAIL, "llama3.1:8b", "nomic-embed-text")
                .run(new DefaultApplicationArguments()))
                .isInstanceOf(ModelCheckException.class)
                .hasMessageContaining("ollama pull nomic-embed-text")
                .hasMessageContaining(URL)
                .hasMessageContaining("llama3.1:8b");   // listed under installed models
    }

    @Test
    void failModeExplainsHowToStartOllamaWhenItIsUnreachable() {
        FakeTags tags = new FakeTags(List.of(), true);

        assertThatThrownBy(() -> runner(tags, Mode.FAIL, "llama3.1:8b").run(new DefaultApplicationArguments()))
                .isInstanceOf(ModelCheckException.class)
                .hasMessageContaining("Cannot reach Ollama")
                .hasMessageContaining("ollama serve");
    }

    @Test
    void warnModeDoesNotThrow() {
        FakeTags tags = new FakeTags(List.of(), true);

        assertThatCode(() -> runner(tags, Mode.WARN, "llama3.1:8b").run(new DefaultApplicationArguments()))
                .doesNotThrowAnyException();
        assertThat(tags.calls).hasValue(1);
    }

    @Test
    void offModeDoesNotEvenCallOllama() {
        FakeTags tags = new FakeTags(List.of(), true);

        runner(tags, Mode.OFF, "llama3.1:8b").run(new DefaultApplicationArguments());

        assertThat(tags.calls).hasValue(0);
    }
}
