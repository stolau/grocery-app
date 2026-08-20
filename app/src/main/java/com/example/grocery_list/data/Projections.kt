package com.example.grocery_list.data

/**
 * One row of execute mode, already in walk order. [aislePosition] is null exactly when the grocery
 * has no placement in this list's market — that null is what the UNSORTED band renders.
 */
data class ExecuteRow(
    val itemId: Long,
    val groceryId: Long,
    val groceryName: String,
    val amount: Double,
    val unit: String,
    val collected: Boolean,
    val aisleId: Long?,
    val aislePosition: Int?,
    val aisleName: String?,
)

/** One recipe chip on a row. A null [recipeId] is the "single item" chip. */
data class RowSource(
    val listItemId: Long,
    val recipeId: Long?,
    val recipeName: String?,
    val amount: Double,
    val unit: String,
)

data class MarketSummary(
    val marketId: Long,
    val name: String,
    val aisleCount: Int,
    val mappedCount: Int,
    val unmappedCount: Int,
)

data class ListSummary(
    val listId: Long,
    val name: String,
    val date: Long,
    val marketName: String,
    val phase: ListPhase,
    val total: Int,
    val collected: Int,
    val unsorted: Int,
)
