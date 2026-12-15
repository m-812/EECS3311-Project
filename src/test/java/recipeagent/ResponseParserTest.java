package recipeagent;

import static org.junit.jupiter.api.Assertions.*;

import java.time.DayOfWeek;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ResponseParserTest {
    private ResponseParser parser = new ResponseParser();

    @Test
    void recipesAreReadWithAllTheirFields() {
        AIResult<List<Recipe>> result = parser.parseRecipes(
                TestData.reply("Try this.", "\"recipes\": [" + TestData.recipeJson("Omelette") + "]"));
        assertTrue(result.isSuccess());
        assertEquals("Try this.", result.getMessage());
        Recipe recipe = result.getData().get(0);
        assertEquals("Omelette", recipe.getName());
        assertEquals("2", recipe.getIngredients().get(0).getAmount());
        assertEquals(List.of("Beat the eggs", "Cook gently"), recipe.getInstructions());
    }

    @Test
    void flaggedRepliesCarryOnlyAMessage() {
        AIResult<List<Recipe>> result = parser.parseRecipes(TestData.flagged("Only cooking."));
        assertTrue(result.isFlagged());
        assertFalse(result.isSuccess());
        assertNull(result.getData());
        assertEquals("Only cooking.", result.getMessage());
    }

    @Test
    void jsonIsFoundInsideOtherText() {
        String json = TestData.reply("Hi", "\"ids\": [\"1\", \"2\"]");
        assertEquals(List.of("1", "2"), parser.parseIds("Sure! {not json}\n```json\n" + json + "\n```").getData());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Here is a recipe.", "{\"message\": \"no flagged field\"}", "{\"flagged\": false"})
    void repliesWithoutUsableJsonAreRejected(String reply) {
        RuntimeException e = assertThrows(RuntimeException.class, () -> parser.parseRecipes(reply));
        assertEquals("The AI's reply couldn't be read.", e.getMessage());
    }

    @Test
    void mealPlanUsesSavedRecipesAndSkipsBadSlots() {
        Recipe saved = TestData.recipe("Omelette");
        saved.assignId("7");
        String slots = "\"slots\": ["
                + "{\"day\": \"monday\", \"mealTime\": \"dinner\", \"recipeId\": \"7\", \"recipe\": null},"
                + "{\"day\": \"TUESDAY\", \"mealTime\": \"LUNCH\", \"recipeId\": \"\", \"recipe\": "
                + TestData.recipeJson("Soup") + "},"
                + "{\"day\": \"FUNDAY\", \"mealTime\": \"LUNCH\", \"recipeId\": \"7\", \"recipe\": null},"
                + "{\"day\": \"FRIDAY\", \"mealTime\": \"BRUNCH\", \"recipeId\": \"7\", \"recipe\": null},"
                + "{\"day\": \"FRIDAY\", \"mealTime\": \"LUNCH\", \"recipeId\": \"99\", \"recipe\": null}]";
        List<MealSlot> plan = parser.parseMealPlan(TestData.reply("Done", slots), List.of(saved)).getData();
        assertEquals(2, plan.size());
        assertSame(saved, plan.get(0).getRecipe());
        assertEquals(DayOfWeek.MONDAY, plan.get(0).getDay());
        assertEquals("Soup", plan.get(1).getRecipe().getName());
    }

    @Test
    void shoppingListIngredientsAreRead() {
        List<Ingredient> list = parser.parseIngredients(
                TestData.reply("List", "\"ingredients\": [{\"name\": \"Rice\", \"amount\": \"2 cups\"}]")).getData();
        assertEquals("Rice", list.get(0).getName());
        assertEquals("2 cups", list.get(0).getAmount());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"flagged\": false}", "{\"flagged\": false, \"invalidProfileFields\": null}"})
    void missingInvalidProfileFieldsMeansNone(String reply) {
        assertTrue(parser.parseInvalidProfileFields(reply).isEmpty());
    }

    @Test
    void aMissingRecipeListIsTreatedAsEmpty() {
        assertEquals(List.of(), parser.parseRecipes(TestData.reply("Tell me more?", "\"recipes\": null")).getData());
    }

    @Test
    void aRecipeWithMissingPartsCanStillBeShown() {
        Recipe recipe = parser.parseRecipes(
                TestData.reply("Here", "\"recipes\": [{\"name\": \"Toast\"}]")).getData().get(0);
        assertTrue(assertDoesNotThrow(() -> CommandLineApp.formatRecipe(recipe)).contains("Toast"));
    }

    @Test
    void nullListsInEveryKindOfReplyBecomeEmpty() {
        assertEquals(List.of(), parser.parseIds(TestData.reply("None", "\"ids\": null")).getData());
        assertEquals(List.of(), parser.parseIngredients(TestData.reply("None", "\"ingredients\": null")).getData());
        assertEquals(List.of(), parser.parseMealPlan(TestData.reply("None", "\"slots\": null"), List.of()).getData());
        Recipe recipe = parser.parseRecipe(TestData.reply("Here", "\"recipe\": {\"name\": \"Toast\","
                + " \"ingredients\": null, \"instructions\": null}")).getData();
        assertEquals(List.of(), recipe.getIngredients());
        assertEquals(List.of(), recipe.getInstructions());
        assertEquals("", recipe.getNotes());
    }

    @Test
    void missingListsAndMessagesAreTreatedAsEmpty() {
        String reply = "{\"flagged\": false}";
        assertEquals(List.of(), parser.parseRecipes(reply).getData());
        assertEquals(List.of(), parser.parseIds(reply).getData());
        assertEquals(List.of(), parser.parseIngredients(reply).getData());
        assertEquals(List.of(), parser.parseMealPlan(reply, List.of()).getData());
        assertNull(parser.parseRecipe(reply).getData());
        assertEquals("", parser.parseRecipes(reply).getMessage());
    }

    @Test
    void aNewMealPlanRecipeWithMissingPartsIsKept() {
        String slots = "\"slots\": [{\"day\": \"MONDAY\", \"mealTime\": \"LUNCH\", \"recipe\": {\"name\": \"Soup\"}}]";
        Recipe soup = parser.parseMealPlan(TestData.reply("Done", slots), List.of()).getData().get(0).getRecipe();
        assertEquals("Soup", soup.getName());
        assertEquals(List.of(), soup.getIngredients());
    }
}
