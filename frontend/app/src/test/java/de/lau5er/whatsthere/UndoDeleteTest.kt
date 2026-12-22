package de.lau5er.whatsthere

import de.lau5er.whatsthere.ui.offerUndo
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class UndoDeleteTest {
    private val calls = mutableListOf<String>()
    private suspend fun offer(show: suspend () -> Boolean) = offerUndo(show, { calls += "undo" }, { calls += "commit" })

    @Test
    fun snackbarGoneCommitsTheDelete() = runBlocking {
        offer { false }
        assertEquals(listOf("commit"), calls)
    }

    @Test
    fun tappingUndoKeepsTheItem() = runBlocking {
        offer { true }
        assertEquals(listOf("undo"), calls)
    }

    @Test
    fun leavingTheScreenWhileTheSnackbarShowsStillCommits() = runBlocking {
        // The snackbar is still up when the screen goes away (its coroutine is cancelled).
        val showing = launch(start = CoroutineStart.UNDISPATCHED) { offer { awaitCancellation() } }
        showing.cancelAndJoin()
        assertEquals(listOf("commit"), calls)
    }
}
