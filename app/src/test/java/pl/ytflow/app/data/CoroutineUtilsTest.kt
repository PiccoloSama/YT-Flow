package pl.ytflow.app.data

import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CoroutineUtilsTest {

    @Test
    fun returnsSuccessAndFailureForRegularExceptions() {
        val ok = runSuspendCatching { 42 }
        assertTrue(ok.isSuccess)
        assertEquals(42, ok.getOrNull())

        val failed = runSuspendCatching<Int> { throw IllegalStateException("boom") }
        assertTrue(failed.isFailure)
        assertEquals("boom", failed.exceptionOrNull()?.message)
    }

    @Test
    fun rethrowsCancellationExceptionWithoutSwallowing() {
        try {
            runSuspendCatching<Unit> { throw CancellationException("cancelled") }
            fail("Expected CancellationException to be rethrown")
        } catch (expected: CancellationException) {
            assertEquals("cancelled", expected.message)
        }
    }
}
