package com.anupam.ollama.rag;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Vector store configuration. {@link SimpleVectorStore} keeps vectors in memory and loses them on restart. To
 * use PostgreSQL with pgvector instead, add the pgvector starter, remove this bean and set the store's
 * {@code dimensions} to the embedding model's output size.
 */
@Configuration
public class RagConfig {

    /**
     * Creates the in-memory vector store.
     *
     * @param embeddingModel the embedding model used for documents and queries
     * @return the vector store
     */
    @Bean
    public VectorStore vectorStore(EmbeddingModel embeddingModel) {
        return SimpleVectorStore.builder(embeddingModel).build();
    }
}
