package de.lau5er.whatsthere.ui.pantry

// How the pantry list is ordered; chosen on the pantry page and kept on this device.
enum class PantrySort { Name, Quantity }

// Alphabetical (umlauts as their base letter, as in a German dictionary), or what is running low first.
// Never by last change: changing a quantity must not move the item away under the finger.
internal fun sortPantry(items: List<PantryItem>, sort: PantrySort): List<PantryItem> {
    val byName = compareBy<PantryItem> { sortKey(it.name) }.thenBy { it.name }.thenBy { it.id }
    return when (sort) {
        PantrySort.Name -> items.sortedWith(byName)
        PantrySort.Quantity -> items.sortedWith(compareBy<PantryItem> { it.quantity }.then(byName))
    }
}

private fun sortKey(name: String) = name.lowercase()
    .replace("ä", "a").replace("ö", "o").replace("ü", "u").replace("ß", "ss")
