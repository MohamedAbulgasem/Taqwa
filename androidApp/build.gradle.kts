import java.util.Properties

// A plain Android application compiled by AGP's built-in Kotlin: since AGP 9 an application
// module cannot also apply the Kotlin Multiplatform plugin. Everything shared lives in `shared`.
plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

dependencies {
    implementation(project(":shared"))
    implementation(compose.runtime)
    implementation(compose.foundation)
    implementation(compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.glance.appwidget)
    // The debug build's watch card gallery (src/debug) gives its Prayer view model a settings store
    // of its own. DataStore already ships inside :shared at this version; :shared takes it as
    // `implementation`, so only the debug source set's compiler needs to be shown it.
    debugImplementation(libs.datastore.preferences)

    // kotlin.test over JUnit 4, the runner AGP's unit tests use, as :wearApp names it.
    testImplementation(kotlin("test-junit"))
    // The prayer widget's countdown block drawn by Glance into RemoteViews and applied by Robolectric's
    // Android as a launcher applies it, at the API levels whose RemoteViews differ (BlockLineLauncherTest).
    testImplementation(libs.robolectric)
}

// ── Store signing ─────────────────────────────────────────────────────────────────
// The upload key lives outside the repository. `keystore.properties` at the repository root
// (git-ignored; keystore.properties.example shows the shape) names it. When the file is absent
// the release build is left unsigned, as before, so any machine can still build and a debug key
// can sign a device copy by hand. scripts/release.sh builds the store artefacts.
// -Ptaqwa.unsignedRelease=true leaves the release unsigned whatever the file says, without reading it:
// every release-type build but scripts/release.sh's passes it, and :wearApp reads it the same way
// (plan 5 Task 3, scripts/test-unsigned-release.sh). Any value but true or false stops the build, so
// a misspelt one never signs.
val unsignedRelease: Boolean = when (val value = providers.gradleProperty("taqwa.unsignedRelease").orNull) {
    null, "false" -> false
    "true" -> true
    else -> error("taqwa.unsignedRelease is true or false, not '$value'")
}
val keystoreProperties: Properties? = rootProject.file("keystore.properties")
    .takeIf { !unsignedRelease && it.isFile }
    ?.let { file -> Properties().also { props -> file.inputStream().use { props.load(it) } } }

android {
    namespace = "world.taqwa.app"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    signingConfigs {
        keystoreProperties?.let { props ->
            create("release") {
                storeFile = rootProject.file(props.getProperty("storeFile"))
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
            }
        }
    }

    // The app is written in ten languages; the other seventy-odd locales in the APK were
    // AndroidX's own strings. Android's resource system still spells Indonesian "in". The bundle
    // keeps every language on every phone because the app can be switched to any of them on any
    // phone (locales_config.xml) and the widget labels must follow. The filter keeps a library's
    // strings in the ten too, Media3's "Now playing" channel among them.
    androidResources {
        localeFilters += listOf("en", "ar", "fr", "tr", "in", "ur", "bn", "fa", "ms", "hi")
    }
    bundle {
        language {
            enableSplit = false
        }
    }


    defaultConfig {
        applicationId = "world.taqwa.app"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 48
        versionName = "1.9.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    // Glance's layouts, which Robolectric inflates when a test applies the widget's RemoteViews. Robolectric's
    // Android 16 sets up its shared memory through the JDK's own file descriptor access, which JDK 21 opens only on request.
    testOptions.unitTests.isIncludeAndroidResources = true
    testOptions.unitTests.all {
        it.jvmArgs("--add-opens=java.base/java.io=ALL-UNNAMED", "--add-exports=java.base/jdk.internal.access=ALL-UNNAMED")
    }

    buildTypes {
        release {
            // Code shrinking only. The first attempt also shrank resources and deleted res/raw
            // (nothing references the sounds by R id, only by android.resource:// URI), which
            // crashed the sound sheet and silenced the channels; the Glance widgets went with it.
            // Resources are kept whole until each is either referenced by id or listed in
            // res/raw/keep.xml, and every sound, both widgets and a real alarm are checked on a
            // device before shrinking is trusted again.
            isMinifyEnabled = true
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }
}

kotlin {
    jvmToolchain(21)
}
