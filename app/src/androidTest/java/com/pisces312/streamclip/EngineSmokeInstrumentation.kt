package com.pisces312.streamclip

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.FFmpegSession
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import com.pisces312.streamclip.service.FFmpegService
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Runs real native commands on synthetic fixtures. Only built into the androidTest APK. */
class EngineSmokeInstrumentation : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        super.onStart()
        val result = Bundle()
        val report = mutableListOf<String>()
        val work = File(targetContext.cacheDir, "engine-smoke-" + System.nanoTime()).apply { mkdirs() }
        fun path(name: String) = "\"" + File(work, name).absolutePath + "\""
        fun exec(command: String) {
            val s = FFmpegKit.execute("-hide_banner -y $command")
            check(ReturnCode.isSuccess(s.getReturnCode())) { s.getOutput().takeLast(1200) }
        }
        fun probe(name: String): String {
            val s = FFprobeKit.execute("-v error -show_streams -show_format -of json " + path(name))
            check(ReturnCode.isSuccess(s.getReturnCode())) { s.getOutput().takeLast(1200) }
            return s.getOutput()
        }
        fun checkStep(name: String, optional: Boolean = false, test: () -> Unit) {
            val line = try {
                test()
                "PASS $name"
            } catch (t: Throwable) {
                (if (optional) "NOT PASS (device dependent)" else "FAIL") + " $name: " + (t.message ?: t.javaClass.simpleName)
            }
            report.add(line)
            sendStatus(0, Bundle().apply { putString("stream", "\n$line\n") })
        }
        checkStep("actual engine version") {
            val version = FFmpegKitConfig.getFFmpegVersion().orEmpty()
            check(if (BuildConfig.FFMPEG_KIT_LOCAL_91) Regex("9\\.1(?:\\.|$)").containsMatchIn(version) else version.contains("9.0.2")) { version }
        }
        checkStep("synthetic source + FFprobe") {
            exec("-f lavfi -i testsrc2=size=320x240:rate=15 -f lavfi -i sine=frequency=440:sample_rate=44100 -t 4 -c:v mpeg4 -g 15 -c:a aac " + path("source.mp4"))
            val info = probe("source.mp4")
            check(info.contains("\"codec_type\": \"video\"") && info.contains("\"codec_type\": \"audio\""))
        }
        checkStep("lossless trim and concat") {
            exec("-ss 1 -i " + path("source.mp4") + " -t 2 -c copy " + path("trim.mp4"))
            check(probe("trim.mp4").contains("\"codec_name\": \"mpeg4\""))
            File(work, "list.txt").writeText("file 'trim.mp4'\nfile 'trim.mp4'\n")
            exec("-f concat -safe 0 -i " + path("list.txt") + " -c copy " + path("merge.mp4"))
            check(File(work, "merge.mp4").length() > File(work, "trim.mp4").length())
            check(probe("merge.mp4").contains("\"codec_name\": \"mpeg4\""))
        }
        checkStep("AAC audio encoding") {
            exec("-i " + path("source.mp4") + " -vn -c:a aac -b:a 96k " + path("audio.m4a"))
            check(probe("audio.m4a").contains("\"codec_name\": \"aac\""))
        }
        checkStep("flavor encoder availability") {
            val session = FFmpegKit.execute("-hide_banner -encoders")
            val output = session.getOutput()
            check(ReturnCode.isSuccess(session.getReturnCode()))
            val gpl = BuildConfig.FLAVOR == "gpl"
            check(Regex("\\blibx264\\s").containsMatchIn(output) == gpl)
            check(Regex("\\blibx265\\s").containsMatchIn(output) == gpl)
            check(output.contains("h264_mediacodec") && output.contains("hevc_mediacodec"))
            if (gpl) {
                exec("-i " + path("source.mp4") + " -t 1 -an -c:v libx264 -preset ultrafast " + path("sw.mp4"))
                check(probe("sw.mp4").contains("\"codec_name\": \"h264\""))
            }
        }
        checkStep("MediaCodec H.264", optional = true) {
            exec("-i " + path("source.mp4") + " -t 1 -an -pix_fmt nv12 -c:v h264_mediacodec -b:v 500k " + path("hw.mp4"))
            val info = probe("hw.mp4")
            check(info.contains("\"codec_name\": \"h264\"")) { "MediaCodec produced no H.264 stream, bytes=" + File(work, "hw.mp4").length() }
        }
        checkStep("cancel queued native session", optional = !BuildConfig.FFMPEG_KIT_LOCAL_91) {
            val executor = Executors.newSingleThreadExecutor()
            val gate = CountDownLatch(1)
            val done = CountDownLatch(1)
            var cancelled = false
            try {
                executor.submit { gate.await(10, TimeUnit.SECONDS) }
                val session = FFmpegSession.create(
                    FFmpegKitConfig.parseArguments("-f lavfi -i testsrc2=size=320x240:rate=15 -t 3 -f null -"),
                    { finished -> cancelled = ReturnCode.isCancel(finished.getReturnCode()); done.countDown() },
                    null, null
                )
                FFmpegKitConfig.asyncFFmpegExecute(session, executor)
                FFmpegKit.cancel(session.getSessionId())
                gate.countDown()
                check(done.await(15, TimeUnit.SECONDS) && cancelled) { "queued session not cancelled" }
            } finally {
                gate.countDown()
                executor.shutdownNow()
            }
            exec("-f lavfi -i sine=frequency=440 -t 0.2 -f null -")
        }
        checkStep("StreamClip coroutine cancellation and next session") {
            runBlocking {
                val job = launch {
                    FFmpegService.executeCommand("-re -f lavfi -i sine=frequency=440 -t 10 -f null -")
                }
                delay(250)
                job.cancelAndJoin()
                check(job.isCancelled)
            }
            exec("-f lavfi -i sine=frequency=440 -t 0.2 -f null -")
        }
        checkStep("MP4 metadata preservation on stream copy") {
            exec("-i " + path("source.mp4") + " -c copy -metadata title=StreamClipEngineSmoke -movflags use_metadata_tags " + path("meta.mp4"))
            check(probe("meta.mp4").contains("StreamClipEngineSmoke"))
            exec("-i " + path("meta.mp4") + " -map_metadata 0 -c copy -movflags use_metadata_tags " + path("meta-copy.mp4"))
            check(probe("meta-copy.mp4").contains("StreamClipEngineSmoke"))
        }
        result.putString("stream", "\n" + report.joinToString("\n") + "\nTest files: " + work.absolutePath + "\n")
        finish(if (report.any { it.startsWith("FAIL") }) Activity.RESULT_CANCELED else Activity.RESULT_OK, result)
    }
}