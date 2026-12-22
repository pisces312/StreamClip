package com.pisces312.streamclip.service

import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CompressionRetryTest {
    private val configureFailure = FFmpegService.Result(
        success = false,
        error = "[h264_mediacodec @ 0x123] MediaCodec configure failed, Generic error in an external library"
    )

    @Test
    fun configureFailureRetriesExactlyOnceWithNv12() = runBlocking {
        val attempts = mutableListOf<Boolean>()
        val result = FFmpegService.runCompressionAttempts(true, retryOtherErrors = false) { useNv12 ->
            attempts.add(useNv12)
            configureFailure
        }
        assertEquals(listOf(false, true), attempts)
        assertEquals(configureFailure, result)
    }

    @Test
    fun batchRetryKeepsOriginalFormatAfterAnUnrelatedFailure() = runBlocking {
        val attempts = mutableListOf<Boolean>()
        val result = FFmpegService.runCompressionAttempts(true, retryOtherErrors = true) { useNv12 ->
            attempts.add(useNv12)
            if (attempts.size == 1) FFmpegService.Result(false, error = "No space left on device")
            else FFmpegService.Result(true)
        }
        assertEquals(listOf(false, false), attempts)
        assertTrue(result.success)
    }

    @Test
    fun singleTaskDoesNotRetryUnrelatedOrUnqualifiedFailures() = runBlocking {
        val unrelated = FFmpegService.Result(false, error = "[h264 @ 0x123] MediaCodec configure failed")
        var attempts = 0
        val first = FFmpegService.runCompressionAttempts(true, retryOtherErrors = false) {
            attempts++
            unrelated
        }
        val second = FFmpegService.runCompressionAttempts(false, retryOtherErrors = false) {
            attempts++
            configureFailure
        }
        assertEquals(2, attempts)
        assertEquals(unrelated, first)
        assertEquals(configureFailure, second)
    }

    @Test
    fun cancellationBetweenAttemptsSuppressesFallback() = runBlocking {
        var attempts = 0
        coroutineScope {
            launch {
                FFmpegService.runCompressionAttempts(true, retryOtherErrors = false) {
                    attempts++
                    cancel()
                    configureFailure
                }
            }
        }
        assertEquals(1, attempts)
    }

    @Test
    fun nativeCancellationDoesNotRetry() = runBlocking {
        val cancelled = configureFailure.copy(isCancelled = true)
        var attempts = 0
        val result = FFmpegService.runCompressionAttempts(true, retryOtherErrors = true) {
            attempts++
            cancelled
        }
        assertEquals(1, attempts)
        assertEquals(cancelled, result)
    }
}
