import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// One signing key for every build, so a single SHA-1 is registered with Google (DESIGN.md §13.3).
// It lives outside this public repo, in the private repo damo2929/autonavalerts-signing cloned to
// ~/.config/autonavalerts (or AUTONAV_SIGNING = a signing.properties path). Without it, builds use
// the PC's own debug key.
val sharedSigning: Properties? = (System.getenv("AUTONAV_SIGNING")
    ?.let(::file) ?: file("${System.getProperty("user.home")}/.config/autonavalerts/signing.properties"))
    .takeIf { it.isFile }
    ?.let { f ->
        Properties().apply {
            f.inputStream().use { load(it) }
            // storeFile is relative to signing.properties, so the folder works wherever it's cloned.
            setProperty("storeFile", f.parentFile.resolve(getProperty("storeFile")).path)
        }
    }

android {
    namespace = "io.autonav.alerts"
    compileSdk = 37
    // Only used to extract native debug symbols for the release bundle (DESIGN.md §13.3); `sdkmanager "ndk;29.0.14206865"`.
    ndkVersion = "29.0.14206865"

    defaultConfig {
        applicationId = "uk.damiendye.autonav"
        minSdk = 26
        targetSdk = 36
        // Google Play refuses a bundle whose versionCode it has already seen: bump this for every Play upload (DESIGN.md §13.3).
        versionCode = 8
        // The default carries the date of the last version bump (DESIGN.md §13.3); -PversionName=… still stamps a one-off build.
        versionName = (project.findProperty("versionName") as String?) ?: "0.1.0-2026-12-30.2"
        // The git commit the build came from, shown in Settings → About; "-dirty" when the tree had changes.
        val commit = providers.exec { commandLine("git", "rev-parse", "--short=9", "HEAD"); isIgnoreExitValue = true }
            .standardOutput.asText.map { it.trim().ifEmpty { "unknown" } }
        val dirty = providers.exec { commandLine("git", "status", "--porcelain", "--untracked-files=no"); isIgnoreExitValue = true }
            .standardOutput.asText.map { if (it.isBlank()) "" else "-dirty" }
        buildConfigField("String", "GIT_COMMIT", "\"${commit.get()}${dirty.get()}\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // 64-bit ARM only, debug too (owner, 2026-12-24; DESIGN.md §14): the Navigation SDK's copies for PC emulators
        // and 32-bit phones were 33 MB. The x86_64 Google bench emulator runs the arm64 code through its translator.
        ndk { abiFilters += "arm64-v8a" }
        // Emulators without that translator, such as /e/OS: `-PbenchX86` makes a PC-only test build (DESIGN.md §15.3a). Never a release.
        if (providers.gradleProperty("benchX86").isPresent) {
            require(gradle.startParameter.taskNames.none { it.contains("release", ignoreCase = true) || it.contains("bundle", ignoreCase = true) }) { "benchX86 is for debug builds only" }
            ndk { abiFilters.clear(); abiFilters += "x86_64" }
        }
    }

    signingConfigs {
        sharedSigning?.let { p ->
            create("shared") {
                storeFile = file(p.getProperty("storeFile"))
                storePassword = p.getProperty("storePassword")
                keyAlias = p.getProperty("keyAlias")
                keyPassword = p.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            signingConfigs.findByName("shared")?.let { signingConfig = it }
        }
        release {
            signingConfigs.findByName("shared")?.let { signingConfig = it }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Native debug symbols (symbol tables of the Navigation SDK's .so files) go into the bundle, so Play
            // can symbolicate native crashes and stops warning on upload (DESIGN.md §13.3). Needs the NDK.
            ndk { debugSymbolLevel = "SYMBOL_TABLE" }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // Navigation SDK requires desugaring for java.time etc. on older API levels.
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            // android.util.Log and friends return defaults instead of throwing in plain JVM tests (DESIGN.md §15.1).
            isReturnDefaultValues = true
            // Robolectric needs the merged manifest and resources (DESIGN.md §15.1, the Robolectric tier).
            isIncludeAndroidResources = true
        }
    }
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// Robolectric (SDK 36 on JDK 21) reaches into java.base internals for shared memory and file descriptors.
tasks.withType<Test>().configureEach {
    jvmArgs(
        "--add-exports=java.base/jdk.internal.access=ALL-UNNAMED",
        "--add-opens=java.base/java.io=ALL-UNNAMED",
        "--add-opens=java.base/java.lang=ALL-UNNAMED",
    )
}

// Hilt's generated Java compile tasks need a full JDK too (the machine may only have a JRE).
java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

// No Google Play services (DESIGN.md §19.2): the app must run without them. Mapbox's one use of them, Cronet, has a stand-in of its own.
configurations.configureEach {
    exclude(group = "com.google.android.gms")
}

dependencies {
    implementation(project(":core"))

    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.androidx.car.app)
    implementation(libs.androidx.car.app.projected)
    implementation(libs.mapbox.navigation)
    implementation(libs.mapbox.navigation.maps)
    implementation(libs.mapbox.navigation.tripdata)
    implementation(libs.mapbox.navigation.components)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.okhttp)
    implementation(libs.jsoup)
    implementation(libs.hilt.work)
    ksp(libs.hilt.androidx.compiler)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.activity.compose)

    coreLibraryDesugaring(libs.desugar.jdk.libs)

    testImplementation(libs.junit)
    // Ov2Samples: made-up OV2 files with the real files' structure (DESIGN.md §5.6, §6.4).
    testImplementation(testFixtures(project(":core")))
    testImplementation(libs.okhttp.mockwebserver)
    // Real org.json for JVM tests (Android's is a stub there).
    testImplementation("org.json:json:20240303")
    testImplementation(libs.kotlinx.coroutines.test)
    // The Robolectric tier (DESIGN.md §15.1): screens as templates, Room in memory, workers, notifications, views.
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.androidx.car.app.testing)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
