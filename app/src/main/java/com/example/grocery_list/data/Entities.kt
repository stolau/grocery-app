package com.example.grocery_list.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * The store GL-1 decided. Three things in here are load-bearing and are not free to change:
 *
 *  1. The **absence** of a [GroceryPlacement] row is what "unsorted in this market" means. There is
 *     no sentinel aisle and no nullable column standing in for it, so one anti-join answers the
 *     UNSORTED band, "N items not in any aisle" and "no aisle · <market>".
 *  2. A [ListItem] is one grocery on one list; the recipes that asked for it are [ListItemSource]
 *     rows beside it. One row can therefore carry two recipe chips and one merged quantity.
 *  3. [Aisle.position] is a sort key, not a unique one — reordering is two plain updates.
 */

@Entity(tableName = "aisles",
    foreignKeys = [ForeignKey(Market::class, ["id"], ["marketId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("marketId")])
data class Aisle(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val marketId: Long,
    /** Walk order, ascending. Not unique: a duplicate sorts stably by id. */
    val position: Int,
    val name: String,
)

@Entity(tableName = "groceries", indices = [Index(value = ["name"], unique = true)])
data class Grocery(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
)

/** Where one grocery sits in one market. No row at all = unsorted in that market. */
@Entity(tableName = "grocery_placements",
    primaryKeys = ["groceryId", "marketId"],
    foreignKeys = [
        ForeignKey(Grocery::class, ["id"], ["groceryId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(Market::class, ["id"], ["marketId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(Aisle::class, ["id"], ["aisleId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("marketId"), Index("aisleId")])
data class GroceryPlacement(
    val groceryId: Long,
    val marketId: Long,
    val aisleId: Long,
)

@Entity(tableName = "recipes")
data class Recipe(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** The servings the stored amounts are written at. The stepper scales at render time only. */
    val servings: Int,
)

@Entity(tableName = "recipe_ingredients",
    foreignKeys = [
        ForeignKey(Recipe::class, ["id"], ["recipeId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(Grocery::class, ["id"], ["groceryId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("recipeId"), Index("groceryId")])
data class RecipeIngredient(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recipeId: Long,
    val groceryId: Long,
    val amount: Double,
    /** Free text — jar, pack, pcs, g, l and bunch all appear across the design set. */
    val unit: String,
)

enum class ListPhase { PLAN, SHOPPING, DONE }

@Entity(tableName = "shopping_lists",
    foreignKeys = [ForeignKey(Market::class, ["id"], ["marketId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("marketId")])
data class ShoppingList(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Epoch day. minSdk 26 has java.time, so LocalDate.toEpochDay is available. */
    val date: Long,
    val marketId: Long,
    val phase: ListPhase,
)

@Entity(tableName = "list_items",
    foreignKeys = [
        ForeignKey(ShoppingList::class, ["id"], ["listId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(Grocery::class, ["id"], ["groceryId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index(value = ["listId", "groceryId"], unique = true), Index("groceryId")])
data class ListItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val listId: Long,
    val groceryId: Long,
    val amount: Double,
    val unit: String,
    /** On the parent row, so "8 of 13 left" counts rows and is never ambiguous. */
    val collected: Boolean = false,
)

/** Why a [ListItem] is on the list. A null [recipeId] is the "single item" chip. */
@Entity(tableName = "list_item_sources",
    foreignKeys = [
        ForeignKey(ListItem::class, ["id"], ["listItemId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(Recipe::class, ["id"], ["recipeId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("listItemId"), Index("recipeId")])
data class ListItemSource(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val listItemId: Long,
    val recipeId: Long?,
    /** Written already scaled, at add time. Editing the recipe later does not reach back in. */
    val amount: Double,
    val unit: String,
)
