package de.lau5er.whatsthere.ui.shopping

import de.lau5er.whatsthere.ui.Tag
import de.lau5er.whatsthere.ui.ItemCard
import de.lau5er.whatsthere.resources.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import de.lau5er.whatsthere.ui.theme.TextDark
import de.lau5er.whatsthere.ui.theme.TextMedium
import de.lau5er.whatsthere.ui.theme.Turquoise
import de.lau5er.whatsthere.ui.theme.TurquoiseDark
import de.lau5er.whatsthere.ui.theme.TurquoiseLight
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun FilterBadge(storeSpecificCount: Int) {
    Surface(
        shape = RoundedCornerShape(50),
        color = TurquoiseLight,
        border = BorderStroke(1.dp, Turquoise.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Label,
                contentDescription = null,
                tint = TurquoiseDark,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (storeSpecificCount == 0) {
                    stringResource(Res.string.available_any_store)
                } else {
                    pluralStringResource(Res.plurals.store_specific_items, storeSpecificCount, storeSpecificCount)
                },
                color = TurquoiseDark,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
fun ShoppingItemCard(
    item: ShoppingItem,
    storeName: String? = null,
    onImageClick: () -> Unit = {},
    onBoughtChange: (Boolean) -> Unit = {},
    onAddToPantry: () -> Unit = {},
    onEdit: () -> Unit = {}
) = ItemCard {
    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = item.isBought,
            onCheckedChange = onBoughtChange,
            colors = CheckboxDefaults.colors(checkedColor = Turquoise, uncheckedColor = Turquoise)
        )
        Spacer(Modifier.width(8.dp))
        // Scanned products show a small picture; recognising the pack beats reading a long name.
        item.imageUrl?.let { url ->
            AsyncImage(
                model = url,
                contentDescription = stringResource(Res.string.product_image),
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(6.dp)).clickable(onClick = onImageClick)
            )
            Spacer(Modifier.width(12.dp))
        }
        ShoppingItemText(item, storeName, Modifier.weight(1f))
        IconButton(onClick = onEdit) {
            Icon(Icons.Default.Edit, contentDescription = stringResource(Res.string.edit_item), tint = Turquoise)
        }
        if (item.isBought) IconButton(onClick = onAddToPantry) {
            Icon(Icons.Default.Inventory2, contentDescription = stringResource(Res.string.add_bought_to_pantry), tint = Turquoise)
        }
    }
}

@Composable
private fun ShoppingItemText(item: ShoppingItem, storeName: String?, modifier: Modifier) = Column(modifier) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = item.name,
            fontSize = 16.sp,
            color = TextDark,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(6.dp))
        Text("[${item.quantity}]", fontSize = 14.sp, color = TextMedium, maxLines = 1, softWrap = false)
    }
    if (!item.note.isNullOrBlank()) Text(item.note, fontSize = 13.sp, color = TextMedium, fontStyle = FontStyle.Italic, maxLines = 2)
    if (item.isRestock) Text(stringResource(Res.string.restock_label), fontSize = 11.sp, color = TurquoiseDark)
    if (storeName != null) {
        Spacer(Modifier.height(4.dp))
        Tag(storeName)
    }
}
