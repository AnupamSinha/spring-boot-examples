package com.anupam.ollama.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.anupam.ollama.support.ScriptedChatModel;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.ollama.api.OllamaOptions;

class GenerationOptionsTest {

    @Test
    void mapsEveryFieldToTheOllamaOption() {
        OllamaOptions o = new GenerationOptions(0.0, 10, "10m").toOllamaOptions();

        assertThat(o.getTemperature()).isEqualTo(0.0);
        assertThat(o.getNumPredict()).isEqualTo(10);
        assertThat(o.getKeepAlive()).isEqualTo("10m");
    }

    @Test
    void leavesUnsetFieldsNullSoConfiguredDefaultsApply() {
        OllamaOptions o = GenerationOptions.none().toOllamaOptions();

        assertThat(o.getTemperature()).isNull();
        assertThat(o.getNumPredict()).isNull();
        assertThat(o.getKeepAlive()).isNull();
        assertThat(o.getModel()).isNull();
        assertThat(o.getNumCtx()).isNull();
    }

    @Test
    void chatServicePassesOptionsToTheModelPrompt() {
        ScriptedChatModel model = ScriptedChatModel.replying("ok");
        ChatService service = new ChatService(ChatClient.builder(model));

        service.ask("hi", new GenerationOptions(0.2, 7, "5m"));

        assertThat(model.lastPrompt().getOptions()).isInstanceOf(OllamaOptions.class);
        OllamaOptions sent = (OllamaOptions) model.lastPrompt().getOptions();
        assertThat(sent.getTemperature()).isEqualTo(0.2);
        assertThat(sent.getNumPredict()).isEqualTo(7);
        assertThat(sent.getKeepAlive()).isEqualTo("5m");
    }
}
