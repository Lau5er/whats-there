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
    private fun List<String>?.hasAll(vararg fields: String) = fields.all { has(it) }

    // The op's value for a field it names, else the row's.
    private fun <T> List<String>?.pick(field: String, new: T, old: T): T = if (has(field)) new else old

    // The row an op builds on: null when it changes nothing (row deleted, delete of an unknown row,
    // or a create without its required fields).
    private inline fun <T : Any> baseRow(row: T?, delete: Boolean, creatable: Boolean, isDeleted: (T) -> Boolean, create: () -> T): T? =
        when {
            row == null -> if (!delete && creatable) create() else null
            isDeleted(row) -> null
            else -> row
        }

    fun apply(row: StoreChainEntity?, op: StoreChainOp): StoreChainEntity? {
        val f = op.fields
        val base = baseRow(row, op.delete == true, f.hasAll("name"), { it.isDeleted }) {
            StoreChainEntity(id = op.id, name = "")
        } ?: return null
        if (op.delete == true) return base.copy(isDeleted = true)
        return base.copy(
            name = f.pick("name", op.name.orEmpty(), base.name),
            brandColor = f.pick("brandColor", op.brandColor, base.brandColor),
            logoUrl = f.pick("logoUrl", op.logoUrl, base.logoUrl)
        )
    }

    fun apply(row: StoreLocationEntity?, op: StoreLocationOp): StoreLocationEntity? {
        val f = op.fields
        val base = baseRow(row, op.delete == true, f.hasAll("storeId", "name"), { it.isDeleted }) {
            StoreLocationEntity(
                id = op.id, storeId = "", name = "", latitude = 0.0, longitude = 0.0, radiusMeters = DEFAULT_RADIUS_METERS
            )
        } ?: return null
        if (op.delete == true) return base.copy(isDeleted = true)
        return base.copy(
            storeId = f.pick("storeId", op.storeId.toString(), base.storeId),
            name = f.pick("name", op.name.orEmpty(), base.name),
            latitude = f.pick("latitude", op.latitude ?: base.latitude, base.latitude),
            longitude = f.pick("longitude", op.longitude ?: base.longitude, base.longitude),
            radiusMeters = f.pick("radiusMeters", op.radiusMeters ?: base.radiusMeters, base.radiusMeters)
        )
    }

    fun apply(row: ShoppingListEntity?, op: ShoppingListOp, userId: String?): ShoppingListEntity? {
        val f = op.fields
        val base = baseRow(row, op.delete == true, f.hasAll("name"), { it.isDeleted }) {
            ShoppingListEntity(id = op.id, name = "", ownerUserId = userId, householdId = null)
        } ?: return null
        if (op.delete == true) return base.copy(isDeleted = true)
        return base.copy(
            name = f.pick("name", op.name.orEmpty(), base.name),
            householdId = f.pick("householdId", op.householdId, base.householdId)
        )
    }

    fun apply(row: ShoppingListItemEntity?, op: ShoppingItemOp, now: Long): ShoppingListItemEntity? {
        val f = op.fields
        val base = baseRow(row, op.delete == true, f.hasAll("listId", "name"), { it.isDeleted }) {
            ShoppingListItemEntity(id = op.id, listId = "", name = "", quantity = 0, createdAt = now)
        } ?: return null
        if (op.delete == true) return base.copy(isDeleted = true, updatedAt = now)
        return base.copy(
            listId = f.pick("listId", op.listId.toString(), base.listId),
            name = f.pick("name", op.name.orEmpty(), base.name),
            barcode = f.pick("barcode", op.barcode, base.barcode),
            note = f.pick("note", op.note, base.note),
            category = f.pick("category", op.category, base.category),
            isBought = f.pick("isBought", op.isBought == true, base.isBought),
            storeId = f.pick("storeId", op.storeId, base.storeId),
            quantity = (base.quantity + (op.quantityDelta ?: 0)).coerceAtLeast(0),
            updatedAt = now
        )
    }

    fun apply(row: PantryItemEntity?, op: PantryItemOp, now: Long): PantryItemEntity? {
        val f = op.fields
        val base = baseRow(row, op.delete == true, f.hasAll("householdId", "name"), { it.isDeleted }) {
            PantryItemEntity(id = op.id, householdId = "", customName = "", quantity = 0)
        } ?: return null
        if (op.delete == true) return base.copy(isDeleted = true, updatedAt = now)
        return base.copy(
            householdId = f.pick("householdId", op.householdId.toString(), base.householdId),
            customName = f.pick("name", op.name.orEmpty(), base.customName),
            targetQuantity = f.pick("targetQuantity", op.targetQuantity, base.targetQuantity),
            location = f.pick("location", op.location, base.location),
            groupName = f.pick("groupName", op.groupName, base.groupName),
            barcode = f.pick("barcode", op.barcode, base.barcode),
            imageUrl = f.pick("imageUrl", op.imageUrl, base.imageUrl),
            storeId = f.pick("storeId", op.storeId, base.storeId),
            quantity = (base.quantity + (op.quantityDelta ?: 0)).coerceAtLeast(0),
            updatedAt = now
        )
    }

    private const val DEFAULT_RADIUS_METERS = 200
}
