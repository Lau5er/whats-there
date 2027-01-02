package de.lau5er.whatsthere.ui.pantry

import de.lau5er.whatsthere.data.local.PantryItemEntity

// Alternatives to each other (other brands or stores) are items of their own with the same group name.
// The list shows them as one entry with their total stock.
internal fun groupAlternatives(items: List<PantryItem>): List<PantryItem> {
    val groups = items.filter { it.groupName != null }.groupBy { it.groupName }.filterValues { it.size > 1 }
    return items.filter { it.groupName !in groups } + groups.map { (name, members) ->
        PantryItem(
            id = "group:$name",
            name = name.orEmpty(),
            quantity = members.sumOf { it.quantity },
            targetQuantity = members.mapNotNull { it.targetQuantity }.maxOrNull(),
            location = members.firstNotNullOfOrNull { it.location },
            imageUrl = members.firstNotNullOfOrNull { it.imageUrl },
            groupName = name,
            alternatives = sortPantry(members, PantrySort.Name)
        )
    }
}

// Names that can be entered as "alternative to": groups, and items that are not in one yet.
internal fun suggestGroups(items: List<PantryItem>, typed: String, exceptId: String? = null): List<String> =
    if (typed.isBlank()) emptyList()
    else items.filter { it.id != exceptId }.map { it.groupName ?: it.name }.distinct()
        .filter { it.contains(typed.trim(), ignoreCase = true) }.sorted().take(MAX_SUGGESTIONS)

internal class GroupChange(val name: String?, val target: Int?, val others: List<PantryItemEntity>)

// What making an item (null = a new one) an alternative to [typed] means: the group's name and common target
// quantity, and the other items that have to take them over. Nothing typed = no group.
internal fun groupChange(items: List<PantryItemEntity>, itemId: String?, typed: String?, target: Int?): GroupChange {
    val wanted = typed?.trim()?.ifEmpty { null } ?: return GroupChange(null, target, emptyList())
    val others = items.filter { it.id != itemId && (it.groupName ?: it.customName).equals(wanted, ignoreCase = true) }
    val name = others.firstNotNullOfOrNull { it.groupName } ?: wanted
    val isMember = items.any { it.id == itemId && it.groupName.equals(wanted, ignoreCase = true) }
    // Someone joining without a target keeps the group's; clearing it in the group clears it for all.
    val common = if (isMember) target else target ?: others.mapNotNull { it.targetQuantity }.maxOrNull()
    return GroupChange(name, common, others.filter { it.groupName != name || it.targetQuantity != common })
}

private const val MAX_SUGGESTIONS = 8
