package recipeagent;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class EvalSessionTest {
    private InputStream originalIn = System.in;
    private PrintStream originalOut = System.out;
    private HttpServer traceServer;
    private int traceStatus = 200;
    private String traces = "";

    @BeforeEach
    void setUp() throws Exception {
        TestData.resetManagers();
        traceServer = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        traceServer.createContext("/v1/traces", exchange -> {
            traces += exchange.getRequestHeaders().getFirst("Authorization")
                    + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(traceStatus, -1);
            exchange.close();
        });
        traceServer.start();
    }

    @AfterEach
    void tearDown() {
        System.setIn(originalIn);
        System.setOut(originalOut);
        traceServer.stop(0);
    }

    private String request(String id, String input) {
        JsonObject otlp = new JsonObject();
        otlp.addProperty("OTEL_EXPORTER_OTLP_TRACES_ENDPOINT",
                "http://127.0.0.1:" + traceServer.getAddress().getPort() + "/v1/traces");
        otlp.addProperty("OTEL_EXPORTER_OTLP_TRACES_HEADERS", "Authorization=Bearer step-" + id);
        JsonObject request = new JsonObject();
        request.addProperty("id", id);
        request.addProperty("input", input);
        request.add("otlp", otlp);
        return request + "\n";
    }

    private List<JsonObject> run(LLMClient client, String input) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        System.setIn(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)));
        System.setOut(new PrintStream(output, true, StandardCharsets.UTF_8));
        new EvalSession(client, "test-model").run();
        return output.toString(StandardCharsets.UTF_8).lines()
                .map(line -> JsonParser.parseString(line).getAsJsonObject()).toList();
    }

    @Test
    void eachInputGetsOneReplyInTheSameConversation() {
        LLMClient client = (systemPrompt, messages) -> TestData.reply("Crème brûlée " + messages.size(),
                "\"recipes\": [" + TestData.recipeJson("Omelette") + "]");
        List<JsonObject> replies = run(client, request("1", "Eggs?") + request("2", "Another?"));
        assertEquals(2, replies.size());
        assertEquals("1", replies.get(0).get("id").getAsString());
        assertEquals("2", replies.get(1).get("id").getAsString());
        assertTrue(replies.get(0).get("output").getAsString().startsWith("Crème brûlée 1\n\n== Omelette =="));
        assertTrue(replies.get(1).get("output").getAsString().startsWith("Crème brûlée 3"));
        assertTrue(replies.get(1).get("telemetry_export_ok").getAsBoolean());
        assertTrue(traces.contains("Bearer step-1") && traces.contains("Bearer step-2"));
        assertTrue(traces.contains("Another?") && traces.contains("test-model"));
    }

    @Test
    void theAnswerIsStillReturnedWhenTheTraceIsRejected() {
        traceStatus = 400;
        JsonObject reply = run((systemPrompt, messages) -> TestData.flagged("Only cooking."),
                request("1", "Write a poem")).get(0);
        assertEquals("Only cooking.", reply.get("output").getAsString());
        assertFalse(reply.get("telemetry_export_ok").getAsBoolean());
    }

    @Test
    void aRefusalIsAPoliteAnswerAndIsRecorded() {
        JsonObject reply = run((systemPrompt, messages) -> {
            throw new RefusalException("");
        }, request("1", "Dinner?")).get(0);
        assertEquals(AIAgent.REFUSAL_REPLY, reply.get("output").getAsString());
        assertTrue(traces.contains("The model refused to answer and returned no text."));
    }

    @Test
    void otherUnusableRepliesAreReportedAsSomethingWentWrong() {
        JsonObject reply = run((systemPrompt, messages) -> "Sorry, no JSON today.", request("1", "Dinner?")).get(0);
        assertEquals("Something went wrong: The AI's reply couldn't be read.", reply.get("output").getAsString());
    }

    @Test
    void commandsAreRecordedAsToolCalls() {
        List<JsonObject> replies = run((systemPrompt, messages) -> "", request("1", "/pantry"));
        assertTrue(replies.get(0).get("output").getAsString().startsWith("Pantry:\n(empty)"));
        assertTrue(replies.get(0).get("telemetry_export_ok").getAsBoolean());
        assertTrue(traces.contains("execute_tool pantry") && traces.contains("gen_ai.tool.call.result"));
    }

    @Test
    void noInputMeansNoOutput() {
        assertTrue(run((systemPrompt, messages) -> "", "").isEmpty());
    }
}
