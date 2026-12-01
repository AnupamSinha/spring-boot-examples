# Local LLMs — Spring Boot + Ollama
Reference example: chat, structured output, tool calling, memory and RAG against a local Ollama server with Spring AI, plus a local-first router with an optional cloud fallback.

## Features
- Chat and Server-Sent Events streaming against a local model
- Structured output: extract an InvoiceData record from free text
- Tool calling with a tools-capable model (default llama3.1:8b)
- Conversation memory trimmed to a token budget that fits inside num_ctx
- Local RAG with nomic-embed-text embeddings in an in-memory SimpleVectorStore
- Hybrid router: local first, optional cloud fallback on failure or timeout (cloud is off by default)
- Ollama health indicator (calls /api/tags) and a startup check for missing models

This is reference code for the blog post, not a production service.

## Tech Stack
- Java 21, Spring Boot 3.5.0
- Spring AI 1.0.9 (Ollama starter)
- Ollama

## Running
```bash
ollama serve                    # or: docker compose up -d
ollama pull llama3.1:8b
ollama pull nomic-embed-text
mvn spring-boot:run
mvn test                        # no Ollama needed
```
Override defaults with OLLAMA_URL, LLM_CHAT_MODEL and LLM_TOOLS_MODEL. The cloud fallback is enabled with LLM_CLOUD_ENABLED=true plus LLM_CLOUD_BASE_URL, LLM_CLOUD_MODEL and LLM_CLOUD_API_KEY from the environment. No keys are stored in the project.

## Endpoints
| Endpoint | Description |
|----------|-------------|
| POST /api/chat | Single chat completion |
| GET /api/chat/stream | Streaming chat (SSE) |
| POST /api/conversations/{id}/messages | Chat with per-conversation memory |
| POST /api/extract/invoice | Structured output into a record |
| POST /api/tools/orders | Tool-calling order assistant |
| POST /api/rag/documents | Add documents to the vector store |
| POST /api/rag/ask | Answer from retrieved documents |
| POST /api/route | Local-first router, optional cloud fallback |
| GET /actuator/health | Includes the Ollama health indicator |

## Testing
Tests use a scripted fake chat model, a hash-based fake embedding model and a fake Ollama HTTP server. No real Ollama call was made in testing. One integration test runs only when a real Ollama server is reachable and is skipped otherwise.

## Blog Post
[https://anupamsinha.github.io/posts/running-llms-locally-ollama-spring-ai/](https://anupamsinha.github.io/posts/running-llms-locally-ollama-spring-ai/)
