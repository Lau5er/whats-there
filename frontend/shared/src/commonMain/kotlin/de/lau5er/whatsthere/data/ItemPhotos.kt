package de.lau5er.whatsthere.data

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.map.Mapper
import coil3.request.Options
import de.lau5er.whatsthere.data.local.PantryItemEntity
import de.lau5er.whatsthere.data.local.ShoppingListItemEntity
import okio.Buffer

private const val PHOTO_PATH = "/api/v1/photos/"

// A photo the household took, kept on its server (as opposed to an Open Food Facts picture).
fun isOwnPhoto(url: String?) = url?.startsWith(PHOTO_PATH) == true

// The household's photo to show on a shopping item: of the pantry item it restocks, else of one with the
// same barcode or name. Null when there is none (the item keeps its product picture, if any).
fun pantryPhotoFor(item: ShoppingListItemEntity, photos: List<PantryItemEntity>): String? =
    (photos.firstOrNull { it.id == item.restockForPantryItemId }
        ?: item.barcode?.let { code -> photos.firstOrNull { it.barcode == code } }
        ?: photos.firstOrNull { it.customName.equals(item.name.trim(), ignoreCase = true) })
        ?.imageUrl

// Coil: our photos need the signed-in user's token, so they are loaded through the API client
// (which also sends them only to our server; Open Food Facts pictures load as before).
private class ServerPhoto(val path: String)

private class ServerPhotoMapper : Mapper<String, ServerPhoto> {
    override fun map(data: String, options: Options) = if (isOwnPhoto(data)) ServerPhoto(data) else null
}

private class ServerPhotoKeyer : Keyer<ServerPhoto> {
    override fun key(data: ServerPhoto, options: Options) = data.path
}

private class ServerPhotoFetcher(private val photo: ServerPhoto, private val options: Options) : Fetcher {
    override suspend fun fetch(): FetchResult = SourceFetchResult(
        source = ImageSource(Buffer().write(AppContainer.instance.api.photoBytes(photo.path)), options.fileSystem),
        mimeType = null,
        dataSource = DataSource.NETWORK
    )

    class Factory : Fetcher.Factory<ServerPhoto> {
        override fun create(data: ServerPhoto, options: Options, imageLoader: ImageLoader) = ServerPhotoFetcher(data, options)
    }
}

fun appImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
    .components {
        add(ServerPhotoMapper())
        add(ServerPhotoKeyer())
        add(ServerPhotoFetcher.Factory())
    }
    .build()
