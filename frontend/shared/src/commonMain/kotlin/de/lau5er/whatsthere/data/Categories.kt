package de.lau5er.whatsthere.data

import de.lau5er.whatsthere.R

// Store aisles, same keys as the server (ProductCategories). Order = order on the shopping list.
object Categories {
    val all = listOf("produce", "bakery", "dairy", "meat_fish", "frozen", "staples", "snacks", "drinks", "household", "other")

    fun label(key: String?): Int = when (key) {
        "produce" -> R.string.cat_produce
        "bakery" -> R.string.cat_bakery
        "dairy" -> R.string.cat_dairy
        "meat_fish" -> R.string.cat_meat_fish
        "frozen" -> R.string.cat_frozen
        "staples" -> R.string.cat_staples
        "snacks" -> R.string.cat_snacks
        "drinks" -> R.string.cat_drinks
        "household" -> R.string.cat_household
        "other" -> R.string.cat_other
        else -> R.string.cat_none
    }

    // As a group heading, "no aisle" reads better than the picker's "None".
    fun header(key: String?): Int = if (key == null) R.string.cat_uncategorized else label(key)
}

// Where something is kept at home; same keys as the server.
object Locations {
    val all = listOf("fridge", "freezer", "cupboard")

    fun label(key: String?): Int = when (key) {
        "fridge" -> R.string.loc_fridge
        "freezer" -> R.string.loc_freezer
        "cupboard" -> R.string.loc_cupboard
        else -> R.string.loc_none
    }

    // A sensible default for a scanned product; fruit and the like stay open.
    fun fromCategory(category: String?): String? = when (category) {
        "frozen" -> "freezer"
        "dairy", "meat_fish" -> "fridge"
        "staples", "snacks", "drinks" -> "cupboard"
        else -> null
    }
}
