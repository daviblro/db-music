import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Version from gradle.properties (appVersionName = X.Y.Z or X.Y.Z-pre.N). The version code orders
// them: X.Y.Z-beta.3 < X.Y.Z, and every release is above the one before.
val appVersionName = providers.gradleProperty("appVersionName").get()
val appVersionCode = Regex("""^(\d+)\.(\d+)\.(\d+)(?:-[0-9A-Za-z.-]*?(\d+)?)?$""").matchEntire(appVersionName)?.let { m ->
    val (major, minor, patch) = m.destructured
    val pre = m.groupValues[4]
    val base = (major.toInt() * 10_000 + minor.toInt() * 100 + patch.toInt()) * 100
    base + if (appVersionName.contains('-')) (pre.toIntOrNull() ?: 0).coerceIn(0, 98) else 99
} ?: error("appVersionName '$appVersionName' is not X.Y.Z or X.Y.Z-pre.N")

// Release signing: environment variables (CI) or keystore.properties (local, not committed).
// Without them, release builds are signed with the debug key and cannot update a published install.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun signingValue(env: String, prop: String): String? = System.getenv(env)?.takeIf { it.isNotBlank() } ?: keystoreProps.getProperty(prop)
val releaseStoreFile = signingValue("ANDROID_KEYSTORE_FILE", "storeFile")

android {
    namespace = "app.musicplayer"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "app.musicplayer"
        minSdk = 28
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
        val repo = providers.gradleProperty("updateRepo").get()
        buildConfigField("String", "UPDATE_REPO", "\"$repo\"")
        // GitHub API base; a local test server can stand in for it (-PupdateApi=http://127.0.0.1:8765)
        buildConfigField("String", "UPDATE_API", "\"${providers.gradleProperty("updateApi").getOrElse("https://api.github.com")}\"")
    }

    signingConfigs {
        if (releaseStoreFile != null) create("release") {
            storeFile = rootProject.file(releaseStoreFile)
            storePassword = signingValue("ANDROID_KEYSTORE_PASSWORD", "storePassword")
            keyAlias = signingValue("ANDROID_KEY_ALIAS", "keyAlias")
            keyPassword = signingValue("ANDROID_KEY_PASSWORD", "keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }

    // Native "custom decoder": Monkey's Audio, WavPack and DSD (src/main/cpp)
    ndkVersion = "29.0.14206865"
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "4.1.2"
        }
    }
}

// <appDisplayName>-<version>-release.apk, the name the release workflow publishes. The updater takes any .apk in the
// release and looks up this name in SHA256SUMS.txt, so the prefix can change. No spaces: GitHub would rename the file.
base.archivesName = "${providers.gradleProperty("appDisplayName").get()}-$appVersionName"

ksp { arg("room.generateKotlin", "true") }

// CHANGELOG.md goes into the app as an asset, for Settings › About › Changelog
abstract class BundleChangelog : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val changelog: RegularFileProperty

    @get:OutputDirectory
    abstract val assets: DirectoryProperty

    @TaskAction
    fun bundle() {
        changelog.get().asFile.copyTo(assets.file("changelog.md").get().asFile, overwrite = true)
    }
}
androidComponents {
    onVariants { variant ->
        val bundle = tasks.register<BundleChangelog>("bundle${variant.name.replaceFirstChar(Char::uppercase)}Changelog") {
            changelog = rootProject.layout.projectDirectory.file("CHANGELOG.md")
        }
        variant.sources.assets?.addGeneratedSourceDirectory(bundle, BundleChangelog::assets)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    implementation(libs.media3.cast)
    implementation(libs.mediarouter)
    // MediaRouter / Cast pull an old Fragment; activity-result APIs need 1.3+ (lint InvalidFragmentVersionForActivityResult)
    implementation(libs.fragment)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.datastore.preferences)
    implementation(libs.coil.compose)
    implementation(libs.coil.network)
    implementation(libs.palette)
    implementation(libs.jaudiotagger)
    implementation(libs.documentfile)
    implementation(libs.okhttp)
    testImplementation(libs.junit)
}
