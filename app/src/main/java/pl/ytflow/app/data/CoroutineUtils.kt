package pl.ytflow.app.data

import kotlinx.coroutines.CancellationException

/**
 * Like [kotlin.runCatching], but always rethrows [CancellationException] so
 * structured concurrency cancellation is never silently swallowed in suspend code.
 */
internal inline fun <T> runSuspendCatching(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Throwable) {
    Result.failure(error)
}
