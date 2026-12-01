package com.anupam.springai10;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import com.anupam.springai10.service.SupportBot;
import com.anupam.springai10.support.ScriptedChatModel;
import com.anupam.springai10.support.WithFakeModels;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

/**
 * The full context starts under the test profile without an API key and without a provider.
 */
@WithFakeModels
class ContextStartupTest {

    @Autowired
    private ApplicationContext context;

    @Test
    void contextStartsWithoutAnyProviderOrKey() {
        assertThat(context.getBeansOfType(OpenAiChatModel.class)).isEmpty();
        assertThat(context.getBeansOfType(OpenAiEmbeddingModel.class)).isEmpty();
        assertThat(context.getBean(ChatModel.class)).isInstanceOf(ScriptedChatModel.class);
        assertThat(context.getBean(EmbeddingModel.class)).isNotNull();
        assertThat(context.getBean(VectorStore.class)).isNotNull();
        assertThat(context.getBean(SupportBot.class)).isNotNull();
    }

    @Test
    void defaultsOfOneClientDoNotLeakIntoAnother() {
        ScriptedChatModel model = (ScriptedChatModel) context.getBean(ChatModel.class);
        model.reset();
        model.reply("plain").reply("support");
        ChatClient plain = context.getBean("plainChatClient", ChatClient.class);
        ChatClient support = context.getBean("supportChatClient", ChatClient.class);

        plain.prompt().user("hello").call().content();
        support.prompt().user("hello").advisors(a -> a.param(ChatMemory.CONVERSATION_ID, "leak-check"))
                .call().content();

        var plainOptions = (ToolCallingChatOptions) model.prompts().get(0).getOptions();
        var supportOptions = (ToolCallingChatOptions) model.prompts().get(1).getOptions();
        assertThat(plainOptions.getToolCallbacks()).isEmpty();
        assertThat(supportOptions.getToolCallbacks()).hasSize(1);
        assertThat(model.prompts().get(0).getInstructions()).hasSize(2); // system + user
    }

    @Test
    void threeNamedChatClientsExist() {
        Map<String, ChatClient> clients = context.getBeansOfType(ChatClient.class);
        assertThat(clients).containsOnlyKeys("supportChatClient", "policyChatClient", "plainChatClient");
    }
}
