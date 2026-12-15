package recipeagent;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

public class Main {
    private static final String MODEL = "claude-haiku-5-5";

    public static void main(String[] args) {
        List<String> options = List.of(args);
        String apiKey = readApiKey();
        HttpLLMClient client = new HttpLLMClient(apiKey, MODEL);
        if (options.contains("--fixtures") || options.contains("--eval-session")) {
            loadFixtures();
        }
        if (options.contains("--eval-session")) {
            loadEvalPantry();
            client.setTimeout(Duration.ofSeconds(100));
            new EvalSession(client, MODEL).run();
            return;
        }
        AIAgent agent = new AIAgent(client);
        if (options.contains("--cli")) {
            if (apiKey.isEmpty()) {
                System.out.println("No LLM_API_KEY was found in the .env file, so the AI features won't work.");
            }
            new CommandLineApp(agent).run();
            return;
        }
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception e) {
        }
        SwingUtilities.invokeLater(() -> {
            MainWindow window = new MainWindow(agent);
            window.setVisible(true);
            if (apiKey.isEmpty()) {
                JOptionPane.showMessageDialog(window,
                        "No LLM_API_KEY was found in the .env file, so the AI features won't work.",
                        "No API key", JOptionPane.WARNING_MESSAGE);
            }
        });
    }

    private static String readApiKey() {
        String key = System.getenv("LLM_API_KEY");
        if (key != null) {
            return key.trim();
        }
        try {
            for (String line : Files.readAllLines(Path.of(".env"))) {
                if (line.startsWith("LLM_API_KEY=")) {
                    return line.substring("LLM_API_KEY=".length()).trim();
                }
            }
        } catch (IOException e) {
        }
        return "";
    }

    static void loadFixtures() {
        List<Recipe> recipes = new Gson().fromJson(readResource("fixtures.json"), new TypeToken<List<Recipe>>() {});
        for (Recipe recipe : recipes) {
            RecipeManager.getInstance().saveRecipe(recipe);
        }
    }

    static void loadEvalPantry() {
        List<PantryItem> items = new Gson().fromJson(readResource("eval-pantry.json"),
                new TypeToken<List<PantryItem>>() {});
        for (PantryItem item : items) {
            PantryManager.getInstance().addItem(item);
        }
    }

    private static String readResource(String name) {
        try (InputStream in = Main.class.getResourceAsStream("/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
