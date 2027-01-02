package de.lau5er.whatsthere.ui.pantry

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.lau5er.whatsthere.resources.Res
import de.lau5er.whatsthere.resources.add_to_shopping_list
import de.lau5er.whatsthere.resources.hide_alternatives
import de.lau5er.whatsthere.resources.rename_group
import de.lau5er.whatsthere.resources.show_alternatives
import de.lau5er.whatsthere.ui.ItemCard
import de.lau5er.whatsthere.ui.theme.TextDark
import de.lau5er.whatsthere.ui.theme.TextMedium
import de.lau5er.whatsthere.ui.theme.Turquoise
import org.jetbrains.compose.resources.stringResource

// Alternatives as one entry. Less of it means the one that is there; if that is not clear, it opens to choose.
@Composable
internal fun PantryGroupCard(
    group: PantryItem,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onQuantityChange: (PantryItem, Int) -> Unit,
    onRename: () -> Unit,
    onAddToShoppingList: () -> Unit
) = ItemCard {
    Row(
        Modifier.fillMaxWidth().clickable { onExpandedChange(!expanded) }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        group.imageUrl?.takeIf { it.isNotBlank() }?.let { url ->
            ProductThumbnail(url) { onExpandedChange(!expanded) }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(group.name, fontSize = 16.sp, color = TextDark)
                    Text(
                        group.alternatives.joinToString { it.name },
                        fontSize = 12.sp, color = TextMedium, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onRename) {
                    Icon(Icons.Default.Edit, stringResource(Res.string.rename_group), tint = Turquoise, modifier = Modifier.size(20.dp))
                }
                Icon(
                    if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    stringResource(if (expanded) Res.string.hide_alternatives else Res.string.show_alternatives),
                    tint = Turquoise
                )
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                QuantityStepper(group) { quantity ->
                    val inStock = group.alternatives.singleOrNull { it.quantity > 0 }
                    if (quantity < group.quantity && inStock != null) onQuantityChange(inStock, inStock.quantity - 1)
                    else onExpandedChange(true)
                }
                IconButton(onClick = onAddToShoppingList) {
                    Icon(
                        Icons.Default.ShoppingCart,
                        stringResource(Res.string.add_to_shopping_list),
                        tint = Turquoise,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
