package de.lau5er.whatsthere.data

import de.lau5er.whatsthere.data.local.AppDatabase

// Pantry and shopping lists as one CSV file (the user's own copy of their data).
object CsvExport {
    suspend fun build(db: AppDatabase): String {
        val households = db.householdDao().all().associateBy { it.id }
        val lists = db.shoppingListDao().allActive().associateBy { it.id }
        suspend fun store(id: String?) = id?.let { db.storeDao().getChainById(it)?.name }
        val rows = mutableListOf(listOf(
            "type",
            "household_or_list",
            "name",
            "quantity",
            "target",
            "bought",
            "barcode",
            "category",
            "note",
            "store",
            "group"
        ))
        db.pantryItemDao().allActive().forEach {
            rows += listOf("pantry", households[it.householdId]?.name, it.customName, it.quantity.toString(), it.targetQuantity?.toString(),
                null, it.barcode, null, null, store(it.storeId), it.groupName).map { v -> v.orEmpty() }
        }
        db.shoppingListItemDao().allActive().forEach {
            val list = lists[it.listId] ?: return@forEach
            rows += listOf("shopping", list.name, it.name, it.quantity.toString(), null, it.isBought.toString(),
                it.barcode, it.category, it.note, store(it.storeId), null).map { v -> v.orEmpty() }
        }
        return rows.joinToString("\n") { row -> row.joinToString(",") { escape(it) } } + "\n"
    }

    // A cell starting like a formula (=, +, -, @) would run as one in a spreadsheet app: an item named
    // =HYPERLINK(...) by any household member must stay text (OWASP "CSV injection").
    fun escape(value: String): String {
        val text = if (value.firstOrNull()?.let { it in FORMULA_START } == true) "'$value" else value
        return if (text.any { it in NEEDS_QUOTES }) "\"" + text.replace("\"", "\"\"") + "\"" else text
    }

    private const val NEEDS_QUOTES = ",\"\n\r"
    private const val FORMULA_START = "=+-@\t\r"
}
