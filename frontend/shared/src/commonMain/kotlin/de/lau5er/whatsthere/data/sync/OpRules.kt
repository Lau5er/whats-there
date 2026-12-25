package de.lau5er.whatsthere.data.sync

import de.lau5er.whatsthere.data.local.PantryItemEntity
import de.lau5er.whatsthere.data.local.ShoppingListEntity
import de.lau5er.whatsthere.data.local.ShoppingListItemEntity
import de.lau5er.whatsthere.data.local.StoreChainEntity
import de.lau5er.whatsthere.data.local.StoreLocationEntity
import de.lau5er.whatsthere.network.model.PantryItemOp
import de.lau5er.whatsthere.network.model.ShoppingItemOp
import de.lau5er.whatsthere.network.model.ShoppingListOp
import de.lau5er.whatsthere.network.model.StoreChainOp
import de.lau5er.whatsthere.network.model.StoreLocationOp

// How an op changes a local row, mirroring the server rules in docs/SYNC.md: only named fields are
// written, quantities change by delta, deletes win. Returns the new row, or null when nothing changes.
object OpRules {
    private fun List<String>?.has(field: String) = this?.contains(field) == true

    fun apply(row: StoreChainEntity?, op: StoreChainOp): StoreChainEntity? {
        val f = op.fields
        val base = when {
            row == null && (op.delete == true || !f.has("name")) -> return null
            row == null -> StoreChainEntity(id = op.id.toString(), name = "")
            row.isDeleted -> return null
            else -> row
        }
        if (op.delete == true) return base.copy(isDeleted = true)
        return base.copy(
            name = if (f.has("name")) op.name.orEmpty() else base.name,
            brandColor = if (f.has("brandColor")) op.brandColor else base.brandColor,
            logoUrl = if (f.has("logoUrl")) op.logoUrl else base.logoUrl
        )
    }

    fun apply(row: StoreLocationEntity?, op: StoreLocationOp): StoreLocationEntity? {
        val f = op.fields
        val base = when {
            row == null && (op.delete == true || !f.has("storeId") || !f.has("name")) -> return null
            row == null -> StoreLocationEntity(
                id = op.id.toString(), storeId = "", name = "", latitude = 0.0, longitude = 0.0, radiusMeters = 200
            )
            row.isDeleted -> return null
            else -> row
        }
        if (op.delete == true) return base.copy(isDeleted = true)
        return base.copy(
            storeId = if (f.has("storeId")) op.storeId.toString() else base.storeId,
            name = if (f.has("name")) op.name.orEmpty() else base.name,
            latitude = if (f.has("latitude")) op.latitude ?: base.latitude else base.latitude,
            longitude = if (f.has("longitude")) op.longitude ?: base.longitude else base.longitude,
            radiusMeters = if (f.has("radiusMeters")) op.radiusMeters ?: base.radiusMeters else base.radiusMeters
        )
    }

    fun apply(row: ShoppingListEntity?, op: ShoppingListOp, userId: String?): ShoppingListEntity? {
        val f = op.fields
        val base = when {
            row == null && (op.delete == true || !f.has("name")) -> return null
            row == null -> ShoppingListEntity(id = op.id.toString(), name = "", ownerUserId = userId, householdId = null)
            row.isDeleted -> return null
            else -> row
        }
        if (op.delete == true) return base.copy(isDeleted = true)
        return base.copy(
            name = if (f.has("name")) op.name.orEmpty() else base.name,
            householdId = if (f.has("householdId")) op.householdId?.toString() else base.householdId
        )
    }

    fun apply(row: ShoppingListItemEntity?, op: ShoppingItemOp, now: Long): ShoppingListItemEntity? {
        val f = op.fields
        val base = when {
            row == null && (op.delete == true || !f.has("listId") || !f.has("name")) -> return null
            row == null -> ShoppingListItemEntity(id = op.id.toString(), listId = "", name = "", quantity = 0, createdAt = now)
            row.isDeleted -> return null
            else -> row
        }
        if (op.delete == true) return base.copy(isDeleted = true, updatedAt = now)
        return base.copy(
            listId = if (f.has("listId")) op.listId.toString() else base.listId,
            name = if (f.has("name")) op.name.orEmpty() else base.name,
            barcode = if (f.has("barcode")) op.barcode else base.barcode,
            note = if (f.has("note")) op.note else base.note,
            category = if (f.has("category")) op.category else base.category,
            isBought = if (f.has("isBought")) op.isBought == true else base.isBought,
            storeId = if (f.has("storeId")) op.storeId?.toString() else base.storeId,
            quantity = (base.quantity + (op.quantityDelta ?: 0)).coerceAtLeast(0),
            updatedAt = now
        )
    }

    fun apply(row: PantryItemEntity?, op: PantryItemOp, now: Long): PantryItemEntity? {
        val f = op.fields
        val base = when {
            row == null && (op.delete == true || !f.has("householdId") || !f.has("name")) -> return null
            row == null -> PantryItemEntity(id = op.id.toString(), householdId = "", customName = "", quantity = 0)
            row.isDeleted -> return null
            else -> row
        }
        if (op.delete == true) return base.copy(isDeleted = true, updatedAt = now)
        return base.copy(
            householdId = if (f.has("householdId")) op.householdId.toString() else base.householdId,
            customName = if (f.has("name")) op.name.orEmpty() else base.customName,
            targetQuantity = if (f.has("targetQuantity")) op.targetQuantity else base.targetQuantity,
            location = if (f.has("location")) op.location else base.location,
            barcode = if (f.has("barcode")) op.barcode else base.barcode,
            imageUrl = if (f.has("imageUrl")) op.imageUrl else base.imageUrl,
            storeId = if (f.has("storeId")) op.storeId?.toString() else base.storeId,
            quantity = (base.quantity + (op.quantityDelta ?: 0)).coerceAtLeast(0),
            updatedAt = now
        )
    }
}
