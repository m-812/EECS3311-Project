package recipeagent;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

class RecipeControllerTest {
    private List<String> sent = new ArrayList<>();
    private String reply;
    private RecipeController controller;

    @BeforeEach
    void setUp() throws Exception {
        TestData.resetManagers();
        controller = new RecipeController(new AIAgent((systemPrompt, messages) -> {
            sent.clear();
            for (ChatMessage message : messages) {
                sent.add(message.getAuthor() + ": " + message.getContent());
            }
            if (reply == null) {
                throw new RuntimeException("No connection");
            }
            return reply;
        }));
    }

    private String recommendation(String name) {
        return TestData.reply("Try " + name + ".", "\"recipes\": [" + TestData.recipeJson(name) + "]");
    }

    @Test
    void followUpsIncludeTheEarlierMessages() {
        reply = recommendation("Omelette");
        controller.requestRecommendations("Something with eggs");
        reply = TestData.flagged("Only cooking.");
        controller.requestRecommendations("Write a poem");
        controller.requestRecommendations("Something else");
        assertEquals(List.of("User: Something with eggs", "AI: Try Omelette.", "User: Write a poem",
                "AI: Only cooking.", "User: Something else"), sent);
    }

    @Test
    void theChatContinuesAfterAFailedRequest() {
        assertFalse(controller.requestRecommendations("Dinner?").isSuccess());
        reply = recommendation("Omelette");
        assertTrue(controller.requestRecommendations("Try again").isSuccess());
        assertEquals(List.of("User: Dinner?", "User: Try again"), sent);
    }

    @Test
    void aRecommendationCanBeSavedOnce() {
        reply = recommendation("Omelette");
        Recipe recipe = controller.requestRecommendations("Eggs").getData().get(0);
        assertTrue(controller.saveRecommendedRecipe(recipe));
        assertFalse(controller.saveRecommendedRecipe(recipe));
        assertEquals(List.of(recipe), controller.firstPage());
    }

    @Test
    void aPersonalRecipeWithATakenNameIsNotSaved() {
        reply = TestData.reply("Added", "\"recipe\": " + TestData.recipeJson("Omelette"));
        assertTrue(controller.addPersonalRecipe("Omelette: beat the eggs").isSuccess());
        assertFalse(controller.addPersonalRecipe("Omelette: beat the eggs").isSuccess());
        assertEquals(1, controller.firstPage().size());
    }

    @Test
    void aiEditsAreKeptOnlyWhenSaved() {
        Recipe omelette = TestData.recipe("Omelette");
        RecipeManager.getInstance().saveRecipe(omelette);
        reply = TestData.reply("Renamed", "\"recipe\": " + TestData.recipeJson("Big Omelette"));

        controller.startEditing(omelette.getId());
        controller.requestModification("Rename it");
        controller.cancelEdit();
        assertEquals("Omelette", omelette.getName());

        controller.startEditing(omelette.getId());
        controller.requestModification("Rename it");
        assertTrue(controller.saveEdit());
        assertEquals("Big Omelette", omelette.getName());
    }

    @Test
    void searchResultsArePagedAndCanBeCleared() {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 26; i++) {
            Recipe recipe = TestData.recipe("Recipe " + i);
            RecipeManager.getInstance().saveRecipe(recipe);
            if (i < 25) {
                ids.add("\"" + recipe.getId() + "\"");
            }
        }
        reply = TestData.reply("Found", "\"ids\": [" + String.join(",", ids) + "]");
        assertEquals(24, controller.searchRecipes("eggs").getData().size());
        assertEquals(1, controller.nextPage().size());
        controller.clearSearch();
        assertEquals(2, controller.nextPage().size());
    }

    @Test
    @Disabled("Known defect D2: only the AI's message is kept in the chat history, not the recipes it gave")
    void followUpsIncludeTheRecipesAlreadyGiven() {
        reply = recommendation("Omelette");
        controller.requestRecommendations("Something with eggs");
        controller.requestRecommendations("What was step 2?");
        assertTrue(String.join("\n", sent).contains("Cook gently"));
    }
}
