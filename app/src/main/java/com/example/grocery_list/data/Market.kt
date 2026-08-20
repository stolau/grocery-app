package com.example.grocery_list.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** A shop the household walks. Its aisles carry the walk order a list is drafted against. */
@Entity(tableName = "markets")
data class Market(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
)
