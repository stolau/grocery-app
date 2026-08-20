package com.example.grocery_list.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * GL-1's acceptance, and it is instrumented rather than local on purpose: the ordering query has to
 * run against the **platform** SQLite. `NULLS LAST` needs 3.30 / API 30 and this app ships to
 * minSdk 26, so a JVM test against a modern bundled SQLite would pass while the app crashed on a
 * real API 26 device. **Run this on an API 26 emulator**, not only on a current one.
 */
@RunWith(AndroidJUnit4::class)
class GroceryStoreTest {

    private lateinit var db: GroceryDatabase
    private lateinit var repo: GroceryRepository

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(), GroceryDatabase::class.java,
        ).build()
        repo = GroceryRepository(db)
    }

    @After fun close() = db.close()

    @Test fun unmappedGroceryFallsToTheEndInsteadOfDisappearing() = runBlocking {
        val market = db.marketDao().insert(Market(name = "Lidl Zapad"))
        val aisle = db.aisleDao().insert(Aisle(marketId = market, position = 6, name = "Pasta & Rice"))
        val list = db.listDao().insert(
            ShoppingList(name = "Saturday", date = 0, marketId = market, phase = ListPhase.SHOPPING)
        )
        val mapped = repo.groceryFor("Lasagne sheets")
        val unmapped = repo.groceryFor("Feta")
        db.placementDao().put(GroceryPlacement(mapped.id, market, aisle))
        repo.addGrocery(list, mapped.id, 1.0, "pack")
        repo.addGrocery(list, unmapped.id, 1.0, "pcs")

        val rows = db.listDao().observeExecuteRows(list, market).first()

        assertEquals(listOf("Lasagne sheets", "Feta"), rows.map { it.groceryName })
        assertEquals(6, rows.first().aislePosition)
        // The unmapped row is present with a null aisle — it did not vanish, which is what a market
        // predicate in the WHERE clause instead of the ON clause would have done.
        assertNull(rows.last().aislePosition)
    }

    @Test fun twoRecipesWantingOneGroceryMakeOneRowAndRemovalKeepsTheOther() = runBlocking {
        val market = db.marketDao().insert(Market(name = "Lidl Zapad"))
        val list = db.listDao().insert(
            ShoppingList(name = "Saturday", date = 0, marketId = market, phase = ListPhase.SHOPPING)
        )
        val passata = repo.groceryFor("Passata")
        val lasagne = db.recipeDao().insert(Recipe(name = "Beef Lasagne", servings = 6))
        val shakshuka = db.recipeDao().insert(Recipe(name = "Shakshuka", servings = 2))
        db.recipeDao().insertIngredient(RecipeIngredient(recipeId = lasagne, groceryId = passata.id, amount = 2.0, unit = "jar"))
        db.recipeDao().insertIngredient(RecipeIngredient(recipeId = shakshuka, groceryId = passata.id, amount = 1.0, unit = "jar"))

        repo.addRecipeToList(list, lasagne, servings = 6)
        repo.addRecipeToList(list, shakshuka, servings = 2)

        var rows = db.listDao().observeExecuteRows(list, market).first()
        assertEquals(1, rows.size)
        assertEquals(3.0, rows.single().amount, 0.001)
        assertEquals(2, db.listDao().observeSources(list).first().size)

        repo.setCollected(rows.single().itemId, true)
        repo.removeRecipeFromList(list, lasagne)

        rows = db.listDao().observeExecuteRows(list, market).first()
        assertEquals(1, rows.size)
        assertEquals(1.0, rows.single().amount, 0.001)   // Shakshuka's jar survives
        assertTrue(rows.single().collected)              // and so does the collected state
        assertEquals(listOf("Shakshuka"), db.listDao().observeSources(list).first().map { it.recipeName })
    }

    @Test fun removingTheLastRecipeThatWantedARowDeletesIt() = runBlocking {
        val market = db.marketDao().insert(Market(name = "Konzum Centar"))
        val list = db.listDao().insert(
            ShoppingList(name = "Weekly", date = 0, marketId = market, phase = ListPhase.PLAN)
        )
        val basil = repo.groceryFor("Fresh basil")
        val pesto = db.recipeDao().insert(Recipe(name = "Pasta al Pesto", servings = 2))
        db.recipeDao().insertIngredient(RecipeIngredient(recipeId = pesto, groceryId = basil.id, amount = 1.0, unit = "bunch"))

        repo.addRecipeToList(list, pesto, servings = 2)
        assertEquals(1, db.listDao().observeExecuteRows(list, market).first().size)

        repo.removeRecipeFromList(list, pesto)
        assertTrue(db.listDao().observeExecuteRows(list, market).first().isEmpty())
    }

    @Test fun addingARecipeAtMoreServingsScalesTheAmountWithoutTouchingTheRecipe() = runBlocking {
        val market = db.marketDao().insert(Market(name = "Konzum Centar"))
        val list = db.listDao().insert(
            ShoppingList(name = "Weekly", date = 0, marketId = market, phase = ListPhase.PLAN)
        )
        val pineNuts = repo.groceryFor("Pine nuts")
        val pesto = db.recipeDao().insert(Recipe(name = "Pasta al Pesto", servings = 2))
        db.recipeDao().insertIngredient(RecipeIngredient(recipeId = pesto, groceryId = pineNuts.id, amount = 50.0, unit = "g"))

        repo.addRecipeToList(list, pesto, servings = 4)

        assertEquals(100.0, db.listDao().observeExecuteRows(list, market).first().single().amount, 0.001)
        assertEquals(50.0, db.recipeDao().ingredients(pesto).single().amount, 0.001)
    }

    @Test fun oneGroceryRowIsReusedWhateverSpellingAsksForIt() = runBlocking {
        val first = repo.groceryFor("Garlic")
        val second = repo.groceryFor("  garlic ")
        assertEquals(first.id, second.id)
        assertEquals(1, db.groceryDao().observeAll().first().size)
    }

    @Test fun unsortedCountOnTheListCardIsTheSameAntiJoinAsTheBand() = runBlocking {
        val market = db.marketDao().insert(Market(name = "Lidl Zapad"))
        val aisle = db.aisleDao().insert(Aisle(marketId = market, position = 1, name = "Produce"))
        val list = db.listDao().insert(
            ShoppingList(name = "Saturday", date = 0, marketId = market, phase = ListPhase.SHOPPING)
        )
        val mapped = repo.groceryFor("Tomatoes")
        db.placementDao().put(GroceryPlacement(mapped.id, market, aisle))
        repo.addGrocery(list, mapped.id, 2.0, "pcs")
        repo.addGrocery(list, repo.groceryFor("Croissants").id, 4.0, "pcs")

        val summary = db.listDao().observeSummaries().first().single()
        val rows = db.listDao().observeExecuteRows(list, market).first()

        assertEquals(2, summary.total)
        assertEquals(1, summary.unsorted)
        assertEquals(summary.unsorted, rows.count { it.aislePosition == null })
        assertFalse(summary.collected > 0)
    }
}
