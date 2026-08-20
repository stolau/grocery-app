package com.example.grocery_list.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MarketDao {
    @Query("SELECT * FROM markets ORDER BY name")
    fun observeAll(): Flow<List<Market>>

    @Query("SELECT * FROM markets WHERE id = :id")
    suspend fun byId(id: Long): Market?

    @Insert
    suspend fun insert(market: Market): Long

    /**
     * The Markets tab card. `mappedCount` counts this market's placements; `unmappedCount` is the
     * anti-join that also drives the UNSORTED band — one rule, one place.
     */
    @Query("""
        SELECT m.id AS marketId, m.name AS name,
               (SELECT COUNT(*) FROM aisles a WHERE a.marketId = m.id) AS aisleCount,
               (SELECT COUNT(*) FROM grocery_placements p WHERE p.marketId = m.id) AS mappedCount,
               (SELECT COUNT(*) FROM groceries g
                 WHERE NOT EXISTS (SELECT 1 FROM grocery_placements p
                                    WHERE p.groceryId = g.id AND p.marketId = m.id)) AS unmappedCount
          FROM markets m ORDER BY m.name
    """)
    fun observeSummaries(): Flow<List<MarketSummary>>
}

@Dao
interface AisleDao {
    @Query("SELECT * FROM aisles WHERE marketId = :marketId ORDER BY position, id")
    fun observeForMarket(marketId: Long): Flow<List<Aisle>>

    @Insert
    suspend fun insert(aisle: Aisle): Long

    @Update
    suspend fun update(aisle: Aisle)

    @Query("DELETE FROM aisles WHERE id = :aisleId")
    suspend fun delete(aisleId: Long)

    @Query("UPDATE aisles SET position = :position WHERE id = :aisleId")
    suspend fun setPosition(aisleId: Long, position: Int)

    @Query("SELECT COUNT(*) FROM grocery_placements WHERE aisleId = :aisleId")
    suspend fun groceryCount(aisleId: Long): Int
}

@Dao
interface GroceryDao {
    @Query("SELECT * FROM groceries ORDER BY name")
    fun observeAll(): Flow<List<Grocery>>

    @Query("SELECT * FROM groceries WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun byName(name: String): Grocery?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(grocery: Grocery): Long

    @Query("SELECT * FROM groceries WHERE name LIKE '%' || :fragment || '%' ORDER BY name LIMIT :limit")
    suspend fun matching(fragment: String, limit: Int): List<Grocery>
}

@Dao
interface PlacementDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(placement: GroceryPlacement)

    @Query("DELETE FROM grocery_placements WHERE groceryId = :groceryId AND marketId = :marketId")
    suspend fun clear(groceryId: Long, marketId: Long)

    @Query("SELECT * FROM grocery_placements WHERE marketId = :marketId")
    fun observeForMarket(marketId: Long): Flow<List<GroceryPlacement>>
}

@Dao
interface RecipeDao {
    @Query("SELECT * FROM recipes ORDER BY name")
    fun observeAll(): Flow<List<Recipe>>

    @Query("SELECT * FROM recipes WHERE id = :id")
    suspend fun byId(id: Long): Recipe?

    @Insert
    suspend fun insert(recipe: Recipe): Long

    @Update
    suspend fun update(recipe: Recipe)

    @Query("SELECT * FROM recipe_ingredients WHERE recipeId = :recipeId ORDER BY id")
    fun observeIngredients(recipeId: Long): Flow<List<RecipeIngredient>>

    @Query("SELECT * FROM recipe_ingredients WHERE recipeId = :recipeId ORDER BY id")
    suspend fun ingredients(recipeId: Long): List<RecipeIngredient>

    @Insert
    suspend fun insertIngredient(ingredient: RecipeIngredient): Long
}

@Dao
interface ListDao {
    @Insert
    suspend fun insert(list: ShoppingList): Long

    @Query("SELECT * FROM shopping_lists WHERE id = :id")
    suspend fun byId(id: Long): ShoppingList?

    /**
     * Execute mode, in walk order.
     *
     * Two things here are not free to change. The market predicate sits in the LEFT JOIN's `ON`,
     * never the `WHERE`: in the `WHERE` the outer join collapses to an inner one and the UNSORTED
     * band silently disappears. And the null-ordering is written `(a.position IS NULL)` rather than
     * `NULLS LAST`, which needs SQLite 3.30 / API 30 while this app ships to minSdk 26.
     */
    @Query("""
        SELECT i.id AS itemId, i.groceryId AS groceryId, g.name AS groceryName,
               i.amount AS amount, i.unit AS unit, i.collected AS collected,
               a.id AS aisleId, a.position AS aislePosition, a.name AS aisleName
          FROM list_items i
          JOIN groceries g ON g.id = i.groceryId
          LEFT JOIN grocery_placements p
                 ON p.groceryId = i.groceryId AND p.marketId = :listMarketId
          LEFT JOIN aisles a ON a.id = p.aisleId
         WHERE i.listId = :listId
         ORDER BY (a.position IS NULL), a.position, g.name
    """)
    fun observeExecuteRows(listId: Long, listMarketId: Long): Flow<List<ExecuteRow>>

    @Query("""
        SELECT s.listItemId AS listItemId, s.recipeId AS recipeId, r.name AS recipeName,
               s.amount AS amount, s.unit AS unit
          FROM list_item_sources s
          LEFT JOIN recipes r ON r.id = s.recipeId
         WHERE s.listItemId IN (SELECT id FROM list_items WHERE listId = :listId)
         ORDER BY s.id
    """)
    fun observeSources(listId: Long): Flow<List<RowSource>>

    @Query("""
        SELECT l.id AS listId, l.name AS name, l.date AS date, m.name AS marketName,
               l.phase AS phase,
               (SELECT COUNT(*) FROM list_items i WHERE i.listId = l.id) AS total,
               (SELECT COUNT(*) FROM list_items i WHERE i.listId = l.id AND i.collected) AS collected,
               (SELECT COUNT(*) FROM list_items i
                 WHERE i.listId = l.id
                   AND NOT EXISTS (SELECT 1 FROM grocery_placements p
                                    WHERE p.groceryId = i.groceryId AND p.marketId = l.marketId)) AS unsorted
          FROM shopping_lists l JOIN markets m ON m.id = l.marketId
         ORDER BY l.date DESC
    """)
    fun observeSummaries(): Flow<List<ListSummary>>

    @Query("SELECT * FROM list_items WHERE listId = :listId AND groceryId = :groceryId")
    suspend fun itemFor(listId: Long, groceryId: Long): ListItem?

    @Insert
    suspend fun insertItem(item: ListItem): Long

    @Query("UPDATE list_items SET amount = :amount, unit = :unit WHERE id = :itemId")
    suspend fun setItemQuantity(itemId: Long, amount: Double, unit: String)

    @Query("UPDATE list_items SET collected = :collected WHERE id = :itemId")
    suspend fun setCollected(itemId: Long, collected: Boolean)

    @Insert
    suspend fun insertSource(source: ListItemSource): Long

    @Query("SELECT * FROM list_item_sources WHERE listItemId = :itemId ORDER BY id")
    suspend fun sourcesFor(itemId: Long): List<ListItemSource>

    /** The rows a recipe removal will touch, read before its sources are deleted. */
    @Query("""
        SELECT DISTINCT s.listItemId FROM list_item_sources s
          JOIN list_items i ON i.id = s.listItemId
         WHERE i.listId = :listId AND s.recipeId = :recipeId
    """)
    suspend fun sourcesFor(listId: Long, recipeId: Long): List<Long>

    @Query("""
        DELETE FROM list_item_sources
         WHERE recipeId = :recipeId
           AND listItemId IN (SELECT id FROM list_items WHERE listId = :listId)
    """)
    suspend fun deleteSourcesOfRecipe(listId: Long, recipeId: Long)

    @Query("""
        SELECT id FROM list_items
         WHERE listId = :listId
           AND NOT EXISTS (SELECT 1 FROM list_item_sources s WHERE s.listItemId = list_items.id)
    """)
    suspend fun sourcelessItemIds(listId: Long): List<Long>

    @Query("DELETE FROM list_items WHERE id IN (:itemIds)")
    suspend fun deleteItems(itemIds: List<Long>)
}
