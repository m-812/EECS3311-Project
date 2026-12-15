package recipeagent;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.context.Scope;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

public class EvalSession {
    private TracingLLMClient client;
    private EvalCommandRouter router;

    public EvalSession(LLMClient llmClient, String model) {
        client = new TracingLLMClient(llmClient, model);
        router = new EvalCommandRouter(new AIAgent(client));
    }

    public void run() {
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        try {
            String line;
            while ((line = in.readLine()) != null) {
                JsonObject request = JsonParser.parseString(line).getAsJsonObject();
                JsonObject response = new JsonObject();
                response.addProperty("id", request.get("id").getAsString());
                try (EvalTrace trace = new EvalTrace(request.getAsJsonObject("otlp"))) {
                    client.setTrace(trace);
                    response.addProperty("output", answer(trace, request.get("input").getAsString()));
                    response.addProperty("telemetry_export_ok", trace.isDelivered());
                }
                out.println(response);
            }
        } catch (IOException | RuntimeException e) {
            System.err.println("Evaluation failed: " + e);
            System.exit(1);
        }
    }

    private String answer(EvalTrace trace, String input) {
        String text = input.trim();
        if (!text.startsWith("/")) {
            return router.handle(input);
        }
        String command = text.split("\\s+", 2)[0].substring(1).toLowerCase();
        Span span = trace.startSpan("execute_tool " + command);
        span.setAttribute("gen_ai.operation.name", "execute_tool");
        span.setAttribute("gen_ai.tool.name", command);
        span.setAttribute("gen_ai.tool.call.arguments", toJson("command", text));
        try (Scope scope = span.makeCurrent()) {
            String output = router.handle(input);
            span.setAttribute("gen_ai.tool.call.result", toJson("output", output));
            span.setStatus(StatusCode.OK);
            return output;
        } catch (RuntimeException e) {
            span.setStatus(StatusCode.ERROR);
            throw e;
        } finally {
            span.end();
        }
    }

    private String toJson(String name, String value) {
        JsonObject json = new JsonObject();
        json.addProperty(name, value);
        return json.toString();
    }
}
