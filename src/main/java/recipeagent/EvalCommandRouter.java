package recipeagent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class EvalCommandRouter {
    static final String HELP = """
            Type a cooking question in plain words to chat about recipes, or use one of these commands:
            /recipes [page] - list your saved recipes, 24 per page (★ = favourite). Example: /recipes 2
            /view <recipe name> - show a saved recipe. Example: /view French Toast
            /save <number> - save a recipe from the latest chat suggestions. Example: /save 1
            /add <recipe text> - read a recipe you paste and save it. Example: /add Garlic Fried Rice. Serves 2. 2 cups cooked rice, 2 eggs, 3 cloves garlic. 1. Fry the garlic. 2. Add the rice. 3. Stir in the eggs.
            /search <description> - find saved recipes. Example: /search something quick with eggs
            /edit <recipe name> - open a saved recipe for editing. Example: /edit French Toast
            /ask <change> - ask the AI to change the open recipe's draft. Example: /ask make it dairy-free
            /apply - save the open recipe's draft. Example: /apply
            /discard - throw away the open recipe's draft. Example: /discard
            /plan <criteria> - plan meals for the week. Example: /plan vegetarian dinners for Monday to Wednesday
            /plan-saved <criteria> - plan meals using only saved recipes. Example: /plan-saved quick weekday lunches
            /shopping - shopping list for the planned meals, leaving out what's in the pantry. Example: /shopping
            /shopping-all - shopping list for the planned meals, including what's in the pantry. Example: /shopping-all
            /pantry - show the pantry. Example: /pantry
            /pantry add <name>: <quantity> - add an item or change its quantity. Example: /pantry add Butter: 250 g
            /pantry remove <name> - remove an item. Example: /pantry remove Milk
            /profile - show your profile. Example: /profile
            /profile <setting>: <value> - change a profile setting (Dietary restrictions, Preferred foods, Disliked ingredients, Nutrition goals or Other preferences). Example: /profile Dietary restrictions: vegetarian
            /favourite <recipe name> - mark or unmark a saved recipe as a favourite. Example: /favourite Beef Tacos
            /help - show this list. Example: /help""";

    private RecipeController chatController;
    private RecipeController editController;
    private MealPlanController mealPlanController;
    private PantryController pantryController;
    private ProfileController profileController;
    private List<Recipe> suggestions = new ArrayList<>();
    private Recipe openRecipe;
    private Recipe draft;

    public EvalCommandRouter(AIAgent agent) {
        chatController = new RecipeController(agent);
        editController = new RecipeController(agent);
        mealPlanController = new MealPlanController(agent);
        pantryController = new PantryController();
        profileController = new ProfileController();
    }

    public String handle(String input) {
        String text = input.trim();
        if (text.isEmpty()) {
            return "Nothing was sent. Type a cooking question, or /help to see the commands.";
        }
        if (!text.startsWith("/")) {
            return chat(text);
        }
        String[] parts = text.split("\\s+", 2);
        String command = parts[0].toLowerCase();
        String argument = parts.length < 2 ? "" : unquote(parts[1].trim());
        return switch (command) {
            case "/help" -> HELP;
            case "/recipes" -> recipes(argument);
            case "/view" -> view(argument);
            case "/save" -> save(argument);
            case "/add" -> add(argument);
            case "/search" -> search(argument);
            case "/edit" -> edit(argument);
            case "/ask" -> ask(argument);
            case "/apply" -> apply();
            case "/discard" -> discard();
            case "/plan" -> plan(argument, false);
            case "/plan-saved" -> plan(argument, true);
            case "/shopping" -> shopping(true);
            case "/shopping-all" -> shopping(false);
            case "/pantry" -> pantry(argument);
            case "/profile" -> profile(argument);
            case "/favourite" -> favourite(argument);
            default -> "Unknown command \"" + command + "\", so nothing was changed.\n\n" + HELP;
        };
    }

    private String chat(String text) {
        Map<String, String> before = profileController.getSettings();
        AIResult<List<Recipe>> result = chatController.requestRecommendations(text);
        String reply;
        if (!result.isSuccess() && !result.isFlagged()) {
            reply = problem(result);
        } else {
            reply = result.getMessage();
            if (result.isSuccess() && !result.getData().isEmpty()) {
                suggestions = result.getData();
                List<String> numbers = new ArrayList<>();
                for (int i = 0; i < suggestions.size(); i++) {
                    reply += "\n\n" + CommandLineApp.formatRecipe(suggestions.get(i));
                    numbers.add((i + 1) + " = " + suggestions.get(i).getName());
                }
                reply += "\n\nNot saved yet. To save a recipe, type /save and its number ("
                        + String.join(", ", numbers) + ").";
            }
        }
        return reply + clearedSettings(before);
    }

    private String recipes(String argument) {
        int page = argument.isEmpty() ? 1 : toNumber(argument);
        if (page < 1) {
            return usage("/recipes [page]", "/recipes 2");
        }
        int count = chatController.getRecipes().size();
        int pages = Math.max(1, (count + RecipeController.PAGE_SIZE - 1) / RecipeController.PAGE_SIZE);
        if (page > pages) {
            return "There is no page " + page + ". You have " + count + " saved recipes on " + pages
                    + (pages == 1 ? " page." : " pages.");
        }
        List<Recipe> list = chatController.firstPage();
        for (int i = 1; i < page; i++) {
            list = chatController.nextPage();
        }
        String reply = "Your saved recipes, page " + page + " of " + pages + " (" + count
                + " recipes, ★ = favourite):";
        if (list.isEmpty()) {
            reply += "\n(no recipes)";
        }
        for (int i = 0; i < list.size(); i++) {
            reply += "\n" + ((page - 1) * RecipeController.PAGE_SIZE + i + 1) + ". " + recipeLine(list.get(i));
        }
        if (page < pages) {
            reply += "\nType /recipes " + (page + 1) + " for the next page.";
        }
        return reply;
    }

    private String view(String name) {
        if (name.isEmpty()) {
            return usage("/view <recipe name>", "/view French Toast");
        }
        Recipe recipe = findRecipe(name);
        if (recipe == null) {
            return notFound(name);
        }
        return CommandLineApp.formatRecipe(recipe);
    }

    private String save(String argument) {
        int number = toNumber(argument);
        if (number == -1) {
            return usage("/save <number>", "/save 1");
        }
        if (suggestions.isEmpty()) {
            return "There are no recipe suggestions to save yet, so nothing was saved."
                    + " Ask for recipe ideas in the chat first.";
        }
        if (number < 1 || number > suggestions.size()) {
            return "There is no recipe " + argument + " in the latest suggestions, so nothing was saved."
                    + " Choose a number from 1 to " + suggestions.size() + ".";
        }
        Recipe recipe = suggestions.get(number - 1);
        if (!chatController.saveRecommendedRecipe(recipe)) {
            return "Not saved: you already have a saved recipe called \"" + recipe.getName() + "\".";
        }
        return "Saved \"" + recipe.getName() + "\" to your recipes. You now have "
                + chatController.getRecipes().size() + " saved recipes.";
    }

    private String add(String text) {
        if (text.isEmpty()) {
            return usage("/add <recipe text>", "/add Garlic Fried Rice. Serves 2. 2 cups cooked rice, 2 eggs. 1. Fry"
                    + " the rice. 2. Stir in the eggs.");
        }
        AIResult<Recipe> result = chatController.addPersonalRecipe(text);
        if (result.isSuccess()) {
            return result.getMessage() + "\n\nSaved \"" + result.getData().getName() + "\" to your recipes. You now have "
                    + chatController.getRecipes().size() + " saved recipes.\n\n"
                    + CommandLineApp.formatRecipe(result.getData());
        }
        if (result.isFlagged()) {
            return result.getMessage() + "\n\nNothing was saved.";
        }
        return problem(result) + "\nNothing was saved.";
    }

    private String search(String query) {
        if (query.isEmpty()) {
            return usage("/search <description>", "/search something quick with eggs");
        }
        AIResult<List<Recipe>> result = chatController.searchRecipes(query);
        if (!result.isSuccess() && !result.isFlagged()) {
            return problem(result);
        }
        if (result.isFlagged()) {
            return result.getMessage();
        }
        if (result.getData().isEmpty()) {
            return result.getMessage() + "\n\nNo saved recipes match \"" + query + "\".";
        }
        String reply = result.getMessage() + "\n\nMatching saved recipes:";
        for (int i = 0; i < result.getData().size(); i++) {
            reply += "\n" + (i + 1) + ". " + recipeLine(result.getData().get(i));
        }
        return reply;
    }

    private String edit(String name) {
        if (name.isEmpty()) {
            return usage("/edit <recipe name>", "/edit French Toast");
        }
        Recipe recipe = findRecipe(name);
        if (recipe == null) {
            return notFound(name);
        }
        String reply = "";
        if (openRecipe != null) {
            reply = "Closed \"" + openRecipe.getName() + "\" without saving its draft.\n";
        }
        openRecipe = recipe;
        draft = editController.startEditing(recipe.getId());
        return reply + "Opened \"" + recipe.getName() + "\" for editing. Nothing is saved until you type /apply.\n\n"
                + CommandLineApp.formatRecipe(draft)
                + "\n\nType /ask <change> to ask the AI for a change, /apply to save the draft,"
                + " or /discard to throw it away.";
    }

    private String ask(String change) {
        if (change.isEmpty()) {
            return usage("/ask <change>", "/ask make it dairy-free");
        }
        if (openRecipe == null) {
            return "No recipe is open for editing, so nothing was changed. Type /edit <recipe name> first.";
        }
        Map<String, String> before = profileController.getSettings();
        AIResult<Recipe> result = editController.requestModification(change);
        String reply;
        if (!result.isSuccess() && !result.isFlagged()) {
            reply = problem(result) + "\nThe draft was not changed.";
        } else if (result.isSuccess() && result.getData() != null) {
            reply = result.getMessage() + "\n\nDraft of \"" + openRecipe.getName() + "\" (not saved yet):\n"
                    + CommandLineApp.formatRecipe(draft)
                    + "\n\nType /apply to save this draft or /discard to throw it away.";
        } else {
            reply = result.getMessage() + "\n\nThe draft was not changed.";
        }
        return reply + clearedSettings(before);
    }

    private String apply() {
        if (openRecipe == null) {
            return "No recipe is open for editing, so there is nothing to apply. Type /edit <recipe name> first.";
        }
        if (!editController.saveEdit()) {
            return "The draft couldn't be saved because its name is blank or another recipe already uses it."
                    + " The saved recipe was not changed, and the draft is still open.";
        }
        Recipe saved = openRecipe;
        openRecipe = null;
        return "Saved the draft. The saved recipe is now:\n\n" + CommandLineApp.formatRecipe(saved);
    }

    private String discard() {
        if (openRecipe == null) {
            return "No recipe is open for editing, so there is nothing to discard.";
        }
        editController.cancelEdit();
        Recipe saved = openRecipe;
        openRecipe = null;
        return "Threw away the draft. The saved recipe \"" + saved.getName() + "\" was not changed:\n\n"
                + CommandLineApp.formatRecipe(saved);
    }

    private String plan(String criteria, boolean savedOnly) {
        if (criteria.isEmpty()) {
            return savedOnly ? usage("/plan-saved <criteria>", "/plan-saved quick weekday lunches")
                    : usage("/plan <criteria>", "/plan vegetarian dinners for Monday to Wednesday");
        }
        Map<String, String> before = profileController.getSettings();
        AIResult<List<MealSlot>> result = mealPlanController.generateMealPlan(criteria, savedOnly);
        String reply;
        if (!result.isSuccess() && !result.isFlagged()) {
            reply = problem(result) + "\nThe meal plan was not changed.";
        } else if (result.isFlagged()) {
            reply = result.getMessage() + "\n\nThe meal plan was not changed.";
        } else {
            List<String> filled = new ArrayList<>();
            for (MealSlot slot : result.getData()) {
                filled.add(CommandLineApp.mealTimeName(slot.getMealTime()) + " on "
                        + slot.getDay().name().charAt(0) + slot.getDay().name().substring(1).toLowerCase());
            }
            reply = result.getMessage() + "\n\n" + (filled.isEmpty()
                    ? "No meal slots were filled, so the meal plan was not changed."
                    : "Filled " + filled.size() + (filled.size() == 1 ? " meal slot: " : " meal slots: ")
                    + String.join(", ", filled) + ". Every other slot was left as it was.")
                    + "\n\nMeal plan (\"(new)\" = written by the AI, not saved):\n"
                    + CommandLineApp.formatWeek(mealPlanController.getSlots());
        }
        return reply + clearedSettings(before);
    }

    private String shopping(boolean usePantry) {
        int planned = 0;
        for (MealSlot slot : mealPlanController.getSlots()) {
            if (slot.getRecipe() != null) {
                planned++;
            }
        }
        if (planned == 0) {
            return "The meal plan is empty, so there is nothing to shop for. Type /plan <criteria> first.";
        }
        AIResult<List<Ingredient>> result = mealPlanController.generateShoppingList(usePantry);
        if (!result.isSuccess() && !result.isFlagged()) {
            return problem(result);
        }
        if (result.isFlagged()) {
            return result.getMessage();
        }
        String reply = result.getMessage() + "\n\nShopping list for " + planned
                + (planned == 1 ? " planned meal" : " planned meals")
                + (usePantry ? ", leaving out what's in the pantry:" : ", including what's in the pantry:");
        if (result.getData().isEmpty()) {
            reply += "\n(nothing to buy)";
        }
        for (Ingredient ingredient : result.getData()) {
            reply += "\n  - " + ingredient.getName() + ": " + ingredient.getAmount();
        }
        return reply;
    }

    private String pantry(String argument) {
        String lower = argument.toLowerCase();
        if (argument.isEmpty()) {
            return pantryList();
        }
        if (lower.startsWith("add ")) {
            String item = argument.substring(4);
            int colon = item.indexOf(':');
            if (colon < 0 || item.substring(0, colon).isBlank() || item.substring(colon + 1).isBlank()) {
                return usage("/pantry add <name>: <quantity>", "/pantry add Butter: 250 g");
            }
            String name = item.substring(0, colon).trim();
            String quantity = item.substring(colon + 1).trim();
            PantryItem existing = findPantryItem(name);
            if (existing != null) {
                String old = existing.getQuantity();
                pantryController.updateItem(name, quantity);
                return "Changed " + existing.getName() + " from " + old + " to " + quantity + ".\n\n" + pantryList();
            }
            if (!pantryController.addItem(name, quantity)) {
                return "Pantry item names can be at most " + PantryManager.MAX_NAME_LENGTH
                        + " characters long, so nothing was added.";
            }
            return "Added " + name + ": " + quantity + " to the pantry.\n\n" + pantryList();
        }
        if (lower.startsWith("remove ")) {
            String name = argument.substring(7).trim();
            PantryItem existing = findPantryItem(name);
            if (existing == null) {
                return "There is no \"" + name + "\" in the pantry, so nothing was removed.\n\n" + pantryList();
            }
            pantryController.removeItem(name);
            return "Removed " + existing.getName() + " from the pantry.\n\n" + pantryList();
        }
        return "Usage: /pantry, /pantry add <name>: <quantity> or /pantry remove <name>, for example"
                + " /pantry add Butter: 250 g. Nothing was changed.";
    }

    private String profile(String argument) {
        if (argument.isEmpty()) {
            return profileList();
        }
        int colon = argument.indexOf(':');
        if (colon < 0) {
            return usage("/profile <setting>: <value>", "/profile Dietary restrictions: vegetarian");
        }
        String name = argument.substring(0, colon).trim();
        String value = argument.substring(colon + 1).trim();
        for (String setting : profileController.getSettings().keySet()) {
            if (setting.equalsIgnoreCase(name)) {
                profileController.updateSetting(setting, value);
                return (value.isEmpty() ? "Cleared " + setting + "." : "Set " + setting + " to \"" + value + "\".")
                        + "\n\n" + profileList();
            }
        }
        return "There is no profile setting called \"" + name + "\", so nothing was changed. The settings are: "
                + String.join(", ", profileController.getSettings().keySet()) + ".";
    }

    private String favourite(String name) {
        if (name.isEmpty()) {
            return usage("/favourite <recipe name>", "/favourite Beef Tacos");
        }
        Recipe recipe = findRecipe(name);
        if (recipe == null) {
            return notFound(name);
        }
        chatController.setFavourite(recipe.getId(), !recipe.isFavourite());
        return recipe.isFavourite() ? "Marked \"" + recipe.getName() + "\" as a favourite."
                : "\"" + recipe.getName() + "\" is no longer a favourite.";
    }

    private Recipe findRecipe(String name) {
        for (Recipe recipe : chatController.getRecipes()) {
            if (recipe.getName().equalsIgnoreCase(name)) {
                return recipe;
            }
        }
        return null;
    }

    private String notFound(String name) {
        List<String> similar = new ArrayList<>();
        for (Recipe recipe : chatController.getRecipes()) {
            if (similar.size() < 3 && recipe.getName().toLowerCase().contains(name.toLowerCase())) {
                similar.add(recipe.getName());
            }
        }
        String reply = "No saved recipe named \"" + name + "\", so nothing was changed.";
        if (similar.isEmpty()) {
            return reply + " Type /recipes to see your saved recipes.";
        }
        return reply + " Saved recipes with similar names: " + String.join(", ", similar) + ".";
    }

    private PantryItem findPantryItem(String name) {
        for (PantryItem item : pantryController.getItems()) {
            if (item.getName().equalsIgnoreCase(name)) {
                return item;
            }
        }
        return null;
    }

    private String pantryList() {
        String reply = "Pantry:";
        if (pantryController.getItems().isEmpty()) {
            reply += "\n(empty)";
        }
        for (PantryItem item : pantryController.getItems()) {
            reply += "\n  - " + item.getName() + ": " + item.getQuantity();
        }
        return reply;
    }

    private String profileList() {
        String reply = "Profile:";
        for (Map.Entry<String, String> setting : profileController.getSettings().entrySet()) {
            reply += "\n  " + setting.getKey() + ": " + (setting.getValue().isEmpty() ? "(not set)" : setting.getValue());
        }
        return reply;
    }

    private String recipeLine(Recipe recipe) {
        return (recipe.isFavourite() ? "★ " : "") + recipe.getName() + " (" + recipe.getMealType() + ")";
    }

    private String clearedSettings(Map<String, String> before) {
        String reply = "";
        Map<String, String> after = profileController.getSettings();
        for (String name : before.keySet()) {
            if (!before.get(name).isEmpty() && after.get(name).isEmpty()) {
                reply += "\nYour profile setting " + name + " (\"" + before.get(name)
                        + "\") didn't make sense, so it was cleared.";
            }
        }
        return reply.isEmpty() ? "" : "\n" + reply;
    }

    private String problem(AIResult<?> result) {
        if (result.getMessage().startsWith(HttpLLMClient.REQUEST_FAILED)) {
            throw new RuntimeException(result.getMessage());
        }
        return "Something went wrong: " + result.getMessage();
    }

    private String usage(String command, String example) {
        return "Usage: " + command + ", for example " + example + ". Nothing was changed.";
    }

    private String unquote(String text) {
        if (text.length() >= 2 && text.startsWith("\"") && text.endsWith("\"")) {
            return text.substring(1, text.length() - 1).trim();
        }
        return text;
    }

    private int toNumber(String text) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
