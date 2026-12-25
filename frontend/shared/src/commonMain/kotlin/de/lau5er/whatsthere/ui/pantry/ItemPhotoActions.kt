package de.lau5er.whatsthere.ui.pantry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import de.lau5er.whatsthere.data.isOwnPhoto
import de.lau5er.whatsthere.resources.Res
import de.lau5er.whatsthere.resources.product_image
import de.lau5er.whatsthere.resources.remove_photo
import de.lau5er.whatsthere.ui.photo.PhotoSourceButtons
import de.lau5er.whatsthere.ui.userMessage
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

// What the edit dialog can do with an item's photo (defaults: nothing, e.g. in previews).
class ItemPhotoActions(
    val add: suspend (PantryItem, ByteArray) -> Result<String> = { _, _ -> Result.failure(UnsupportedOperationException()) },
    val remove: (PantryItem) -> Unit = {}
)

// The item's picture with "take / choose photo", and "remove" for a photo of our own (then the product
// picture from Open Food Facts shows again, if there is one). Uploads right away, separate from "Save".
@Composable
internal fun ItemPhotoSection(item: PantryItem, photos: ItemPhotoActions) {
    val scope = rememberCoroutineScope()
    var imageUrl by remember(item.id) { mutableStateOf(item.imageUrl) }
    var uploading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            imageUrl?.let {
                AsyncImage(
                    it, stringResource(Res.string.product_image), contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(8.dp))
                )
            }
            if (uploading) CircularProgressIndicator()
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PhotoSourceButtons(
                onPhoto = { jpeg ->
                    scope.launch {
                        uploading = true
                        error = null
                        photos.add(item, jpeg).onSuccess { imageUrl = it }.onFailure { error = it.userMessage() }
                        uploading = false
                    }
                },
                onError = { error = it }
            )
            if (isOwnPhoto(imageUrl)) {
                TextButton(onClick = {
                    photos.remove(item)
                    imageUrl = null
                }) { Text(stringResource(Res.string.remove_photo)) }
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
}
