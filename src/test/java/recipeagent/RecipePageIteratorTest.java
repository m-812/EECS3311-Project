package recipeagent;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RecipePageIteratorTest {
    private List<Recipe> recipes(int count) {
        List<Recipe> recipes = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            recipes.add(TestData.recipe("Recipe " + i));
        }
        return recipes;
    }

    @ParameterizedTest
    @CsvSource({"0, 1, 0", "1, 1, 1", "24, 1, 24", "25, 2, 1", "48, 2, 24", "49, 3, 1"})
    void pagesSplitAtTwentyFour(int count, int pages, int lastPageSize) {
        RecipePageIterator iterator = new RecipePageIterator(recipes(count), RecipeController.PAGE_SIZE);
        int seen = 0;
        List<Recipe> page = List.of();
        while (iterator.hasNext()) {
            page = iterator.next();
            seen++;
        }
        assertEquals(pages, seen);
        assertEquals(lastPageSize, page.size());
    }

    @Test
    void previousGoesBackToTheSamePage() {
        RecipePageIterator iterator = new RecipePageIterator(recipes(30), 24);
        List<Recipe> first = iterator.next();
        assertFalse(iterator.hasPrevious());
        iterator.next();
        assertTrue(iterator.hasPrevious());
        assertEquals(first, iterator.previous());
        assertFalse(iterator.hasPrevious());
    }

    @Test
    void laterChangesToTheListDoNotAffectPaging() {
        List<Recipe> recipes = recipes(2);
        RecipePageIterator iterator = new RecipePageIterator(recipes, 24);
        recipes.clear();
        assertEquals(2, iterator.next().size());
    }
}
