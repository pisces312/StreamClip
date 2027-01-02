# FFmpegKitNext 9.1 integration

Both editions now resolve their verified FFmpegKitNext 9.1.0 AAR directly from Maven Central. No local AAR override or binaries in Git.

Build both debug flavors:

```powershell
$env:JAVA_HOME = "D:/dev/jdk-25"
$env:ANDROID_HOME = "D:/dev/android_sdk"
.\gradlew.bat :app:assembleApacheDebug :app:assembleGplDebug :app:testApacheDebugUnitTest :app:testGplDebugUnitTest
```

Maven coordinates: `io.github.pisces312:ffmpeg-kit-next:9.1.0-lgpl` (Apache), `io.github.pisces312:ffmpeg-kit-next:9.1.0-gpl` (GPL). After first download, offline builds use the Gradle cache.

Corresponding source commit b8c79892c7aec93d0d81f783afecac1bab3cbb8b, branch: pisces/v9.1.0-android (upstream v9.1.0, FFmpeg n9.1). Both variants are arm64-v8a, minSdk 26, MediaCodec and LAME 4.0; only GPL has x264/x265. Published AARs were downloaded from Maven Central and matched the local tested originals byte-for-byte (SHA-256: LGPL 25871c1f1f88cebd645d48827d8be7a6f44cb6af684194bf961db8d46428c797; GPL a334522f4fc98615192315d020d40fd7836b7a77255427b10ffc5fb66f351730).
## Regression results (2027-01-02)
- Mainline base c02ae80, candidate branch feature/ffmpeg-kit-next-9.1; no Git binary artifacts.
- Both debug APKs include the exact corresponding AAR native .so bytes; both flavors passed 102 host JVM tests.
- EngineSmokeInstrumentation lives exclusively in androidTest. Build with :app:assembleApacheDebugAndroidTest and :app:assembleGplDebugAndroidTest and install the matching app/test APK on a test device.
- Run: adb -s emulator-5554 shell am instrument -w com.pisces312.streamclip.debug.test/com.pisces312.streamclip.EngineSmokeInstrumentation
- Pixel 6 API 36 emulator (x86_64 with arm64 translation): both 9.1 editions PASS runtime 9.1, generated MPEG-4/AAC source and probe, lossless trim and concatenation, AAC, correct flavor encoder registry (GPL actual x264 compression), queued session cancellation, StreamClip coroutine cancellation/recovery, MP4 metadata copy. Same synthetic H.264 MediaCodec encode produced no valid video stream (262-byte container), also reproduced on old 9.0.3 LGPL (261 bytes). Do not claim real-device hardware encoding or HDR regression passed. The old engine also failed queued session cancellation, whereas 9.1 passed.
- Verification logs in app/build/engine-regression-91-apache.txt, engine-regression-91-gpl.txt, engine-regression-baseline-lgpl.txt.
- 9.1 queued-session cancellation is now required for both editions. The owner reported the local 9.1 preview works on a physical phone; specific device/codec paths were not reported.
## Maven migration verification

- Both mainline candidate editions: Maven AAR SHA-256 matched the published/local originals; all 9 LGPL / 10 GPL native libraries in the APK matched byte-for-byte. 102 JVM tests per flavor passed. Both instrumented runs passed all eight required cases (result code -1); optional MediaCodec H.264 reproduced the previous emulator limitation.
