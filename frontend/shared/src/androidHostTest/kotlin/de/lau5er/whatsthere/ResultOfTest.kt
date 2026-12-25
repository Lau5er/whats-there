package de.lau5er.whatsthere

import de.lau5er.whatsthere.data.resultOf
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ResultOfTest {
    @Test
    fun valuesAndFailuresBecomeResults() {
        assertEquals(Result.success(3), resultOf { 1 + 2 })
        assertTrue(resultOf { error("boom") }.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun cancellationIsNotSwallowed() {
        assertThrows(CancellationException::class.java) { resultOf { throw CancellationException("cancelled") } }
    }
}
