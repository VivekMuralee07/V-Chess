import java.net.URI
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// ---- App version (drives the in-app updater; CI overrides via -PversionCode / -PversionName) ----
val appVersionCode = (project.findProperty("versionCode") as String?)?.toIntOrNull() ?: 1
val appVersionName = (project.findProperty("versionName") as String?) ?: "1.0.0"
// Set -PskipNative=true to build without the Stockfish NDK library (falls back to the built-in engine).
val skipNative = (project.findProperty("skipNative") as String?) == "true"

android {
    namespace = "com.vchess.app"
    compileSdk = 36
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "com.vchess.app"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName

        buildConfigField("String", "UPDATE_REPO", "\"VivekMuralee07/V-Chess\"")

        if (!skipNative) {
            externalNativeBuild {
                cmake {
                    cppFlags += listOf("-std=c++17", "-fexceptions", "-frtti")
                    arguments += listOf("-DANDROID_STL=c++_shared")
                }
            }
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        }
    }

    signingConfigs {
        create("release") {
            val ksPath = System.getenv("VCHESS_KEYSTORE")
            if (ksPath != null && file(ksPath).exists()) {
                storeFile = file(ksPath)
                storePassword = System.getenv("VCHESS_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("VCHESS_KEY_ALIAS")
                keyPassword = System.getenv("VCHESS_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            val rel = signingConfigs.getByName("release")
            signingConfig = if (rel.storeFile != null) rel else signingConfigs.getByName("debug")
        }
    }

    if (!skipNative) {
        externalNativeBuild {
            cmake {
                path = file("src/main/cpp/CMakeLists.txt")
                version = "3.22.1"
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("roborazzi.test.record", "true"); it.maxHeapSize = "3g"
            // Screenshot rendering is opt-in: SHOTS=1 ./gradlew testDebugUnitTest --tests "*ScreenshotTest*"
            if (System.getenv("SHOTS") == null) it.exclude("**/ScreenshotTest*")
        }
    }
    androidResources {
        noCompress += listOf("nnue")
    }
    packaging {
        resources.excludes += listOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/DEPENDENCIES", "META-INF/INDEX.LIST")
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

// ---- Stockfish NNUE networks: downloaded once into assets, verified by SHA-256 prefix ----
val nnueNets = listOf("nn-1c0000000000.nnue", "nn-37f18f62d772.nnue")
val nnueDir = layout.projectDirectory.dir("src/main/assets/nnue")
val downloadNnue by tasks.registering {
    description = "Downloads the Stockfish 17.1 NNUE networks into assets/nnue"
    outputs.dir(nnueDir)
    doLast {
        val dir = nnueDir.asFile.apply { mkdirs() }
        nnueNets.forEach { name ->
            val target = File(dir, name)
            val expected = name.removePrefix("nn-").removeSuffix(".nnue")
            fun ok(f: File) = f.exists() && MessageDigest.getInstance("SHA-256")
                .digest(f.readBytes()).joinToString("") { "%02x".format(it) }.startsWith(expected)
            if (ok(target)) return@forEach
            val mirrors = listOf(
                "https://tests.stockfishchess.org/api/nn/$name",
                "https://github.com/official-stockfish/networks/raw/master/$name",
                "https://raw.githubusercontent.com/BenjyRead/JNI-Stockfish/main/sample-nnue/$name",
            )
            for (url in mirrors) {
                try {
                    logger.lifecycle("Downloading $name from $url")
                    URI(url).toURL().openStream().use { input -> target.outputStream().use { input.copyTo(it) } }
                    if (ok(target)) break else target.delete()
                } catch (e: Exception) {
                    logger.warn("  failed: ${e.message}")
                    target.delete()
                }
            }
            if (!ok(target)) throw GradleException("Could not download NNUE network $name")
        }
    }
}
if (!skipNative) {
    tasks.named("preBuild") { dependsOn(downloadNnue) }
}

dependencies {
    // Chess rules, move generation, FEN/PGN/SAN — alluhemanth/chess-core-kmp
    implementation("io.github.alluhemanth:chess-core:1.0.2")

    val composeBom = platform("androidx.compose:compose-bom:2025.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.animation:animation")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.navigation:navigation-compose:2.9.5")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // SVG rendering for the extra piece sets (Apache 2.0)
    implementation("com.caverock:androidsvg-aar:1.4")

    // Claude API (AI game review / coaching)
    implementation("com.anthropic:anthropic-java:3.14.0")

    testImplementation("junit:junit:4.13.2")
    // Screenshot rendering of Compose screens on the JVM (no emulator needed)
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.79.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.79.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
