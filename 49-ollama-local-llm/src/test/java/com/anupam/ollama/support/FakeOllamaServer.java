package com.anupam.ollama.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A minimal in-process imitation of the Ollama HTTP API on a loopback port. It exists to check what the real
 * Spring AI Ollama classes put on the wire and how they read responses. It is not a model and says nothing
 * about real Ollama behaviour beyond the request and response shapes it was written against.
 */
public class FakeOllamaServer {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** One request seen by the server. */
    public record Seen(String method, String path, JsonNode body) {
    }

    private final HttpServer server;
    private final List<Seen> seen = new CopyOnWriteArrayList<>();
    private volatile List<String> installedModels = List.of("llama3.1:8b", "nomic-embed-text:latest");

    public FakeOllamaServer() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.createContext("/api/tags", this::tags);
        server.createContext("/api/chat", this::chat);
        server.createContext("/api/embed", this::embed);
        server.start();
    }

    public String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public void stop() {
        server.stop(0);
    }

    public void reset() {
        seen.clear();
    }

    public void setInstalledModels(List<String> models) {
        this.installedModels = models;
    }

    public List<Seen> requests(String path) {
        return seen.stream().filter(s -> s.path().equals(path)).toList();
    }

    private Seen record(HttpExchange ex) throws IOException {
        String raw = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        JsonNode body = raw.isBlank() ? null : JSON.readTree(raw);
        Seen s = new Seen(ex.getRequestMethod(), ex.getRequestURI().getPath(), body);
        seen.add(s);
        return s;
    }

    private void tags(HttpExchange ex) throws IOException {
        record(ex);
        List<String> entries = new ArrayList<>();
        for (String m : installedModels) {
            entries.add("{\"name\":\"" + m + "\",\"model\":\"" + m + "\",\"size\":1,\"digest\":\"d\"}");
        }
        send(ex, "application/json", "{\"models\":[" + String.join(",", entries) + "]}");
    }

    private void embed(HttpExchange ex) throws IOException {
        Seen s = record(ex);
        List<String> vectors = new ArrayList<>();
        for (JsonNode input : s.body().path("input")) {
            float[] v = HashEmbeddingModel.vector(input.asText());
            StringBuilder sb = new StringBuilder("[");
            for (int i = 0; i < v.length; i++) {
                sb.append(i == 0 ? "" : ",").append(v[i]);
            }
            vectors.add(sb.append(']').toString());
        }
        send(ex, "application/json",
                "{\"model\":\"nomic-embed-text\",\"embeddings\":[" + String.join(",", vectors) + "]}");
    }

    private void chat(HttpExchange ex) throws IOException {
        Seen s = record(ex);
        boolean stream = s.body().path("stream").asBoolean(false);
        boolean toolResultPresent = false;
        for (JsonNode m : s.body().path("messages")) {
            toolResultPresent |= "tool".equals(m.path("role").asText());
        }
        boolean toolsOffered = s.body().has("tools") && s.body().path("tools").size() > 0;
        if (stream) {
            String lines = chatLine("Hello ", false) + chatLine("from ", false) + chatLine("Ollama", false)
                    + chatLine("", true);
            send(ex, "application/x-ndjson", lines);
        } else if (toolsOffered && !toolResultPresent) {
            send(ex, "application/json", "{\"model\":\"llama3.1:8b\",\"created_at\":\"2025-01-01T00:00:00Z\","
                    + "\"message\":{\"role\":\"assistant\",\"content\":\"\",\"tool_calls\":[{\"function\":"
                    + "{\"name\":\"findOrder\",\"arguments\":{\"orderId\":\"10482\"}}}]},\"done\":true,"
                    + "\"done_reason\":\"stop\"}");
        } else {
            String content = toolResultPresent ? "Order 10482 is shipped." : "Plain answer.";
            send(ex, "application/json", chatLine(content, true).trim());
        }
    }

    private static String chatLine(String content, boolean done) {
        return "{\"model\":\"llama3.1:8b\",\"created_at\":\"2025-01-01T00:00:00Z\",\"message\":{\"role\":"
                + "\"assistant\",\"content\":\"" + content + "\"},\"done\":" + done
                + (done ? ",\"done_reason\":\"stop\"" : "") + "}\n";
    }

    private static void send(HttpExchange ex, String contentType, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", contentType);
        ex.sendResponseHeaders(200, bytes.length);
        ex.getResponseBody().write(bytes);
        ex.close();
    }
}
