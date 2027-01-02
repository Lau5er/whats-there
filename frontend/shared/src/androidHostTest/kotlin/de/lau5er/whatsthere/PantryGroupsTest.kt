package de.lau5er.whatsthere

import de.lau5er.whatsthere.data.local.PantryItemEntity
import de.lau5er.whatsthere.ui.pantry.PantryItem
import de.lau5er.whatsthere.ui.pantry.groupAlternatives
import de.lau5er.whatsthere.ui.pantry.groupChange
import de.lau5er.whatsthere.ui.pantry.suggestGroups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PantryGroupsTest {
    private val items = listOf(
        PantryItem("1", name = "Oro", quantity = 3, targetQuantity = 4, groupName = "Tomatoes"),
        PantryItem("2", name = "Baresa", quantity = 2, targetQuantity = 4, groupName = "Tomatoes", imageUrl = "pic"),
        PantryItem("3", name = "Milk", quantity = 1),
        PantryItem("4", name = "Rice", quantity = 1, groupName = "Grain")
    )

    private fun entity(id: String, name: String, group: String? = null, target: Int? = null) =
        PantryItemEntity(id, "h", name, 1, target, groupName = group)

    @Test
    fun alternativesBecomeOneEntryWithTheirTotal() {
        val shown = groupAlternatives(items)
        assertEquals(listOf("Milk", "Rice", "Tomatoes"), shown.map { it.name })
        val group = shown.last()
        assertEquals(listOf(5, 4, "pic"), listOf(group.quantity, group.targetQuantity, group.imageUrl))
        assertEquals(listOf("Baresa", "Oro"), group.alternatives.map { it.name })
    }

    @Test
    fun suggestsGroupsAndSingleItemsButNotTheItemItself() {
        assertEquals(listOf("Tomatoes"), suggestGroups(items, "tom"))
        assertEquals(emptyList<String>(), suggestGroups(items, "milk", exceptId = "3"))
    }

    @Test
    fun namingAnItemThatIsNotInAGroupYetFoundsOneWithIt() {
        val change = groupChange(listOf(entity("1", "Tomatoes", target = 4), entity("2", "Milk")), null, " tomatoes ", null)
        assertEquals(4, change.target)
        assertEquals(listOf("1"), change.others.map { it.id })
    }

    @Test
    fun joiningUsesTheGroupsSpellingAndOnlyTouchesWhoHasToChange() {
        val group = listOf(entity("1", "Oro", "Tomatoes", 4), entity("2", "Baresa", "Tomatoes", 4), entity("3", "ja!"))
        val joined = groupChange(group, "3", "TOMATOES", null)
        assertEquals("Tomatoes", joined.name)
        assertEquals(4, joined.target)
        assertEquals(emptyList<String>(), joined.others.map { it.id })
        // A member changes or clears the target for all of them.
        assertEquals(listOf("2"), groupChange(group, "1", "Tomatoes", 6).others.map { it.id })
        assertNull(groupChange(group, "1", "Tomatoes", null).target)
        assertNull(groupChange(group, "1", "", 4).name)
    }
}
