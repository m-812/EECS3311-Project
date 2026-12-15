package recipeagent;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.StatusCode;
import java.util.List;

public class TracingLLMClient implements LLMClient {
    private LLMClient client;
    private String model;
    private EvalTrace trace;

    public TracingLLMClient(LLMClient client, String model) {
        this.client = client;
        this.model = model;
    }

    public void setTrace(EvalTrace trace) {
        this.trace = trace;
    }

    @Override
    public String sendMessage(String systemPrompt, List<ChatMessage> messages) {
        JsonArray input = new JsonArray();
        input.add(toJson("system", systemPrompt));
        for (ChatMessage message : messages) {
            input.add(toJson(message.getAuthor().equals("AI") ? "assistant" : "user", message.getContent()));
        }
        Span span = trace.startSpan("chat " + model);
        span.setAttribute("gen_ai.operation.name", "chat");
        span.setAttribute("gen_ai.provider.name", "anthropic");
        span.setAttribute("gen_ai.request.model", model);
        span.setAttribute("gen_ai.input.messages", input.toString());
        try {
            String reply = client.sendMessage(systemPrompt, messages);
            recordOutput(span, reply);
            return reply;
        } catch (RefusalException e) {
            recordOutput(span, e.getReplyText().isBlank() ? "[The model refused to answer and returned no text.]"
                    : e.getReplyText());
            throw e;
        } catch (RuntimeException e) {
            span.setStatus(StatusCode.ERROR);
            throw e;
        } finally {
            span.end();
        }
    }

    private void recordOutput(Span span, String reply) {
        JsonArray output = new JsonArray();
        output.add(toJson("assistant", reply));
        span.setAttribute("gen_ai.output.messages", output.toString());
        span.setStatus(StatusCode.OK);
    }

    private JsonObject toJson(String role, String content) {
        JsonObject message = new JsonObject();
        message.addProperty("role", role);
        message.addProperty("content", content);
        return message;
    }
}
