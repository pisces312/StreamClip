# Local FFmpegKitNext 9.1 integration

This branch supports a local engine regression build without committing AAR binaries or replacing released Maven dependencies.

Build both debug flavors using the tested AARs:

```powershell
$env:JAVA_HOME = "D:/dev/jdk-25"
$env:ANDROID_HOME = "D:/dev/android_sdk"
.\gradlew.bat --offline '-PffmpegKit91AarDir=D:/3rd-party-projects/ffmpeg-kit-next/prebuilt' :app:assembleApacheDebug :app:assembleGplDebug :app:testApacheDebugUnitTest :app:testGplDebugUnitTest
```

The directory must contain both ffmpeg-kit-next-9.1.0-lgpl-arm64.aar and ffmpeg-kit-next-9.1.0-gpl-arm64.aar. The Apache and GPL flavors use only their matching file. BuildConfig also selects the actual engine provenance shown in the open-source licenses screen. Without the explicit property, the existing Maven 9.0.3/9.0.2 dependencies remain unchanged, including F-Droid builds.

Local source branch: pisces/v9.1.0-android (upstream v9.1.0, FFmpeg n9.1). Both variants are arm64-v8a, minSdk 26, MediaCodec and LAME 4.0; only GPL has x264/x265. The local binaries are for validation, not public release. Before releasing a new APK, publish versioned AARs to Maven Central, verify published hashes/source correspondence, then update dependency coordinates and license/compliance documents.
## Regression results (2027-01-02)
- Mainline base c02ae80, candidate branch feature/ffmpeg-kit-next-9.1; no Git binary artifacts.
- Both debug APKs include the exact corresponding AAR native .so bytes; both flavors passed 102 host JVM tests.
- EngineSmokeInstrumentation lives exclusively in androidTest. Build with :app:assembleApacheDebugAndroidTest and :app:assembleGplDebugAndroidTest and install the matching app/test APK on a test device.
- Run: adb -s emulator-5554 shell am instrument -w com.pisces312.streamclip.debug.test/com.pisces312.streamclip.EngineSmokeInstrumentation
- Pixel 6 API 36 emulator (x86_64 with arm64 translation): both 9.1 editions PASS runtime 9.1, generated MPEG-4/AAC source and probe, lossless trim and concatenation, AAC, correct flavor encoder registry (GPL actual x264 compression), queued session cancellation, StreamClip coroutine cancellation/recovery, MP4 metadata copy. Same synthetic H.264 MediaCodec encode produced no valid video stream (262-byte container), also reproduced on old 9.0.3 LGPL (261 bytes). Do not claim real-device hardware encoding or HDR regression passed. The old engine also failed queued session cancellation, whereas 9.1 passed.
- Verification logs in app/build/engine-regression-91-apache.txt, engine-regression-91-gpl.txt, engine-regression-baseline-lgpl.txt.
- Conditional coroutine cancellation uses the tested 9.1 queued-cancel behavior only for local 9.1 builds; baseline continues its previous RUNNING-state path.