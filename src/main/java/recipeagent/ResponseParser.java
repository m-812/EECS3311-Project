package recipeagent;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import com.google.gson.stream.JsonReader;
import java.io.StringReader;
import java.lang.reflect.Type;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class ResponseParser {
    public AIResult<List<Recipe>> parseRecipes(String json) {
        JsonObject reply = JsonParser.parseString(extractJson(json)).getAsJsonObject();
        String message = message(reply);
        if (reply.get("flagged").getAsBoolean()) {
            return AIResult.flagged(message);
        }
        List<Recipe> recipes = list(reply.get("recipes"), new TypeToken<List<Recipe>>() {}.getType());
        recipes.removeIf(Objects::isNull);
        for (Recipe recipe : recipes) {
            complete(recipe);
        }
        return AIResult.success(recipes, message);
    }

    public AIResult<Recipe> parseRecipe(String json) {
        JsonObject reply = JsonParser.parseString(extractJson(json)).getAsJsonObject();
        String message = message(reply);
        if (reply.get("flagged").getAsBoolean()) {
            return AIResult.flagged(message);
        }
        Recipe recipe = new Gson().fromJson(reply.get("recipe"), Recipe.class);
        return AIResult.success(complete(recipe), message);
    }

    public AIResult<List<String>> parseIds(String json) {
        JsonObject reply = JsonParser.parseString(extractJson(json)).getAsJsonObject();
        String message = message(reply);
        if (reply.get("flagged").getAsBoolean()) {
            return AIResult.flagged(message);
        }
        List<String> ids = list(reply.get("ids"), new TypeToken<List<String>>() {}.getType());
        return AIResult.success(ids, message);
    }

    public AIResult<List<MealSlot>> parseMealPlan(String json, List<Recipe> savedRecipes) {
        JsonObject reply = JsonParser.parseString(extractJson(json)).getAsJsonObject();
        String message = message(reply);
        if (reply.get("flagged").getAsBoolean()) {
            return AIResult.flagged(message);
        }
        List<MealSlot> slots = new ArrayList<>();
        List<JsonElement> elements = list(reply.get("slots"), new TypeToken<List<JsonElement>>() {}.getType());
        for (JsonElement element : elements) {
            try {
                JsonObject slot = element.getAsJsonObject();
                Recipe recipe = complete(new Gson().fromJson(slot.get("recipe"), Recipe.class));
                JsonElement recipeId = slot.get("recipeId");
                for (Recipe saved : savedRecipes) {
                    if (recipeId != null && !recipeId.isJsonNull() && saved.getId().equals(recipeId.getAsString())) {
                        recipe = saved;
                    }
                }
                if (recipe != null) {
                    DayOfWeek day = DayOfWeek.valueOf(slot.get("day").getAsString().toUpperCase());
                    MealTime time = MealTime.valueOf(slot.get("mealTime").getAsString().toUpperCase());
                    slots.add(new MealSlot(day, time, recipe));
                }
            } catch (RuntimeException e) {
            }
        }
        return AIResult.success(slots, message);
    }

    public AIResult<List<Ingredient>> parseIngredients(String json) {
        JsonObject reply = JsonParser.parseString(extractJson(json)).getAsJsonObject();
        String message = message(reply);
        if (reply.get("flagged").getAsBoolean()) {
            return AIResult.flagged(message);
        }
        List<Ingredient> ingredients = list(reply.get("ingredients"), new TypeToken<List<Ingredient>>() {}.getType());
        ingredients.removeIf(Objects::isNull);
        return AIResult.success(ingredients, message);
    }

    public List<String> parseInvalidProfileFields(String json) {
        JsonObject reply = JsonParser.parseString(extractJson(json)).getAsJsonObject();
        return list(reply.get("invalidProfileFields"), new TypeToken<List<String>>() {}.getType());
    }

    private String message(JsonObject reply) {
        JsonElement message = reply.get("message");
        return message == null || message.isJsonNull() ? "" : message.getAsString();
    }

    private <T> List<T> list(JsonElement value, Type type) {
        if (value == null || value.isJsonNull()) {
            return new ArrayList<>();
        }
        return new Gson().fromJson(value, type);
    }

    private Recipe complete(Recipe recipe) {
        if (recipe == null) {
            return null;
        }
        if (recipe.getIngredients() == null) {
            recipe.setIngredients(new ArrayList<>());
        }
        recipe.getIngredients().removeIf(Objects::isNull);
        if (recipe.getInstructions() == null) {
            recipe.setInstructions(new ArrayList<>());
        }
        recipe.setName(Objects.toString(recipe.getName(), ""));
        recipe.setCookingTime(Objects.toString(recipe.getCookingTime(), ""));
        recipe.setMealType(Objects.toString(recipe.getMealType(), ""));
        recipe.setServings(Objects.toString(recipe.getServings(), ""));
        recipe.setNotes(Objects.toString(recipe.getNotes(), ""));
        return recipe;
    }

    private String extractJson(String raw) {
        String found = null;
        for (int i = 0; i < raw.length(); i++) {
            if (raw.charAt(i) == '{') {
                try {
                    JsonElement element = JsonParser.parseReader(new JsonReader(new StringReader(raw.substring(i))));
                    if (element.isJsonObject() && element.getAsJsonObject().has("flagged")) {
                        found = element.toString();
                    }
                } catch (JsonParseException e) {
                }
            }
        }
        if (found == null) {
            throw new RuntimeException("The AI's reply couldn't be read.");
        }
        return found;
    }
}
