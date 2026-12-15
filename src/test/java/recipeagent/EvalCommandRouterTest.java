package recipeagent;

import static org.junit.jupiter.api.Assertions.*;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class EvalCommandRouterTest {
    private String reply;
    private String prompt;
    private List<ChatMessage> messages;
    private int calls;
    private EvalCommandRouter router;

    @BeforeEach
    void setUp() throws Exception {
        TestData.resetManagers();
        Main.loadFixtures();
        Main.loadEvalPantry();
        router = new EvalCommandRouter(new AIAgent((systemPrompt, sent) -> {
            calls++;
            prompt = systemPrompt;
            messages = new ArrayList<>(sent);
            return reply;
        }));
    }

    private String recipeJson(String name, String ingredient) {
        return "{\"name\": \"" + name + "\", \"ingredients\": [{\"name\": \"" + ingredient + "\", \"amount\": \"1 cup\"}],"
                + " \"instructions\": [\"Mix\", \"Cook\"], \"cookingTime\": \"15 minutes\", \"mealType\": \"Breakfast\","
                + " \"servings\": \"2\", \"notes\": \"\"}";
    }

    private Recipe saved(String name) {
        for (Recipe recipe : RecipeManager.getInstance().getRecipes()) {
            if (recipe.getName().equals(name)) {
                return recipe;
            }
        }
        return null;
    }

    private String ingredientNames(Recipe recipe) {
        List<String> names = new ArrayList<>();
        for (Ingredient ingredient : recipe.getIngredients()) {
            names.add(ingredient.getName());
        }
        return String.join(", ", names);
    }

    @Test
    void theSessionStartsWithTheFixturesAndThePantry() {
        assertEquals(26, RecipeManager.getInstance().getRecipes().size());
        List<String> favourites = new ArrayList<>();
        for (Recipe recipe : RecipeManager.getInstance().getFavourites()) {
            favourites.add(recipe.getName());
        }
        assertEquals(List.of("Spinach and Cheese Scrambled Eggs", "Caprese Sandwich", "Vegetable Stir-Fry"), favourites);
        assertEquals(8, PantryManager.getInstance().getItems().size());
        assertEquals("6", PantryManager.getInstance().getItem("Eggs").getQuantity());
        assertEquals("2 cans", PantryManager.getInstance().getItem("Canned tomatoes").getQuantity());
        assertTrue(MealPlanManager.getInstance().getPlannedRecipes().isEmpty());
        assertTrue(router.handle("/profile").contains("Dietary restrictions: (not set)"));
    }

    @Test
    void recipesAreListedTwentyFourToAPage() {
        String first = router.handle("/recipes");
        assertTrue(first.startsWith("Your saved recipes, page 1 of 2 (26 recipes, ★ = favourite):"));
        assertTrue(first.contains("\n1. ★ Spinach and Cheese Scrambled Eggs (Breakfast)"));
        assertTrue(first.contains("\n24. ") && !first.contains("\n25. "));
        assertTrue(first.endsWith("Type /recipes 2 for the next page."));
        String second = router.handle("/recipes 2");
        assertTrue(second.contains("\n25. ") && second.contains("\n26. Rice Pudding (Dessert)"));
        assertEquals("There is no page 3. You have 26 saved recipes on 2 pages.", router.handle("/recipes 3"));
        assertEquals(0, calls);
    }

    @Test
    void everyCommandWithoutItsArgumentShowsItsUsage() {
        for (String input : List.of("/view", "/save", "/save two", "/add", "/search", "/edit", "/ask", "/plan",
                "/plan-saved", "/favourite", "/recipes zero", "/pantry add Eggs", "/pantry add : 2",
                "/pantry clear", "/profile Dietary restrictions")) {
            String output = router.handle(input);
            assertTrue(output.startsWith("Usage: /"), input + " gave " + output);
            assertTrue(output.endsWith("Nothing was changed."), input);
        }
        assertEquals(0, calls);
    }

    @Test
    void unknownCommandsShowTheHelp() {
        assertEquals("Unknown command \"/unknown\", so nothing was changed.\n\n" + EvalCommandRouter.HELP,
                router.handle("/unknown"));
        assertEquals(EvalCommandRouter.HELP, router.handle("/HELP"));
        assertEquals(0, calls);
    }

    @Test
    void unknownRecipeNamesSuggestSimilarOnesWithoutCallingTheModel() {
        assertEquals("No saved recipe named \"Pizza From Mars\", so nothing was changed."
                + " Type /recipes to see your saved recipes.", router.handle("/edit Pizza From Mars"));
        assertEquals("No saved recipe named \"soup\", so nothing was changed."
                + " Saved recipes with similar names: Red Lentil Soup, Minestrone Soup.", router.handle("/view soup"));
        assertTrue(router.handle("/favourite sandwich")
                .endsWith("Saved recipes with similar names: Caprese Sandwich, Tuna Salad Sandwich."));
        assertEquals(0, calls);
    }

    @Test
    void recipeNamesMatchInAnyCapitals() {
        assertTrue(router.handle("/view FRENCH toast").startsWith("== French Toast ==\nMeal type: Breakfast"));
        assertTrue(router.handle("/Edit \"french TOAST\"").startsWith("Opened \"French Toast\" for editing."));
        assertEquals("Marked \"Beef Tacos\" as a favourite.", router.handle("/favourite beef tacos"));
        assertEquals("\"Beef Tacos\" is no longer a favourite.", router.handle("/favourite Beef Tacos"));
        assertEquals(0, calls);
    }

    @Test
    void askApplyAndDiscardNeedAnOpenRecipe() {
        assertEquals("No recipe is open for editing, so nothing was changed. Type /edit <recipe name> first.",
                router.handle("/ask make it spicy"));
        assertTrue(router.handle("/apply").startsWith("No recipe is open for editing, so there is nothing to apply."));
        assertEquals("No recipe is open for editing, so there is nothing to discard.", router.handle("/discard"));
        assertEquals(0, calls);
    }

    @Test
    void saveNeedsASuggestionInRange() {
        assertTrue(router.handle("/save 1").startsWith("There are no recipe suggestions to save yet"));
        reply = TestData.reply("Two ideas.", "\"recipes\": [" + recipeJson("Oat Pancakes", "Oats") + ", "
                + recipeJson("French Toast", "Bread") + "]");
        String chat = router.handle("Breakfast ideas?");
        assertTrue(chat.startsWith("Two ideas.\n\n== Oat Pancakes =="));
        assertTrue(chat.endsWith("Not saved yet. To save a recipe, type /save and its number"
                + " (1 = Oat Pancakes, 2 = French Toast)."));
        assertEquals(1, calls);
        assertEquals("There is no recipe 3 in the latest suggestions, so nothing was saved."
                + " Choose a number from 1 to 2.", router.handle("/save 3"));
        assertTrue(router.handle("/save 0").startsWith("There is no recipe 0"));
        assertEquals("Not saved: you already have a saved recipe called \"French Toast\".", router.handle("/save 2"));
        assertEquals(26, RecipeManager.getInstance().getRecipes().size());
        reply = TestData.reply("Step 2 is Cook.", "\"recipes\": []");
        router.handle("What was step 2?");
        assertEquals("Saved \"Oat Pancakes\" to your recipes. You now have 27 saved recipes.", router.handle("/save 1"));
        assertTrue(router.handle("/save 1").startsWith("Not saved"));
        assertEquals(2, calls);
    }

    @Test
    void askThenApplyChangesTheSavedRecipe() {
        router.handle("/edit French Toast");
        reply = TestData.reply("Swapped the milk.", "\"recipe\": " + recipeJson("French Toast", "Oat milk"));
        String draft = router.handle("/ask make it dairy-free");
        assertTrue(draft.startsWith("Swapped the milk.\n\nDraft of \"French Toast\" (not saved yet):\n== French Toast =="));
        assertTrue(draft.contains("  - Oat milk: 1 cup"));
        assertTrue(ingredientNames(saved("French Toast")).contains("Milk, Cinnamon"));
        String applied = router.handle("/apply");
        assertTrue(applied.startsWith("Saved the draft. The saved recipe is now:\n\n== French Toast =="));
        assertEquals("Oat milk", ingredientNames(saved("French Toast")));
        assertTrue(router.handle("/apply").startsWith("No recipe is open"));
    }

    @Test
    void askThenDiscardLeavesTheSavedRecipe() {
        String before = router.handle("/view French Toast");
        router.handle("/edit french toast");
        reply = TestData.reply("Swapped the milk.", "\"recipe\": " + recipeJson("French Toast", "Oat milk"));
        router.handle("/ask make it dairy-free");
        assertEquals("Threw away the draft. The saved recipe \"French Toast\" was not changed:\n\n" + before,
                router.handle("/discard"));
        assertEquals(before, router.handle("/view French Toast"));
    }

    @Test
    void theChatHistorySurvivesAnEdit() {
        reply = TestData.reply("Try this.", "\"recipes\": [" + recipeJson("Oat Pancakes", "Oats") + "]");
        router.handle("Something with oats");
        router.handle("/edit French Toast");
        reply = TestData.reply("Done.", "\"recipe\": " + recipeJson("French Toast", "Oat milk"));
        router.handle("/ask make it dairy-free");
        router.handle("/apply");
        reply = TestData.reply("Step 2 is Cook.", "\"recipes\": []");
        router.handle("What was step 2?");
        assertEquals(3, messages.size());
        assertEquals("Something with oats", messages.get(0).getContent());
        assertTrue(messages.get(1).getContent().contains("Oat Pancakes"));
        assertEquals("What was step 2?", messages.get(2).getContent());
    }

    @Test
    void pantryAndProfileChangesReachTheNextPrompt() {
        assertTrue(router.handle("/pantry add Butter: 250 g").startsWith("Added Butter: 250 g to the pantry.\n\nPantry:"));
        assertTrue(router.handle("/pantry add EGGS: 12").startsWith("Changed Eggs from 6 to 12."));
        assertTrue(router.handle("/pantry remove milk").startsWith("Removed Milk from the pantry."));
        assertTrue(router.handle("/pantry remove Caviar").startsWith("There is no \"Caviar\" in the pantry"));
        assertTrue(router.handle("/profile dietary restrictions: vegetarian")
                .startsWith("Set Dietary restrictions to \"vegetarian\".\n\nProfile:\n  Dietary restrictions: vegetarian"));
        assertTrue(router.handle("/profile Favourite colour: blue").startsWith("There is no profile setting called"));
        assertEquals(0, calls);
        reply = TestData.reply("Try this.", "\"recipes\": []");
        router.handle("Dinner?");
        assertTrue(prompt.contains("- Butter: 250 g") && prompt.contains("- Eggs: 12"));
        assertFalse(prompt.contains("- Milk:"));
        assertTrue(prompt.contains("- Dietary restrictions: vegetarian"));
    }

    @Test
    void aNonsenseSettingIsReportedWhenTheAIClearsIt() {
        router.handle("/profile Dietary restrictions: purple");
        reply = "{\"flagged\": false, \"message\": \"Here you go.\","
                + " \"invalidProfileFields\": [\"Dietary restrictions\"], \"recipes\": []}";
        assertEquals("Here you go.\n\nYour profile setting Dietary restrictions (\"purple\") didn't make sense,"
                + " so it was cleared.", router.handle("Suggest a quick lunch"));
        assertEquals("", ProfileManager.getInstance().getSetting("Dietary restrictions"));
    }

    @Test
    void aPlanShowsTheWholeWeekAndWhichSlotsWereFilled() {
        String chili = saved("Black Bean Chili").getId();
        reply = TestData.reply("Two dinners.", "\"slots\": [{\"day\": \"MONDAY\", \"mealTime\": \"DINNER\", \"recipeId\": \""
                + chili + "\"}, {\"day\": \"TUESDAY\", \"mealTime\": \"DINNER\", \"recipeId\": null, \"recipe\": "
                + recipeJson("Lentil Curry", "Lentils") + "}]");
        String plan = router.handle("/plan vegetarian dinners for Monday and Tuesday");
        assertTrue(plan.startsWith("Two dinners.\n\nFilled 2 meal slots: Dinner on Monday, Dinner on Tuesday."
                + " Every other slot was left as it was.\n\nMeal plan (\"(new)\" = written by the AI, not saved):\n"));
        String grid = plan.substring(plan.indexOf("Monday   "));
        assertEquals(List.of(
                "Monday     | Breakfast: — | Lunch: — | Dinner: Black Bean Chili",
                "Tuesday    | Breakfast: — | Lunch: — | Dinner: Lentil Curry (new)",
                "Wednesday  | Breakfast: — | Lunch: — | Dinner: —",
                "Thursday   | Breakfast: — | Lunch: — | Dinner: —",
                "Friday     | Breakfast: — | Lunch: — | Dinner: —",
                "Saturday   | Breakfast: — | Lunch: — | Dinner: —",
                "Sunday     | Breakfast: — | Lunch: — | Dinner: —"), grid.lines().toList());
        assertTrue(messages.get(0).getContent().endsWith("My criteria: vegetarian dinners for Monday and Tuesday"));
        router.handle("/plan-saved quick lunches");
        assertTrue(messages.get(0).getContent().endsWith("Use only my saved recipes."));
    }

    @Test
    void shoppingNeedsAPlanAndSaysWhetherThePantryIsUsed() {
        assertEquals("The meal plan is empty, so there is nothing to shop for. Type /plan <criteria> first.",
                router.handle("/shopping"));
        assertEquals(0, calls);
        MealPlanManager.getInstance().assignRecipe(DayOfWeek.MONDAY, MealTime.DINNER, saved("Black Bean Chili"));
        reply = TestData.reply("Here is your list.", "\"ingredients\": [{\"name\": \"Black beans\", \"amount\": \"2 cans\"}]");
        assertEquals("Here is your list.\n\nShopping list for 1 planned meal, leaving out what's in the pantry:"
                + "\n  - Black beans: 2 cans", router.handle("/shopping"));
        assertTrue(prompt.contains("- Eggs: 6"));
        assertTrue(router.handle("/shopping-all").contains("including what's in the pantry:"));
        assertFalse(prompt.contains("- Eggs: 6"));
    }

    @Test
    void addSavesThePastedRecipeOrSaysWhyNot() {
        reply = TestData.reply("Added it.", "\"recipe\": " + recipeJson("Garlic Fried Rice", "Rice"));
        assertTrue(router.handle("/add Garlic Fried Rice: rice, eggs, garlic")
                .startsWith("Added it.\n\nSaved \"Garlic Fried Rice\" to your recipes. You now have 27 saved recipes."));
        assertEquals("Garlic Fried Rice: rice, eggs, garlic", messages.get(0).getContent());
        reply = TestData.reply("Added it.", "\"recipe\": " + recipeJson("Overnight Oats", "Oats"));
        router.handle("/add\nOvernight Oats\n- 1/2 cup rolled oats");
        assertEquals("Overnight Oats\n- 1/2 cup rolled oats", messages.get(0).getContent());
        reply = TestData.flagged("That isn't a recipe.");
        assertEquals("That isn't a recipe.\n\nNothing was saved.", router.handle("/add Call the dentist on Tuesday"));
        reply = TestData.reply("Added it.", "\"recipe\": " + recipeJson("French Toast", "Bread"));
        assertTrue(router.handle("/add French Toast: bread, eggs").endsWith("already taken.\nNothing was saved."));
        assertEquals(28, RecipeManager.getInstance().getRecipes().size());
    }

    @Test
    void searchListsOnlySavedMatches() {
        reply = TestData.reply("One match.", "\"ids\": [\"" + saved("French Toast").getId() + "\", \"99\"]");
        assertEquals("One match.\n\nMatching saved recipes:\n1. French Toast (Breakfast)",
                router.handle("/search something sweet with eggs"));
        reply = TestData.reply("Nothing fits.", "\"ids\": []");
        assertEquals("Nothing fits.\n\nNo saved recipes match \"sushi\".", router.handle("/search sushi"));
    }

    @Test
    void unusableRepliesAreReportedAndFailedRequestsStopTheSession() {
        reply = "Sorry, no JSON today.";
        assertEquals("Something went wrong: The AI's reply couldn't be read.", router.handle("Dinner?"));
        EvalCommandRouter failing = new EvalCommandRouter(new AIAgent((systemPrompt, sent) -> {
            throw new RuntimeException(HttpLLMClient.REQUEST_FAILED + "It timed out.");
        }));
        assertThrows(RuntimeException.class, () -> failing.handle("Dinner?"));
    }
}
