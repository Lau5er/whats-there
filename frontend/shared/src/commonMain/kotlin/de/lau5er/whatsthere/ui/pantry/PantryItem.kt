package de.lau5er.whatsthere.ui.pantry

data class PantryItem(
    val id: String,
    val barcode: String? = null,
    val name: String,
    val quantity: Int,
    val targetQuantity: Int? = null,
    val location: String? = null,
    val brand: String? = null,
    val imageUrl: String? = null,
    val storeId: String? = null
)
