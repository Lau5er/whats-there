package de.lau5er.whatsthere

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// Pantry is the main page, the shopping list sits on top: switching never stacks pages, so Back
// goes list -> pantry -> out of the app.
@RunWith(AndroidJUnit4::class)
class TabNavigationTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var nav: NavHostController

    // The last two entries; with previousBackStackEntry of the first being null the stack is complete.
    private fun stack(): List<String?> =
        listOfNotNull(nav.previousBackStackEntry?.destination?.route, nav.currentBackStackEntry?.destination?.route)

    private fun start() = compose.setContent {
        nav = rememberNavController()
        NavHost(nav, startDestination = "pantry") {
            composable("pantry") {}
            composable("shopping") {}
            composable("history") {}
        }
    }

    @Test
    fun switchingBackAndForthNeverStacks() {
        start()
        compose.runOnIdle {
            repeat(3) {
                nav.openShopping()
                nav.openPantry()
            }
            nav.openShopping()
            nav.openShopping()
        }
        compose.runOnIdle {
            assertEquals(listOf("pantry", "shopping"), stack())
            nav.popBackStack()
        }
        compose.runOnIdle {
            assertEquals("pantry", nav.currentBackStackEntry?.destination?.route)
            assertNull(nav.previousBackStackEntry) // next Back leaves the app
        }
    }

    @Test
    fun pantryFromASubPageGoesBackToTheMainPage() {
        start()
        compose.runOnIdle {
            nav.openShopping()
            nav.navigate("history")
            nav.openPantry()
        }
        compose.runOnIdle {
            assertEquals("pantry", nav.currentBackStackEntry?.destination?.route)
            assertNull(nav.previousBackStackEntry)
        }
    }
}
