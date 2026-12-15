package recipeagent;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HttpLLMClientTest {
    private HttpServer server;
    private HttpLLMClient client;
    private int requests;
    private int failures;
    private int failureStatus;
    private long delay;
    private String stopReason = "end_turn";
    private String authorization;
    private String body;

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            requests++;
            authorization = exchange.getRequestHeaders().getFirst("Authorization");
            body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            try {
                Thread.sleep(delay);
            } catch (InterruptedException e) {
                return;
            }
            byte[] answer = ("{\"stop_reason\": \"" + stopReason + "\", \"content\": [{\"type\": \"thinking\"},"
                    + " {\"type\": \"text\", \"text\": \"Hello \"}, {\"type\": \"text\", \"text\": \"cook\"}]}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(requests <= failures ? failureStatus : 200, answer.length);
            exchange.getResponseBody().write(answer);
            exchange.close();
        });
        server.start();
        client = new HttpLLMClient("test-key", "test-model");
        Field endpoint = HttpLLMClient.class.getDeclaredField("endpoint");
        endpoint.setAccessible(true);
        endpoint.set(client, "http://127.0.0.1:" + server.getAddress().getPort() + "/");
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    private String send() {
        return client.sendMessage("Be helpful", List.of(new ChatMessage("User", "Hi"), new ChatMessage("AI", "Yes?"),
                new ChatMessage("User", "Dinner?")));
    }

    @Test
    void theConversationIsSentAndTheTextIsReturned() {
        assertEquals("Hello cook", send());
        JsonObject sent = JsonParser.parseString(body).getAsJsonObject();
        assertEquals("Bearer test-key", authorization);
        assertEquals("test-model", sent.get("model").getAsString());
        assertEquals("Be helpful", sent.get("system").getAsString());
        assertEquals("assistant", sent.getAsJsonArray("messages").get(1).getAsJsonObject().get("role").getAsString());
        assertEquals("Dinner?",
                sent.getAsJsonArray("messages").get(2).getAsJsonObject().get("content").getAsString());
    }

    @Test
    void aRefusalIsReportedWithItsText() {
        stopReason = "refusal";
        RefusalException refusal = assertThrows(RefusalException.class, this::send);
        assertEquals("Hello cook", refusal.getReplyText());
        assertEquals("The AI declined to answer this request.", refusal.getMessage());
    }

    @Test
    void aCutOffReplyIsReported() {
        stopReason = "max_tokens";
        RuntimeException e = assertThrows(RuntimeException.class, this::send);
        assertFalse(e instanceof RefusalException);
        assertTrue(e.getMessage().contains("cut off"));
    }

    @Test
    void aRejectedKeyFailsWithoutRetrying() {
        failures = 5;
        failureStatus = 401;
        String message = assertThrows(RuntimeException.class, this::send).getMessage();
        assertTrue(message.startsWith(HttpLLMClient.REQUEST_FAILED + "HTTP 401"));
        assertEquals(1, requests);
    }

    @Test
    void aBusyServiceIsRetried() {
        failures = 1;
        failureStatus = 529;
        assertEquals("Hello cook", send());
        assertEquals(2, requests);
    }

    @Test
    void aSlowReplyTimesOut() {
        delay = 2000;
        client.setTimeout(Duration.ofMillis(200));
        assertEquals("The AI took too long to reply.", assertThrows(RuntimeException.class, this::send).getMessage());
    }
}
