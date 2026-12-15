package recipeagent;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

class TestData {
    static void resetManagers() throws Exception {
        for (Class<?> manager : List.of(RecipeManager.class, PantryManager.class, ProfileManager.class,
                MealPlanManager.class)) {
            Field instance = manager.getDeclaredField("instance");
            instance.setAccessible(true);
            instance.set(null, null);
        }
    }

    static Recipe recipe(String name) {
        return new Recipe(name, new ArrayList<>(List.of(new Ingredient("Eggs", "2"))),
                new ArrayList<>(List.of("Beat the eggs", "Cook gently")), "10 minutes", "Dinner", "2", "", false);
    }

    static String recipeJson(String name) {
        return "{\"name\": \"" + name + "\", \"ingredients\": [{\"name\": \"Eggs\", \"amount\": \"2\"}],"
                + " \"instructions\": [\"Beat the eggs\", \"Cook gently\"], \"cookingTime\": \"10 minutes\","
                + " \"mealType\": \"Dinner\", \"servings\": \"2\", \"notes\": \"\"}";
    }

    static String reply(String message, String field) {
        return "{\"flagged\": false, \"message\": \"" + message + "\", \"invalidProfileFields\": [], " + field + "}";
    }

    static String flagged(String message) {
        return "{\"flagged\": true, \"message\": \"" + message + "\", \"invalidProfileFields\": []}";
    }
}
