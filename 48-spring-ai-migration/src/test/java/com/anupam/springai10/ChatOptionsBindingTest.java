package com.anupam.springai10;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.model.openai.autoconfigure.OpenAiChatAutoConfiguration;
import org.springframework.ai.model.openai.autoconfigure.OpenAiChatProperties;
import org.springframework.ai.model.tool.autoconfigure.ToolCallingAutoConfiguration;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.retry.autoconfigure.SpringAiRetryAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.web.client.RestClientAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * Checks which {@code spring.ai.openai.chat.*} keys bind in 1.0 GA.
 *
 * <p>The OpenAI auto-configuration is started with a dummy key. The key is never used because no request
 * is sent. The test verifies the configured model through the model's default options, which is the way
 * to notice that a legacy key was silently ignored.
 */
class ChatOptionsBindingTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    OpenAiChatAutoConfiguration.class,
                    ToolCallingAutoConfiguration.class,
                    SpringAiRetryAutoConfiguration.class,
                    RestClientAutoConfiguration.class))
            .withPropertyValues("spring.ai.openai.api-key=dummy-not-a-real-key");

    @Test
    void optionsKeysBindToTheModelDefaults() {
        runner.withPropertyValues(
                        "spring.ai.openai.chat.options.model=gpt-4o",
                        "spring.ai.openai.chat.options.temperature=0.3",
                        "spring.ai.openai.chat.options.max-tokens=500")
                .run(context -> {
                    assertThat(context).hasSingleBean(OpenAiChatModel.class);
                    ChatOptions options = context.getBean(OpenAiChatModel.class).getDefaultOptions();
                    assertThat(options.getModel()).isEqualTo("gpt-4o");
                    assertThat(options.getTemperature()).isEqualTo(0.3);
                    assertThat(options.getMaxTokens()).isEqualTo(500);
                });
    }

    @Test
    void legacyKeysWithoutOptionsAreSilentlyIgnored() {
        runner.withPropertyValues(
                        "spring.ai.openai.chat.model=gpt-4o",
                        "spring.ai.openai.chat.temperature=0.9")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    ChatOptions options = context.getBean(OpenAiChatModel.class).getDefaultOptions();
                    // The application starts, but the provider default applies.
                    assertThat(options.getModel()).isEqualTo(OpenAiChatProperties.DEFAULT_CHAT_MODEL);
                    assertThat(options.getModel()).isEqualTo("gpt-4o-mini");
                    assertThat(options.getTemperature()).isNotEqualTo(0.9);
                });
    }

    @Test
    void modelToggleNoneDisablesTheProvider() {
        runner.withPropertyValues("spring.ai.model.chat=none")
                .run(context -> assertThat(context).doesNotHaveBean(OpenAiChatModel.class));
    }

    @Test
    void modelToggleOpenaiEnablesTheProvider() {
        runner.withPropertyValues("spring.ai.model.chat=openai")
                .run(context -> assertThat(context).hasSingleBean(OpenAiChatModel.class));
    }

    @Test
    void modelToggleForAnotherProviderDisablesOpenai() {
        runner.withPropertyValues("spring.ai.model.chat=ollama")
                .run(context -> assertThat(context).doesNotHaveBean(OpenAiChatModel.class));
    }
}
