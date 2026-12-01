package com.anupam.springai10.service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import com.anupam.springai10.config.SupportBotProperties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.TextReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Service;

/**
 * Loads policy text files, splits them into chunks and writes them to the vector store.
 *
 * <p>The pipeline types are unchanged in 1.0 GA: a {@code DocumentReader} is a supplier of documents,
 * a {@code DocumentTransformer} such as {@link TokenTextSplitter} is applied with {@code apply(...)}
 * and a {@code VectorStore} is a {@code DocumentWriter}.
 */
@Service
public class PolicyIngestionService {

    private static final Logger log = LoggerFactory.getLogger(PolicyIngestionService.class);

    private final VectorStore vectorStore;
    private final SupportBotProperties properties;
    private final List<String> ingestedIds = new ArrayList<>();

    /**
     * Creates the service.
     *
     * @param vectorStore the target store
     * @param properties the application settings
     */
    public PolicyIngestionService(VectorStore vectorStore, SupportBotProperties properties) {
        this.vectorStore = vectorStore;
        this.properties = properties;
    }

    /**
     * Reads, splits and stores the policy documents.
     *
     * <p>Calling this again first deletes the chunks written by the previous call, so repeated calls do
     * not store every chunk twice. {@code VectorStore.delete} returns nothing and throws on failure.
     *
     * @return the number of chunks written
     */
    public synchronized int ingest() {
        if (!ingestedIds.isEmpty()) {
            vectorStore.delete(List.copyOf(ingestedIds));
            ingestedIds.clear();
        }
        List<Document> chunks = new ArrayList<>();
        TokenTextSplitter splitter = TokenTextSplitter.builder().withChunkSize(200).build();
        for (Resource resource : resolvePolicyFiles()) {
            List<Document> pages = new TextReader(resource).get();
            chunks.addAll(splitter.apply(pages));
        }
        if (chunks.isEmpty()) {
            return 0;
        }
        vectorStore.add(chunks);
        chunks.forEach(chunk -> ingestedIds.add(chunk.getId()));
        log.info("Ingested {} policy chunks", chunks.size());
        return chunks.size();
    }

    private Resource[] resolvePolicyFiles() {
        try {
            return new PathMatchingResourcePatternResolver().getResources(properties.policyLocation());
        }
        catch (IOException ex) {
            throw new IllegalStateException("Cannot read policy files from " + properties.policyLocation(), ex);
        }
    }
}
