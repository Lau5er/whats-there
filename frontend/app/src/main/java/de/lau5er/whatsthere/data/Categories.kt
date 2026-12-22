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
}
