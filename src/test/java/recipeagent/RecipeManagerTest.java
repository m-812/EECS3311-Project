package recipeagent;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RecipeManagerTest {
    private RecipeManager manager;

    @BeforeEach
    void setUp() throws Exception {
        TestData.resetManagers();
        manager = RecipeManager.getInstance();
    }

    @Test
    void savedRecipeCanBeRetrievedById() {
        Recipe omelette = TestData.recipe("Omelette");
        assertTrue(manager.saveRecipe(omelette));
        assertSame(omelette, manager.getRecipe(omelette.getId()));
        assertEquals(List.of(omelette), manager.getRecipes());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "Omelette", "OMELETTE"})
    void blankAndDuplicateNamesAreRejected(String name) {
        manager.saveRecipe(TestData.recipe("Omelette"));
        assertFalse(manager.saveRecipe(TestData.recipe(name)));
        assertEquals(1, manager.getRecipes().size());
    }

    @Test
    void idsAreNotReusedAfterARemoval() {
        Recipe first = TestData.recipe("Omelette");
        Recipe second = TestData.recipe("Soup");
        manager.saveRecipe(first);
        assertTrue(manager.removeRecipe(first.getId()));
        manager.saveRecipe(second);
        assertNotEquals(first.getId(), second.getId());
        assertNull(manager.getRecipe(first.getId()));
    }

    @Test
    void updateChangesTheContentsButKeepsIdAndFavourite() {
        Recipe omelette = TestData.recipe("Omelette");
        manager.saveRecipe(omelette);
        manager.setFavourite(omelette.getId(), true);
        Recipe changed = TestData.recipe("Cheese Omelette");
        changed.setServings("4");
        assertTrue(manager.updateRecipe(omelette.getId(), changed));
        Recipe saved = manager.getRecipe(omelette.getId());
        assertEquals("Cheese Omelette", saved.getName());
        assertEquals("4", saved.getServings());
        assertTrue(saved.isFavourite());
    }

    @Test
    void updateRejectsBlankAndTakenNames() {
        Recipe omelette = TestData.recipe("Omelette");
        manager.saveRecipe(omelette);
        manager.saveRecipe(TestData.recipe("Soup"));
        assertFalse(manager.updateRecipe(omelette.getId(), TestData.recipe(" ")));
        assertFalse(manager.updateRecipe(omelette.getId(), TestData.recipe("soup")));
        assertEquals("Omelette", omelette.getName());
    }

    @Test
    void updateCanChangeOnlyTheCapitalsInAName() {
        Recipe omelette = TestData.recipe("omelette");
        manager.saveRecipe(omelette);
        assertTrue(manager.updateRecipe(omelette.getId(), TestData.recipe("Omelette")));
        assertEquals("Omelette", omelette.getName());
    }

    @Test
    void unknownIdsAreRejected() {
        assertNull(manager.getRecipe("99"));
        assertFalse(manager.removeRecipe("99"));
        assertFalse(manager.setFavourite("99", true));
        assertFalse(manager.updateRecipe("99", TestData.recipe("Omelette")));
    }

    @Test
    void favouritesListsOnlyFavouriteRecipes() {
        Recipe omelette = TestData.recipe("Omelette");
        manager.saveRecipe(omelette);
        manager.saveRecipe(TestData.recipe("Soup"));
        manager.setFavourite(omelette.getId(), true);
        assertEquals(List.of(omelette), manager.getFavourites());
        manager.setFavourite(omelette.getId(), false);
        assertTrue(manager.getFavourites().isEmpty());
    }
}
