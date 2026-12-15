package recipeagent;

import static java.time.DayOfWeek.*;
import static org.junit.jupiter.api.Assertions.*;
import static recipeagent.MealTime.*;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MealPlanManagerTest {
    private MealPlanManager manager;
    private Recipe omelette = TestData.recipe("Omelette");
    private Recipe soup = TestData.recipe("Soup");

    @BeforeEach
    void setUp() throws Exception {
        TestData.resetManagers();
        manager = MealPlanManager.getInstance();
    }

    @Test
    void theWeekStartsWithTwentyOneEmptySlots() {
        assertEquals(21, manager.getSlots().size());
        assertTrue(manager.getPlannedRecipes().isEmpty());
    }

    @Test
    void theFirstAndLastSlotsCanBeFilledAndCleared() {
        assertTrue(manager.assignRecipe(MONDAY, BREAKFAST, omelette));
        assertTrue(manager.assignRecipe(SUNDAY, DINNER, soup));
        assertEquals(List.of(omelette, soup), manager.getPlannedRecipes());
        manager.clearSlot(MONDAY, BREAKFAST);
        assertNull(manager.getSlot(MONDAY, BREAKFAST).getRecipe());
        assertEquals(List.of(soup), manager.getPlannedRecipes());
    }

    @Test
    void aRecipePlannedTwiceIsListedTwice() {
        manager.assignRecipe(MONDAY, DINNER, omelette);
        manager.assignRecipe(TUESDAY, DINNER, omelette);
        assertEquals(List.of(omelette, omelette), manager.getPlannedRecipes());
    }

    @Test
    void applyingAPlanKeepsTheSlotsItDoesNotFill() {
        manager.assignRecipe(MONDAY, LUNCH, omelette);
        manager.assignRecipe(MONDAY, DINNER, omelette);
        manager.applyPlan(List.of(new MealSlot(MONDAY, DINNER, soup), new MealSlot(MONDAY, LUNCH, null)));
        assertSame(omelette, manager.getSlot(MONDAY, LUNCH).getRecipe());
        assertSame(soup, manager.getSlot(MONDAY, DINNER).getRecipe());
    }

    @Test
    void clearingThePlanEmptiesEverySlot() {
        manager.assignRecipe(FRIDAY, LUNCH, omelette);
        manager.clearPlan();
        assertTrue(manager.getPlannedRecipes().isEmpty());
        assertEquals(21, manager.getSlots().size());
    }
}
