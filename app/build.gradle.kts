import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "app.crate.scanner"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    // Release signing: paths come from git-ignored local.properties; without them the release build is unsigned.
    val releaseStore = localProps.getProperty("release.storeFile")?.let(::file)?.takeIf { it.exists() }
    val releasePassword = localProps.getProperty("release.passwordFile")?.let(::file)?.takeIf { it.exists() }?.readText()?.trim()
    signingConfigs {
        if (releaseStore != null && releasePassword != null) {
            create("release") {
                storeFile = releaseStore
                storePassword = releasePassword
                keyAlias = "crate-scanner"
                keyPassword = releasePassword
            }
        }
    }

    defaultConfig {
        applicationId = "app.crate.scanner"
        minSdk = 26
        targetSdk = 37
        versionCode = 3
        versionName = "0.2.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "USER_AGENT", "\"CrateScanner/0.1 (personal Android collection app)\"")
        buildConfigField("String", "DEV_TOKEN", "\"\"")
        // No Discogs app key in release builds: users bring their own (Settings), so the public APK holds no secret.
        buildConfigField("String", "DISCOGS_CONSUMER_KEY", "\"\"")
        buildConfigField("String", "DISCOGS_CONSUMER_SECRET", "\"\"")
        buildConfigField("String", "OAUTH_CALLBACK", "\"crate-scanner://oauth\"")
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            // Personal token only in debug builds, never in release.
            buildConfigField("String", "DEV_TOKEN", "\"${localProps.getProperty("discogs.token", "")}\"")
            // Debug builds can take the developer's Discogs app key from git-ignored local.properties.
            buildConfigField("String", "DISCOGS_CONSUMER_KEY", "\"${localProps.getProperty("discogs.consumerKey", "")}\"")
            buildConfigField("String", "DISCOGS_CONSUMER_SECRET", "\"${localProps.getProperty("discogs.consumerSecret", "")}\"")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfigs.findByName("release")?.let { signingConfig = it }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Phones only: ML Kit's x86 libraries (emulators, some Chromebooks) would double the APK.
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        }
        // Release-optimised build that installs over the debug app (same ID and debug key, data kept),
        // for judging smoothness: debug builds of Compose run far slower than what users get.
        create("benchmark") {
            initWith(getByName("release"))
            applicationIdSuffix = ".debug"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
            buildConfigField("String", "DEV_TOKEN", "\"${localProps.getProperty("discogs.token", "")}\"")
            buildConfigField("String", "DISCOGS_CONSUMER_KEY", "\"${localProps.getProperty("discogs.consumerKey", "")}\"")
            buildConfigField("String", "DISCOGS_CONSUMER_SECRET", "\"${localProps.getProperty("discogs.consumerSecret", "")}\"")
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        // Compose UI tests run on the JVM with Robolectric (no phone needed, nothing installed or wiped).
        unitTests.isIncludeAndroidResources = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    jvmToolchain(21)
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)

    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.datastore.preferences)
    implementation(libs.tink.android)
    implementation(libs.androidx.browser)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.palette.ktx)
    implementation(libs.camerax.core)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.view)
    implementation(libs.mlkit.barcode)
    implementation(libs.mlkit.text)
    implementation(libs.work.runtime.ktx)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
