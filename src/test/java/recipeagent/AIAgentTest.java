package recipeagent;

import static org.junit.jupiter.api.Assertions.*;

import java.time.DayOfWeek;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AIAgentTest {
    private String prompt;
    private List<ChatMessage> messages;
    private String reply;
    private AIAgent agent;

    @BeforeEach
    void setUp() throws Exception {
        TestData.resetManagers();
        agent = new AIAgent((systemPrompt, sent) -> {
            prompt = systemPrompt;
            messages = sent;
            return reply;
        });
    }

    @Test
    void recommendationsSendTheProfilePantryAndFavourites() {
        ProfileManager.getInstance().setSetting("Dietary restrictions", "vegetarian");
        PantryManager.getInstance().addItem(new PantryItem("Spinach", "1 bag"));
        Recipe curry = TestData.recipe("Chickpea Curry");
        RecipeManager.getInstance().saveRecipe(curry);
        RecipeManager.getInstance().setFavourite(curry.getId(), true);
        reply = TestData.reply("Try this.", "\"recipes\": [" + TestData.recipeJson("Omelette") + "]");
        AIResult<List<Recipe>> result = agent.recommendRecipes("Dinner?", List.of(new ChatMessage("User", "Dinner?")));
        assertEquals("Omelette", result.getData().get(0).getName());
        assertTrue(prompt.contains("- Dietary restrictions: vegetarian"));
        assertTrue(prompt.contains("- Spinach: 1 bag"));
        assertTrue(prompt.contains("- Chickpea Curry"));
        assertFalse(prompt.contains("Nutrition goals"));
        assertTrue(prompt.indexOf("\"invalidProfileFields\": a list") < prompt.indexOf("\"flagged\": true if"));
        assertTrue(prompt.contains("A setting is only removed if its name is in invalidProfileFields."));
    }

    @Test
    void nonsenseProfileSettingsAreCleared() {
        ProfileManager.getInstance().setSetting("Other preferences", "purple monkey dishwasher");
        ProfileManager.getInstance().setSetting("Nutrition goals", "high protein");
        reply = "{\"flagged\": false, \"message\": \"Removed it.\","
                + " \"invalidProfileFields\": [\"Other preferences\"], \"recipes\": []}";
        agent.recommendRecipes("Dinner?", List.of());
        assertEquals("", ProfileManager.getInstance().getSetting("Other preferences"));
        assertEquals("high protein", ProfileManager.getInstance().getSetting("Nutrition goals"));
    }

    @Test
    void searchIgnoresIdsThatAreNotSaved() {
        Recipe omelette = TestData.recipe("Omelette");
        RecipeManager.getInstance().saveRecipe(omelette);
        reply = TestData.reply("Found", "\"ids\": [\"99\", \"" + omelette.getId() + "\"]");
        assertEquals(List.of(omelette), agent.searchSavedRecipes("eggs").getData());
    }

    @Test
    void savedOnlyPlansDropNewRecipes() {
        Recipe omelette = TestData.recipe("Omelette");
        RecipeManager.getInstance().saveRecipe(omelette);
        reply = TestData.reply("Done", "\"slots\": ["
                + "{\"day\": \"MONDAY\", \"mealTime\": \"DINNER\", \"recipeId\": \"" + omelette.getId()
                + "\", \"recipe\": null},"
                + "{\"day\": \"TUESDAY\", \"mealTime\": \"DINNER\", \"recipeId\": \"\", \"recipe\": "
                + TestData.recipeJson("Soup") + "}]");
        assertEquals(2, agent.generateMealPlan("", false).getData().size());
        assertEquals(1, agent.generateMealPlan("", true).getData().size());
        assertTrue(messages.get(0).getContent().contains("Use only my saved recipes."));
    }

    @Test
    void shoppingListIncludesThePantryOnlyWhenAsked() {
        PantryManager.getInstance().addItem(new PantryItem("Rice", "2 kg"));
        MealPlanManager.getInstance().assignRecipe(DayOfWeek.MONDAY, MealTime.DINNER, TestData.recipe("Omelette"));
        reply = TestData.reply("List", "\"ingredients\": []");
        agent.generateShoppingList(false);
        assertTrue(prompt.contains("Omelette"));
        assertFalse(prompt.contains("- Rice: 2 kg"));
        agent.generateShoppingList(true);
        assertTrue(prompt.contains("- Rice: 2 kg"));
    }

    @Test
    void aRefusalBecomesAPoliteFlaggedReply() {
        AIAgent refusing = new AIAgent((systemPrompt, sent) -> {
            throw new RefusalException("");
        });
        AIResult<List<Recipe>> recommendation = refusing.recommendRecipes("Dinner?", List.of());
        assertTrue(recommendation.isFlagged());
        assertEquals(AIAgent.REFUSAL_REPLY, recommendation.getMessage());
        assertTrue(refusing.generateMealPlan("", false).isFlagged());
        assertTrue(refusing.parsePersonalRecipe("Toast").isFlagged());
    }

    @Test
    void modelFailuresAndUnreadableRepliesBecomeErrorResults() {
        AIAgent offline = new AIAgent((systemPrompt, sent) -> {
            throw new RuntimeException("No connection");
        });
        AIResult<List<Recipe>> failed = offline.recommendRecipes("Dinner?", List.of());
        assertFalse(failed.isSuccess());
        assertFalse(failed.isFlagged());
        assertEquals("No connection", failed.getMessage());
        reply = "Sorry, no JSON today.";
        assertEquals("The AI's reply couldn't be read.", agent.parsePersonalRecipe("Toast").getMessage());
    }
}
