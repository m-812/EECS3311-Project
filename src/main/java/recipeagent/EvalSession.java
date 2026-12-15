package recipeagent;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

public class EvalSession {
    private TracingLLMClient client;
    private RecipeController recipeController;

    public EvalSession(LLMClient llmClient, String model) {
        client = new TracingLLMClient(llmClient, model);
        recipeController = new RecipeController(new AIAgent(client));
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
                    response.addProperty("output", answer(request.get("input").getAsString()));
                    response.addProperty("telemetry_export_ok", trace.isDelivered());
                }
                out.println(response);
            }
        } catch (IOException | RuntimeException e) {
            System.err.println("Evaluation failed: " + e);
            System.exit(1);
        }
    }

    private String answer(String input) {
        AIResult<List<Recipe>> result = recipeController.requestRecommendations(input);
        if (!result.isSuccess() && !result.isFlagged()) {
            if (result.getMessage().startsWith(HttpLLMClient.REQUEST_FAILED)) {
                throw new RuntimeException(result.getMessage());
            }
            return "Something went wrong: " + result.getMessage();
        }
        String text = result.getMessage();
        if (result.isSuccess()) {
            for (Recipe recipe : result.getData()) {
                text += "\n\n" + CommandLineApp.formatRecipe(recipe);
            }
        }
        return text;
    }
}
