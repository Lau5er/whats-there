package de.lau5er.whatsthere.data

import de.lau5er.whatsthere.resources.*
import org.jetbrains.compose.resources.StringResource

// Store aisles, same keys as the server (ProductCategories). Order = order on the shopping list.
object Categories {
    val all = listOf("produce", "bakery", "dairy", "meat_fish", "frozen", "staples", "snacks", "drinks", "household", "other")

    fun label(key: String?): StringResource = when (key) {
        "produce" -> Res.string.cat_produce
        "bakery" -> Res.string.cat_bakery
        "dairy" -> Res.string.cat_dairy
        "meat_fish" -> Res.string.cat_meat_fish
        "frozen" -> Res.string.cat_frozen
        "staples" -> Res.string.cat_staples
        "snacks" -> Res.string.cat_snacks
        "drinks" -> Res.string.cat_drinks
        "household" -> Res.string.cat_household
        "other" -> Res.string.cat_other
        else -> Res.string.cat_none
    }

    // As a group heading, "no aisle" reads better than the picker's "None".
    fun header(key: String?): StringResource = if (key == null) Res.string.cat_uncategorized else label(key)
}

// Where something is kept at home; same keys as the server.
object Locations {
    val all = listOf("fridge", "freezer", "cupboard")

    fun label(key: String?): StringResource = when (key) {
        "fridge" -> Res.string.loc_fridge
        "freezer" -> Res.string.loc_freezer
        "cupboard" -> Res.string.loc_cupboard
        else -> Res.string.loc_none
    }

    // A sensible default for a scanned product; fruit and the like stay open.
    fun fromCategory(category: String?): String? = when (category) {
        "frozen" -> "freezer"
        "dairy", "meat_fish" -> "fridge"
        "staples", "snacks", "drinks" -> "cupboard"
        else -> null
    }
}
