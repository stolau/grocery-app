package com.example.grocery_list.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

class Converters {
    @TypeConverter fun phaseToString(phase: ListPhase): String = phase.name
    @TypeConverter fun stringToPhase(value: String): ListPhase = ListPhase.valueOf(value)
}

@Database(
    entities = [
        Market::class, Aisle::class, Grocery::class, GroceryPlacement::class,
        Recipe::class, RecipeIngredient::class,
        ShoppingList::class, ListItem::class, ListItemSource::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class GroceryDatabase : RoomDatabase() {
    abstract fun marketDao(): MarketDao
    abstract fun aisleDao(): AisleDao
    abstract fun groceryDao(): GroceryDao
    abstract fun placementDao(): PlacementDao
    abstract fun recipeDao(): RecipeDao
    abstract fun listDao(): ListDao
}
