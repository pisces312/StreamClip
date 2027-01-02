plugins {
    id("com.android.application")
}

/*
 * Local engine experiment: don't bundle native binaries in Git or depend on an
 * unpublished Maven artifact. Explicitly select the tested 9.1 AAR directory.
 */
val ffmpegKit91AarDir = providers.gradleProperty("ffmpegKit91AarDir").orNull
val useLocalFfmpeg91 = ffmpegKit91AarDir != null

android {
    namespace = "com.pisces312.streamclip"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.pisces312.streamclip"
        minSdk = 26
        targetSdk = 37
        versionCode = 19
        versionName = "2.4.1"
        buildConfigField("boolean", "FFMPEG_KIT_LOCAL_91", useLocalFfmpeg91.toString())
        testInstrumentationRunner = "com.pisces312.streamclip.EngineSmokeInstrumentation"
    }

    // 同一份源码产两个发行版：
    // - apache：源码 Apache-2.0 + LGPL 版 ffmpeg-kit-next 9.0.3（仅 MediaCodec 硬编码）
    // - gpl：源码 Apache-2.0 + GPL 版 ffmpeg-kit-next 9.0.2（x264/x265 软硬编，整包按 GPL-3.0 分发）
    flavorDimensions += "edition"
    productFlavors {
        create("apache") {
            dimension = "edition"
        }
        create("gpl") {
            dimension = "edition"
            versionNameSuffix = "-gpl"
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = project.findProperty("enableMinify")?.toString()?.toBoolean() ?: true
            isShrinkResources = project.findProperty("enableShrinkResources")?.toString()?.toBoolean() ?: true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Keep the git commit hash out of META-INF/version-control-info.textproto so the
            // release APK is a pure function of the source tree (F-Droid reproducible builds).
            vcsInfo.include = false
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    // F-Droid scanner rejects APKs carrying the AGP "Dependency metadata" signing
    // block (0x504B4453) for newly added apps, so keep it out of both outputs.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    // Reproducible builds: the F-Droid buildserver image has no NDK, so AGP cannot strip
    // native libs there ("Unable to strip ... packaging them as they are") while local
    // builds with an NDK do strip them. Keep debug symbols for every .so so the packaged
    // libs are identical regardless of whether an NDK is installed.
    packaging {
        jniLibs {
            keepDebugSymbols += "**/*.so"
        }
    }

    testOptions {
        // Mp4RotationUtils logs through LogCollector (android.util.Log). Unit tests exercise
        // the real container parsing on host JVM, so Android stubs must return defaults
        // instead of throwing "not mocked".
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.4")
    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("com.google.android.material:material:1.13.0")
    implementation("androidx.activity:activity-ktx:1.13.0")
    implementation("androidx.constraintlayout:constraintlayout:2.2.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.10.0")
    
    // FFmpeg Kit Next：自编译 ffmpeg-kit-next fork，仅 arm64-v8a，从 Maven Central 引入
    // （仓库内自带预编译二进制会被 F-Droid scanner 拒收）。两个 flavor 的依赖必须显式分开：
    // - apache：9.0.3 = 去掉 --enable-gpl / x264 / x265 的 LGPL-3.0 构建（仅硬编）
    // - gpl：  9.0.2 = 含 x264 / x265 的 GPL-3.0 构建（软硬编）
    // AAR 为 Kotlin 实现，POM 声明 api smart-exception-java:0.2.1，由传递依赖带入。
    if (useLocalFfmpeg91) {
        val dir = rootProject.file(requireNotNull(ffmpegKit91AarDir))
        val lgpl = dir.resolve("ffmpeg-kit-next-9.1.0-lgpl-arm64.aar")
        val gpl = dir.resolve("ffmpeg-kit-next-9.1.0-gpl-arm64.aar")
        require(lgpl.isFile && gpl.isFile) { "Both verified FFmpegKitNext 9.1 AARs are required in: $dir" }
        add("apacheImplementation", files(lgpl))
        add("gplImplementation", files(gpl))
    } else {
        add("apacheImplementation", "io.github.pisces312:ffmpeg-kit-next:9.0.3")
        add("gplImplementation", "io.github.pisces312:ffmpeg-kit-next:9.0.2")
    }
    implementation("com.arthenica:smart-exception-java:0.2.1")

    // Media3 for video preview
    implementation("androidx.media3:media3-exoplayer:1.6.1")
    implementation("androidx.media3:media3-ui:1.6.1")
    implementation("androidx.media3:media3-common:1.6.1")
    
    // DocumentFile for SAF
    implementation("androidx.documentfile:documentfile:1.0.1")

    // VideoCompressor native dependencies
    // isoparser 的 POM 声明 compile 依赖 org.aspectj:aspectjrt:1.8.2，由传递依赖带入，
    // 不再自带 libs/ 下的 jar（仓库内预编译 jar 会被 F-Droid scanner 拒收）。
    implementation("com.googlecode.mp4parser:isoparser:1.0.6")

    // Host JVM regression tests (see app/src/test/.../Mp4RotationUtilsTest.kt)
    testImplementation("junit:junit:4.13.2")
    // Real org.json for unit tests. `unitTests.isReturnDefaultValues = true` only stubs the
    // android.jar copy, whose JSONObject returns null from every getter — MediaProbeParser and
    // MediaInfo would then be untestable (or worse, look broken). Test-only; production keeps
    // using the platform implementation.
    testImplementation("org.json:json:20260814")
}
