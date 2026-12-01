# Spring AI 1.0 GA Support Bot
A small support bot on Spring AI 1.0.0 (GA) that shows the 1.0 idioms side by side with the milestone-era code they replace. Each class carries comments on what changed. The bot answers order questions with a tool, keeps per-conversation memory, triages messages into a typed record, and answers policy questions from retrieved documents.

**No real LLM call was made in testing.** All tests use a scripted fake `ChatModel` and a deterministic fake `EmbeddingModel`. They need no API key and no network. Behavior against a real OpenAI model (answer quality, tool selection by the model, real embedding similarity) is untested.

## Features
- `ChatClient` built from the auto-configured `ChatClient.Builder` with defaults for system prompt, advisors and tools (three clients, each with its own builder)
- `@Tool` / `@ToolParam` methods registered with `defaultTools(...)`; replaces the removed `FunctionCallback` beans
- Structured output with `.entity(TicketSummary.class)` and `ParameterizedTypeReference`, with a bounded retry that only covers parse failures
- Chat memory: `MessageWindowChatMemory` over a `ChatMemoryRepository`, used through `MessageChatMemoryAdvisor`, conversation ID passed on every call through `ChatMemory.CONVERSATION_ID`
- A custom logging advisor on the `CallAdvisor` API, with explicit ordering relative to the memory advisor
- RAG with `QuestionAnswerAdvisor` over a `SimpleVectorStore` built with a builder; documents loaded with `TextReader`, split with `TokenTextSplitter`, re-ingestion is idempotent
- `spring.ai.model.*` provider toggles and `spring.ai.openai.chat.options.*` property paths, with a test that shows a legacy key is silently ignored
- `GET /api/support/model` reports the default chat options of the active model, to catch a silently ignored setting

## Tech Stack
| Component | Version |
|-----------|---------|
| Java | 21 |
| Spring Boot | 3.5.0 |
| Spring AI | 1.0.0 (`spring-ai-bom` 1.0.0, GA, on Maven Central) |
| Starter | `spring-ai-starter-model-openai` |
| Extra artifacts | `spring-ai-vector-store` (`SimpleVectorStore`), `spring-ai-advisors-vector-store` (`QuestionAnswerAdvisor`) |
| Tests | JUnit 5, AssertJ, MockMvc, `ApplicationContextRunner` |

## Running
```bash
# The key is read from the environment. Never put it in a file.
export OPENAI_API_KEY=...

# Run the application (embeds the policy files at startup, which calls the embedding API)
mvn spring-boot:run

# Skip the startup embedding call
mvn spring-boot:run -Dspring-boot.run.arguments=--supportbot.ingest-on-startup=false

# Run the tests (no key, no network)
mvn test
```
Without `OPENAI_API_KEY` the default configuration fails at startup with "OpenAI API key must be set". The tests use the `test` profile, which sets `spring.ai.model.chat`, `embedding`, `image`, `audio.*` and `moderation` to `none` and supplies the fake models as beans.

## Endpoints
| Method | Endpoint | Description |
|--------|----------|-------------|
| POST | /api/support/chat | `{"conversationId":"optional","message":"Where is ORD-1042?"}`; the reply contains the conversation ID to reuse |
| POST | /api/support/summarize | `{"text":"..."}` returns a `TicketSummary`; 502 if the model reply cannot be parsed |
| POST | /api/support/policy | `{"text":"What is the refund window?"}` answers from retrieved policy chunks |
| POST | /api/support/policy/reload | Re-reads and re-embeds the policy files |
| GET | /api/support/model | Default model name and temperature of the active chat model |

The endpoints have no authentication. In a real service, derive the conversation ID from the authenticated user instead of accepting it from the client.

## What changed from milestone-era code
| Area | Milestone-era | 1.0 GA (this module) |
|------|---------------|----------------------|
| Starter | `spring-ai-openai-spring-boot-starter` | `spring-ai-starter-model-openai` |
| Embeddings | `EmbeddingClient` | `EmbeddingModel` |
| Tools | `FunctionCallback` bean, `defaultFunctions(...)` | `@Tool` methods, `defaultTools(...)` / `tools(...)` |
| Memory | `new InMemoryChatMemory()`, manual message lists | `MessageWindowChatMemory` + `ChatMemoryRepository` + `MessageChatMemoryAdvisor` |
| Advisors | older advisor types | `CallAdvisor` with `ChatClientRequest` / `CallAdvisorChain` |
| RAG advisor | n/a | `QuestionAnswerAdvisor` in `org.springframework.ai.chat.client.advisor.vectorstore`, artifact `spring-ai-advisors-vector-store` |
| Vector store | constructors | builders, e.g. `SimpleVectorStore.builder(embeddingModel).build()` |
| Chat settings | `spring.ai.openai.chat.model` | `spring.ai.openai.chat.options.model` |
| Provider switch | `spring.ai.openai.chat.enabled` | `spring.ai.model.chat=openai` (or `none`) |

## Notes on versions
- The module pins Spring AI **1.0.0**. Behavior differs in later patch releases. For example, `ChatMemory.DEFAULT_CONVERSATION_ID` exists in 1.0.0 to 1.0.6 and an omitted conversation ID falls back to one shared `"default"` conversation. From 1.0.7 the constant is gone, and the current upgrade notes say a missing ID throws `IllegalArgumentException` and that `MessageChatMemoryAdvisor.Builder.conversationId(...)` was removed. This module always passes the ID, which works on both. Two tests (`callWithoutConversationIdFallsBackToTheSharedDefaultConversation` and `builderLevelConversationIdIsTheFallbackAndTheCallParameterOverridesIt`) document the 1.0.0 behavior and will not compile or pass on 1.0.7 and later.
- `MessageWindowChatMemory` on 1.0.0 evicts by message count, so a window can cut a turn in half (`evictionCountsMessagesNotWholeTurns`).
- The reference docs now describe 2.x. Check the version selector before relying on a page.

## legacy-notes
The package `legacy-notes` is intentionally README-only, because milestone code does not compile against 1.0 GA. These are the milestone-era patterns this module replaced, as text:

```text
// Milestone-era (does not compile on 1.0 GA)
private final ChatMemory chatMemory = new InMemoryChatMemory();
ChatClient.builder(chatModel).defaultFunctions(orderLookup).build();
chatMemory.add(conversationId, new UserMessage(question));
chatClient.prompt().messages(chatMemory.get(conversationId, 20)).call().content();
```

```text
# Milestone-era properties (accepted by Boot, ignored by 1.0 GA)
spring.ai.openai.chat.model: gpt-4
spring.ai.openai.chat.temperature: 0.3
spring.ai.openai.chat.enabled: true
```

The 1.0 GA equivalents are in `SupportBotConfig`, `SupportBot` and `application.yml`.

## Blog Post
Full walkthrough: [Spring AI 1.0 GA Migration Guide](https://anupamsinha.github.io/posts/spring-ai-1.0-ga-migration-guide/)
