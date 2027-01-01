import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// One signing key for every build, so any build installs over any other (DESIGN.md §13.3).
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
        versionCode = 13
        // The default carries the date of the last version bump (DESIGN.md §13.3); -PversionName=… still stamps a one-off build.
        versionName = (project.findProperty("versionName") as String?) ?: "0.2.2-2027-01-01.3"
        // The git commit the build came from, shown in Settings → About; "-dirty" when the tree had changes.
        val commit = providers.exec { commandLine("git", "rev-parse", "--short=9", "HEAD"); isIgnoreExitValue = true }
            .standardOutput.asText.map { it.trim().ifEmpty { "unknown" } }
        val dirty = providers.exec { commandLine("git", "status", "--porcelain", "--untracked-files=no"); isIgnoreExitValue = true }
            .standardOutput.asText.map { if (it.isBlank()) "" else "-dirty" }
        buildConfigField("String", "GIT_COMMIT", "\"${commit.get()}${dirty.get()}\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // 64-bit ARM only, debug too (owner, 2026-12-24; DESIGN.md §14): the libraries' copies for PC emulators
        // and 32-bit phones would take it over 50 MB. The x86_64 Google Play emulator runs the arm64 code through its translator.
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
            // Native debug symbols (symbol tables of Mapbox's .so files) go into the bundle, so Play
            // can symbolicate native crashes and stops warning on upload (DESIGN.md §13.3). Needs the NDK.
            ndk { debugSymbolLevel = "SYMBOL_TABLE" }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // java.time etc. on the older Android versions we run on.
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

/**
 * The list of every third-party library in the app, with its version and licence (DESIGN.md §13 item 13), as
 * `assets/sbom.json` in CycloneDX form. Made from what Gradle put in this very build, so it can't fall behind; a library
 * whose own record names no licence fails the build until it is settled. The data and artwork that aren't ours come
 * after them, from third-party-data.txt and the charging zones' own file, then the parts inside Mapbox's compiled map
 * code, from the licence file Mapbox publishes for that version, which goes into the app whole.
 */
abstract class SbomTask : DefaultTask() {
    /** One library a line: group, name, version, licence and its address, tab-separated. */
    @get:Input abstract val libraries: ListProperty<String>
    /** Name, who made it, version, licence, its address, where it came from: a line each, tab-separated. */
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val data: RegularFileProperty
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val zones: RegularFileProperty
    /** The zones only a build for the Play testers has, with no licence yet (DESIGN.md §6.6); empty without the file. */
    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY) abstract val testZones: ConfigurableFileCollection
    /** The lists that come with the app; each file says whose it is in its `credit` line (DESIGN.md §6.5b, §6.7). */
    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY) abstract val lists: ConfigurableFileCollection
    /** mapbox-maps-<version>.md: Mapbox's LICENSE.md at that version's tag. */
    @get:InputDirectory @get:PathSensitive(PathSensitivity.NAME_ONLY) abstract val licences: DirectoryProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction fun write() {
        val rows = libraries.get().map { it.split('\t') }
        val unknown = rows.filter { it[3].isBlank() }
        check(unknown.isEmpty()) { "No licence known for: " + unknown.joinToString { it.take(3).joinToString(":") } }
        val zoneLines = zones.get().asFile.readLines()
        val fetched = zoneLines.first { it.startsWith("# Fetched ") }.removePrefix("# Fetched ").removeSuffix(".")
        val ogl = listOf("Open Government Licence", "https://www.nationalarchives.gov.uk/doc/open-government-licence/version/3/")
        val others = zoneLines.filter { it.startsWith("zone\t") }.map { it.split('\t') }
            .map { listOf(it[1], it[3], if (it[4] == "-") "fetched $fetched" else it[4]) + ogl + it[5] + it[6] } +
            testZones.files.filter { it.exists() }.flatMap { it.readLines() }.filter { it.startsWith("zone\t") }.map { it.split('\t') }
                .map { listOf(it[1], it[3], if (it[4] == "-") "no date given" else it[4], "No licence stated; permission asked for", it[5], it[5], "-") } +
            data.get().asFile.readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t') + "-" }
        val credited = others + lists.files.sorted().map { file ->
            val lines = file.readLines()
            fun line(start: String) = checkNotNull(lines.find { it.startsWith("$start\t") }) { "$file has no $start line" }.split('\t').drop(1)
            val (what, who, licence) = line("credit")
            listOf(what, who, line("date")[0].substringBefore(" · "), licence) + line("credit").drop(3)
        }
        credited.forEach { o -> check(o.size == 7 && o.none { it.isBlank() }) { "Not fully credited: $o" } }
        val dataComponents = credited.map { o ->
            mapOf(
                "type" to "data", "publisher" to o[1], "name" to o[0], "version" to o[2],
                "licenses" to listOf(mapOf("license" to mapOf("name" to o[3], "url" to o[4]))),
                "externalReferences" to listOf(mapOf("type" to "distribution", "url" to o[5])),
            ) + if (o[6] == "-") emptyMap() else mapOf("copyright" to o[6])
        }
        val maps = rows.first { it[0] == "com.mapbox.maps" }[2]
        val mapsLicence = licences.get().file("mapbox-maps-$maps.md").asFile
        check(mapsLicence.exists()) { "Mapbox's maps are now $maps: save https://raw.githubusercontent.com/mapbox/mapbox-maps-android/v$maps/LICENSE.md as $mapsLicence" }
        mapsLicence.copyTo(outputDir.file("licences/mapbox-maps.md").get().asFile, overwrite = true)
        // Its headings: ### name,version,licence,author,address
        val compiledIn = mapsLicence.readLines().filter { it.startsWith("### ") && it.count { c -> c == ',' } >= 4 }.map { it.removePrefix("### ").split(',') }.map { p ->
            mapOf(
                "type" to "library", "publisher" to p.subList(3, p.size - 1).joinToString(","), "name" to p[0], "version" to p[1],
                "licenses" to listOf(mapOf("license" to mapOf("name" to p[2], "url" to "https://github.com/mapbox/mapbox-maps-android/blob/v$maps/LICENSE.md"))),
                "externalReferences" to listOf(mapOf("type" to "website", "url" to p.last())),
            )
        }
        check(compiledIn.isNotEmpty()) { "Nothing read from $mapsLicence" }
        val components = rows.map { (group, name, version, licence, url) ->
            mapOf(
                "type" to "library", "group" to group, "name" to name, "version" to version, "purl" to "pkg:maven/$group/$name@$version",
                "licenses" to listOf(mapOf("license" to mapOf("name" to licence, "url" to url).filterValues { it.isNotBlank() })),
            )
        }
        val bom = mapOf("bomFormat" to "CycloneDX", "specVersion" to "1.6", "version" to 1, "components" to components + dataComponents + compiledIn)
        outputDir.file("sbom.json").get().asFile.writeText(groovy.json.JsonOutput.toJson(bom))
    }
}

/** The licence a library's Maven record gives, or its parent's; several are joined. Name and address. */
fun licenceOf(group: String, name: String, version: String): Pair<String, String> {
    val pom = dependencies.createArtifactResolutionQuery().forModule(group, name, version)
        .withArtifacts(org.gradle.maven.MavenModule::class, org.gradle.maven.MavenPomArtifact::class).execute()
        .resolvedComponents.flatMap { it.getArtifacts(org.gradle.maven.MavenPomArtifact::class) }
        .filterIsInstance<org.gradle.api.artifacts.result.ResolvedArtifactResult>().firstOrNull()?.file ?: return "" to ""
    val project = groovy.xml.XmlParser(false, false).parse(pom)
    fun groovy.util.Node.child(n: String) = children().filterIsInstance<groovy.util.Node>().firstOrNull { it.name() == n }
    val licences = project.child("licenses")?.children().orEmpty().filterIsInstance<groovy.util.Node>()
        .map { (it.child("name")?.text()?.trim().orEmpty()) to (it.child("url")?.text()?.trim().orEmpty()) }.filter { it.first.isNotEmpty() }
        // One licence under half a dozen spellings.
        .map { (n, u) -> if ("Apache" in n) "Apache License 2.0" to "https://www.apache.org/licenses/LICENSE-2.0" else n to u }
    if (licences.isNotEmpty()) return licences.joinToString(" / ") { it.first } to licences.first().second
    val parent = project.child("parent") ?: return "" to ""
    fun of(n: String) = parent.child(n)?.text()?.trim().orEmpty()
    return licenceOf(of("groupId"), of("artifactId"), of("version"))
}

/** The libraries of [configuration] that put a file in the app: not our own `:core`, nor records with no code (version lists, empty shells). */
fun librariesIn(configuration: Configuration) = configuration.incoming
    .artifactView { lenient(true); componentFilter { it is ModuleComponentIdentifier } }.artifacts.artifacts
    .mapNotNull { it.id.componentIdentifier as? ModuleComponentIdentifier }

androidComponents.onVariants { variant ->
    val task = tasks.register<SbomTask>("sbom${variant.name.replaceFirstChar(Char::uppercase)}") {
        data.set(layout.projectDirectory.file("third-party-data.txt"))
        licences.set(layout.projectDirectory.dir("licences"))
        zones.set(rootProject.layout.projectDirectory.file("core/src/main/resources/io/autonav/alerts/core/nav/zone-outlines.txt"))
        testZones.from(rootProject.layout.projectDirectory.file("core/src/main/resources/io/autonav/alerts/core/nav/zone-outlines-testers.txt"))
        lists.from(rootProject.layout.projectDirectory.dir("core/src/main/resources/io/autonav/alerts/core/poi").asFileTree)
        libraries.set(provider {
            (librariesIn(variant.runtimeConfiguration) + librariesIn(configurations["coreLibraryDesugaring"])).distinct()
                .map { id -> licenceOf(id.group, id.module, id.version).let { (l, u) -> listOf(id.group, id.module, id.version, l, u).joinToString("\t") } }.sorted()
        })
    }
    variant.sources.assets?.addGeneratedSourceDirectory(task, SbomTask::outputDir)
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
