package recipeagent;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PantryManagerTest {
    private PantryManager manager;

    @BeforeEach
    void setUp() throws Exception {
        TestData.resetManagers();
        manager = PantryManager.getInstance();
    }

    @Test
    void itemsAreFoundWhateverTheCapitals() {
        assertTrue(manager.addItem(new PantryItem("Eggs", "6")));
        assertEquals("6", manager.getItem("eggs").getQuantity());
        assertFalse(manager.addItem(new PantryItem("EGGS", "12")));
        assertEquals(1, manager.getItems().size());
    }

    @ParameterizedTest
    @CsvSource({"1, true", "50, true", "51, false"})
    void nameLengthLimitIsFiftyCharacters(int length, boolean accepted) {
        assertEquals(accepted, manager.addItem(new PantryItem("a".repeat(length), "1")));
    }

    @ParameterizedTest
    @CsvSource({"'', 6", "'  ', 6", "Eggs, ''", "Eggs, '  '"})
    void blankNamesAndQuantitiesAreRejected(String name, String quantity) {
        assertFalse(manager.addItem(new PantryItem(name, quantity)));
        assertTrue(manager.getItems().isEmpty());
    }

    @Test
    void quantityCanBeUpdated() {
        manager.addItem(new PantryItem("Eggs", "6"));
        assertTrue(manager.updateItem("eggs", "2"));
        assertFalse(manager.updateItem("eggs", " "));
        assertFalse(manager.updateItem("Milk", "1 L"));
        assertEquals("2", manager.getItem("Eggs").getQuantity());
    }

    @Test
    void itemsCanBeRemovedOnce() {
        manager.addItem(new PantryItem("Eggs", "6"));
        assertTrue(manager.removeItem("EGGS"));
        assertFalse(manager.removeItem("EGGS"));
        assertNull(manager.getItem("Eggs"));
    }
}
