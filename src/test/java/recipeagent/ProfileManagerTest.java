package recipeagent;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ProfileManagerTest {
    private ProfileManager manager;

    @BeforeEach
    void setUp() throws Exception {
        TestData.resetManagers();
        manager = ProfileManager.getInstance();
    }

    @Test
    void theFiveSettingsStartBlank() {
        assertEquals(5, manager.getSettings().size());
        assertTrue(manager.getSettings().values().stream().allMatch(String::isEmpty));
    }

    @Test
    void settingsCanBeStoredAndCleared() {
        assertTrue(manager.setSetting("Dietary restrictions", "vegetarian"));
        assertEquals("vegetarian", manager.getSetting("Dietary restrictions"));
        manager.clearSetting("Dietary restrictions");
        assertEquals("", manager.getSetting("Dietary restrictions"));
    }

    @Test
    void unknownSettingsAreNeverAdded() {
        assertFalse(manager.setSetting("Shoe size", "9"));
        manager.clearSetting("Shoe size");
        assertEquals(5, manager.getSettings().size());
    }

    @Test
    void changingTheReturnedMapDoesNotChangeTheProfile() {
        manager.getSettings().put("Dietary restrictions", "vegan");
        assertEquals("", manager.getSetting("Dietary restrictions"));
    }
}
