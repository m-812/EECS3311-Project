package recipeagent;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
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
        assertEquals(5, sent.size());
        assertEquals("User: Something with eggs", sent.get(0));
        assertTrue(sent.get(1).startsWith("AI: {\"flagged\":false,\"message\":\"Try Omelette.\""));
        assertEquals("User: Write a poem", sent.get(2));
        assertEquals("AI: {\"flagged\":true,\"message\":\"Only cooking.\"}", sent.get(3));
        assertEquals("User: Something else", sent.get(4));
    }

    @Test
    void theChatShownToTheUserHasOnlyTheMessages() {
        reply = recommendation("Omelette");
        controller.requestRecommendations("Something with eggs");
        List<String> shown = new ArrayList<>();
        for (ChatMessage message : controller.getChatHistory()) {
            shown.add(message.getAuthor() + ": " + message.getContent());
        }
        assertEquals(List.of("User: Something with eggs", "AI: Try Omelette."), shown);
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
    void aPersonalRecipeReplyWithoutARecipeIsNotSaved() {
        reply = TestData.reply("Added", "\"recipe\": null");
        assertFalse(controller.addPersonalRecipe("Toast").isSuccess());
        assertTrue(controller.firstPage().isEmpty());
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
    void followUpsIncludeTheRecipesAlreadyGiven() {
        reply = recommendation("Omelette");
        controller.requestRecommendations("Something with eggs");
        controller.requestRecommendations("What was step 2?");
        assertTrue(String.join("\n", sent).contains("Cook gently"));
    }
}
