package com.example.grocery_list.data

import androidx.room.withTransaction

/**
 * The domain operations GL-1 owns. Two of them are rules from SPEC.md rather than plumbing, and
 * both live here so no screen writes a second version of them:
 *
 *  - [addRecipeToList] expands a recipe into individual rows and keeps them linked to it.
 *  - [removeRecipeFromList] takes those rows away again, and only those.
 */
class GroceryRepository(private val db: GroceryDatabase) {

    private val groceries = db.groceryDao()
    private val lists = db.listDao()
    private val recipes = db.recipeDao()

    /** The one place a grocery is created from a typed name. Callers must not roll their own. */
    suspend fun groceryFor(name: String): Grocery {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "a grocery needs a name" }
        groceries.byName(trimmed)?.let { return it }
        val id = groceries.insert(Grocery(name = trimmed))
        // insert() ignores a conflict, so a race on the unique index reads the winner back.
        return if (id > 0) Grocery(id = id, name = trimmed) else groceries.byName(trimmed)!!
    }

    /** Put a grocery on a list on its own — the quick-add path. Source row carries a null recipe. */
    suspend fun addGrocery(listId: Long, groceryId: Long, amount: Double, unit: String) =
        db.withTransaction {
            val item = upsertItem(listId, groceryId, unit)
            lists.insertSource(ListItemSource(listItemId = item, recipeId = null, amount = amount, unit = unit))
            recomputeQuantity(item)
        }

    /**
     * SPEC.md: adding a recipe adds each of its items to the list, and they stay linked to it.
     * Amounts are written **scaled** at this moment; editing the recipe afterwards does not reach
     * back into a list already made.
     */
    suspend fun addRecipeToList(listId: Long, recipeId: Long, servings: Int) = db.withTransaction {
        val recipe = requireNotNull(recipes.byId(recipeId)) { "no recipe $recipeId" }
        val factor = servings.toDouble() / recipe.servings.toDouble()
        for (ingredient in recipes.ingredients(recipeId)) {
            val item = upsertItem(listId, ingredient.groceryId, ingredient.unit)
            lists.insertSource(
                ListItemSource(
                    listItemId = item,
                    recipeId = recipeId,
                    amount = ingredient.amount * factor,
                    unit = ingredient.unit,
                )
            )
            recomputeQuantity(item)
        }
    }

    /**
     * SPEC.md: removing the recipe removes every grocery that recipe contributed — and only those.
     * A row another recipe still asks for survives with its quantity reduced, and keeps `collected`.
     */
    suspend fun removeRecipeFromList(listId: Long, recipeId: Long) = db.withTransaction {
        val touched = lists.sourcesFor(listId, recipeId)
        lists.deleteSourcesOfRecipe(listId, recipeId)
        val orphans = lists.sourcelessItemIds(listId).toSet()
        if (orphans.isNotEmpty()) lists.deleteItems(orphans.toList())
        for (itemId in touched.filterNot { it in orphans }) recomputeQuantity(itemId)
    }

    suspend fun setCollected(itemId: Long, collected: Boolean) = lists.setCollected(itemId, collected)

    private suspend fun upsertItem(listId: Long, groceryId: Long, unit: String): Long =
        lists.itemFor(listId, groceryId)?.id
            ?: lists.insertItem(ListItem(listId = listId, groceryId = groceryId, amount = 0.0, unit = unit))

    /**
     * The parent row's quantity is the sum of its sources, so two recipes wanting Passata read as
     * one row saying "3 jar".
     *
     * **Undecided, and deliberately not guessed at:** when sources disagree about the unit — 50 g
     * from one recipe and 1 pack from another — there is no stated rule and no design file shows
     * the case. This sums the largest unit group and leaves the rest out of the total; callers can
     * ask [hasMixedUnits] and surface it. It needs an author decision before GL-6 ships.
     */
    private suspend fun recomputeQuantity(itemId: Long) {
        val sources = lists.sourcesFor(itemId)
        if (sources.isEmpty()) return
        val byUnit = sources.groupBy { it.unit }
        val (unit, group) = byUnit.maxByOrNull { (_, rows) -> rows.sumOf { it.amount } }!!
        lists.setItemQuantity(itemId, group.sumOf { it.amount }, unit)
    }

    suspend fun hasMixedUnits(itemId: Long): Boolean =
        lists.sourcesFor(itemId).map { it.unit }.distinct().size > 1
}
