package de.lau5er.whatsthere.ui.shopping

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import de.lau5er.whatsthere.data.Categories
import de.lau5er.whatsthere.ui.GroupedRow
import de.lau5er.whatsthere.ui.groupedRows
import kotlin.uuid.Uuid

// The shopping list's rules without UI: filtering, grouping, sharing as text, where to scroll.

data class ShoppingItem(
    val name: String,
    val quantity: Int,
    val isBought: Boolean = false,
    val id: String = kotlin.uuid.Uuid.random().toString(),
    val barcode: String? = null,
    val storeId: String? = null,
    val isGeneric: Boolean = true,
    val imageUrl: String? = null,
    val note: String? = null,
    val category: String? = null,
    val createdByUserId: String? = null,
    val isRestock: Boolean = false
)

// After ticking item [id] (items = state before the tick): if everything above it is ticked, the
// index of the last item of the ticked block from the top (ticking 3, 2, then 1 scrolls to 3); else null.
internal fun autoScrollTarget(items: List<ShoppingItem>, id: String): Int? {
    val index = items.indexOfFirst { it.id == id }
    if (index < 0 || !items.take(index).all(ShoppingItem::isBought)) return null
    val nextOpen = (index + 1 until items.size).firstOrNull { !items[it].isBought } ?: items.size
    return nextOpen - 1
}

internal fun filterShoppingItems(
    items: List<ShoppingItem>,
    searchQuery: String,
    storeId: String?
): List<ShoppingItem> = items.filter { item ->
    (searchQuery.isBlank() || item.name.contains(searchQuery, ignoreCase = true)) &&
        (storeId == null || item.isGeneric || item.storeId == storeId)
}

internal fun shoppingRows(items: List<ShoppingItem>, grouped: Boolean): List<GroupedRow<ShoppingItem>> =
    groupedRows(items, Categories.all, grouped, ShoppingItem::id, ShoppingItem::category)

// The open items as plain text, grouped by aisle, for sharing with someone without the app.
internal fun shareText(listName: String, items: List<ShoppingItem>, categoryLabel: (String?) -> String): String {
    val lines = mutableListOf(listName)
    groupedRows(items.filterNot { it.isBought }, Categories.all, true, ShoppingItem::id, ShoppingItem::category).forEach { row ->
        when (row) {
            is GroupedRow.Header -> lines += listOf("", categoryLabel(row.group))
            is GroupedRow.Item -> lines += buildString {
                append("• ").append(row.item.name)
                if (row.item.quantity > 1) append(" (").append(row.item.quantity).append(")")
                row.item.note?.takeIf { it.isNotBlank() }?.let { append(" – ").append(it) }
            }
        }
    }
    return lines.joinToString("\n")
}
