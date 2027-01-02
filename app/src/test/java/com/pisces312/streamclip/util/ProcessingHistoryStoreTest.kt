package com.pisces312.streamclip.util

import org.junit.Assert.assertEquals
import org.junit.Test

class ProcessingHistoryStoreTest {
    @Test fun recognizesSupportedVideoExtensionsCaseInsensitively() {
        listOf("clip.mp4", "movie.MKV", "video.MOV", "segment.ts").forEach {
            assertEquals(ProcessingHistoryStore.MediaKind.VIDEO, ProcessingHistoryStore.kindFor(it))
        }
    }

    @Test fun recognizesSupportedAudioExtensionsCaseInsensitively() {
        listOf("song.M4A", "edit.wav", "audio.flac", "audio.opus").forEach {
            assertEquals(ProcessingHistoryStore.MediaKind.AUDIO, ProcessingHistoryStore.kindFor(it))
        }
    }
}
