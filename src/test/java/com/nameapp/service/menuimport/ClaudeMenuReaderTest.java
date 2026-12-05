package com.nameapp.service.menuimport;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Runs the reader against a local stand-in for the Messages API: checks the request
 * it builds and that a streamed structured answer is read back (no network, no key).
 */
class ClaudeMenuReaderTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private HttpServer server;
    private final AtomicReference<JsonNode> requestBody = new AtomicReference<>();
    private final AtomicReference<String> betaHeader = new AtomicReference<>();
    private volatile String answerJson;
    private volatile String stopReason = "end_turn";

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/messages", exchange -> {
            requestBody.set(JSON.readTree(exchange.getRequestBody()));
            betaHeader.set(exchange.getRequestHeaders().getFirst("anthropic-beta"));
            String sse = event("message_start", "{\"type\":\"message_start\",\"message\":{\"id\":\"msg_1\",\"type\":\"message\","
                    + "\"role\":\"assistant\",\"model\":\"claude-opus-5-5\",\"content\":[],\"stop_reason\":null,"
                    + "\"stop_sequence\":null,\"usage\":{\"input_tokens\":1200,\"output_tokens\":1}}}")
                    + event("content_block_start", "{\"type\":\"content_block_start\",\"index\":0,"
                    + "\"content_block\":{\"type\":\"text\",\"text\":\"\"}}")
                    + event("content_block_delta", "{\"type\":\"content_block_delta\",\"index\":0,"
                    + "\"delta\":{\"type\":\"text_delta\",\"text\":" + JSON.writeValueAsString(answerJson) + "}}")
                    + event("content_block_stop", "{\"type\":\"content_block_stop\",\"index\":0}")
                    + event("message_delta", "{\"type\":\"message_delta\",\"delta\":{\"stop_reason\":\"" + stopReason
                    + "\",\"stop_sequence\":null},\"usage\":{\"output_tokens\":321}}")
                    + event("message_stop", "{\"type\":\"message_stop\"}");
            byte[] bytes = sse.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private static String event(String name, String data) {
        return "event: " + name + "\ndata: " + data + "\n\n";
    }

    private ClaudeMenuReader reader() {
        return new ClaudeMenuReader("test-key", "http://127.0.0.1:" + server.getAddress().getPort(),
                "claude-opus-5-5", "medium", true);
    }

    @Test
    void sendsPdfWithSchemaAndReadsStructuredAnswer() throws Exception {
        answerJson = "{\"restaurantName\":\"Kantine\",\"items\":["
                + "{\"name\":\"Schnitzel\",\"description\":\"mit Pommes\",\"price\":\"8.90\",\"days\":[\"MONDAY\"],"
                + "\"category\":\"Mittagstisch\"},"
                + "{\"name\":\"Cola\",\"description\":\"\",\"price\":\"2.50\",\"days\":[],\"category\":\"Getränke\"}],"
                + "\"categories\":[{\"name\":\"Mittagstisch\",\"note\":\"Mo–Fr 11:30–14:30\"},"
                + "{\"name\":\"Getränke\",\"note\":\"\"}]}";

        ScannedMenu menu = reader().read(MenuSource.pdf("%PDF-1.4 test".getBytes(StandardCharsets.US_ASCII), "menu.pdf"));

        assertEquals("Kantine", menu.restaurantName);
        assertEquals(2, menu.items.size());
        assertEquals("Schnitzel", menu.items.get(0).name);
        assertEquals(List.of(DayOfWeek.MONDAY), menu.items.get(0).days);
        assertTrue(menu.items.get(1).days.isEmpty());
        assertEquals("Mittagstisch", menu.items.get(0).category);
        assertEquals(2, menu.categories.size());
        assertEquals("Mo–Fr 11:30–14:30", menu.categories.get(0).note);

        JsonNode body = requestBody.get();
        assertEquals("claude-opus-5-5", body.path("model").asText());
        assertTrue(body.path("stream").asBoolean());
        assertEquals("default", body.path("fallbacks").asText());
        assertEquals("medium", body.path("output_config").path("effort").asText());
        assertEquals("json_schema", body.path("output_config").path("format").path("type").asText());
        JsonNode schema = body.path("output_config").path("format").path("schema");
        assertTrue(schema.path("properties").has("items"), schema.toString());
        assertTrue(schema.path("properties").has("categories"), schema.toString());
        assertTrue(schema.toString().contains("\"category\""), schema.toString());
        JsonNode document = body.path("messages").get(0).path("content").get(0);
        assertEquals("document", document.path("type").asText());
        assertEquals("application/pdf", document.path("source").path("media_type").asText());
        assertTrue(betaHeader.get().contains("server-side-fallback-2026-07-01"), betaHeader.get());
    }

    @Test
    void reportsATruncatedAnswer() {
        answerJson = "{\"restaurantName\":\"\",\"items\":[{\"name\":\"Pizza";
        stopReason = "max_tokens";
        MenuImportException e = assertThrows(MenuImportException.class,
                () -> reader().read(MenuSource.text("Pizza 8,50", "https://example.com")));
        assertTrue(e.getMessage().contains("too long"), e.getMessage());
    }

    @Test
    void isOffWithoutKey() {
        assertFalse(new ClaudeMenuReader("", "", "claude-opus-5-5", "medium", true).isEnabled());
    }
}
