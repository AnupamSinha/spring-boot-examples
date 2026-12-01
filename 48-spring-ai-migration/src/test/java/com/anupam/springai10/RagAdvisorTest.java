package com.anupam.springai10;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.anupam.springai10.config.SupportBotProperties;
import com.anupam.springai10.service.PolicyIngestionService;
import com.anupam.springai10.support.FakeEmbeddingModel;
import com.anupam.springai10.support.ScriptedChatModel;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.SimpleVectorStore;

/**
 * Retrieval with {@code SimpleVectorStore} and {@code QuestionAnswerAdvisor}, using a deterministic fake
 * embedding model.
 */
class RagAdvisorTest {

    private static final String REFUND = "Refunds are accepted within 30 days of delivery for unused items.";
    private static final String SHIPPING = "Standard shipping takes three to five business days.";

    private ScriptedChatModel model;
    private SimpleVectorStore store;

    @BeforeEach
    void setUp() {
        model = new ScriptedChatModel();
        store = SimpleVectorStore.builder(new FakeEmbeddingModel()).build();
        store.add(List.of(new Document(REFUND), new Document(SHIPPING)));
    }

    private ChatClient ragClient(int topK) {
        SearchRequest request = SearchRequest.builder().topK(topK).similarityThreshold(0.0).build();
        return ChatClient.builder(model)
                .defaultAdvisors(QuestionAnswerAdvisor.builder(store).searchRequest(request).build())
                .build();
    }

    @Test
    void retrievedContextIsInjectedIntoThePrompt() {
        model.reply("answer");

        ragClient(1).prompt().user("How many days for refunds after delivery?").call().content();

        String userText = ScriptedChatModel.userText(model.lastPrompt());
        assertThat(userText).contains("How many days for refunds after delivery?");
        assertThat(userText).contains(REFUND);
        assertThat(userText).doesNotContain(SHIPPING);
    }

    @Test
    void differentQuestionRetrievesDifferentChunk() {
        model.reply("answer");

        ragClient(1).prompt().user("How long does standard shipping take in business days?").call().content();

        String userText = ScriptedChatModel.userText(model.lastPrompt());
        assertThat(userText).contains(SHIPPING).doesNotContain(REFUND);
    }

    @Test
    void retrievedDocumentsAreExposedInTheResponseContext() {
        model.reply("answer");

        ChatClientResponse response = ragClient(1).prompt()
                .user("refunds after delivery").call().chatClientResponse();

        @SuppressWarnings("unchecked")
        List<Document> retrieved = (List<Document>) response.context().get(QuestionAnswerAdvisor.RETRIEVED_DOCUMENTS);
        assertThat(retrieved).hasSize(1);
        assertThat(retrieved.get(0).getText()).isEqualTo(REFUND);
    }

    @Test
    void topKControlsHowManyChunksAreInjected() {
        model.reply("answer");

        ragClient(2).prompt().user("refunds after delivery").call().content();

        String userText = ScriptedChatModel.userText(model.lastPrompt());
        assertThat(userText).contains(REFUND).contains(SHIPPING);
    }

    @Test
    void runtimeFilterExpressionCanRestrictRetrieval() {
        SimpleVectorStore filtered = SimpleVectorStore.builder(new FakeEmbeddingModel()).build();
        filtered.add(List.of(
                new Document(REFUND, java.util.Map.of("type", "policy")),
                new Document("Refunds blog post, not binding.", java.util.Map.of("type", "blog"))));
        model.reply("answer");
        ChatClient client = ChatClient.builder(model)
                .defaultAdvisors(QuestionAnswerAdvisor.builder(filtered)
                        .searchRequest(SearchRequest.builder().topK(5).similarityThreshold(0.0).build()).build())
                .build();

        client.prompt().user("refunds").advisors(a -> a.param(QuestionAnswerAdvisor.FILTER_EXPRESSION, "type == 'policy'"))
                .call().content();

        String userText = ScriptedChatModel.userText(model.lastPrompt());
        assertThat(userText).contains(REFUND).doesNotContain("not binding");
    }

    @Test
    void ingestionLoadsSplitsAndIsIdempotent() {
        SimpleVectorStore empty = SimpleVectorStore.builder(new FakeEmbeddingModel()).build();
        PolicyIngestionService ingestion = new PolicyIngestionService(empty,
                new SupportBotProperties(new SupportBotProperties.Memory(20), new SupportBotProperties.Rag(4, 0.0),
                        false, "classpath:policies/*.txt"));

        int first = ingestion.ingest();
        int second = ingestion.ingest();

        assertThat(first).isGreaterThanOrEqualTo(2);
        assertThat(second).isEqualTo(first);
        List<Document> all = empty.similaritySearch(
                SearchRequest.builder().query("policy").topK(100).similarityThreshold(0.0).build());
        assertThat(all).hasSize(first);
        assertThat(all).extracting(Document::getText)
                .anyMatch(t -> t.contains("30 days"))
                .anyMatch(t -> t.contains("business days"));
    }
}
