plugins {
    alias(libs.plugins.android.application)
    id("com.google.gms.google-services") version "4.4.4" apply false
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

if (file("google-services.json").isFile) apply(plugin = "com.google.gms.google-services")

android {
    namespace = "io.github.ichiro786.nodandroid"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.ichiro786.nodandroid"
        minSdk = 26
        targetSdk = 37
        versionCode = 35
        versionName = "0.19.7"
        if (providers.gradleProperty("nodArm64").orNull == "true") ndk.abiFilters += "arm64-v8a"
    }

    val keystorePath = System.getenv("NOD_KEYSTORE_PATH")
    if (!keystorePath.isNullOrBlank()) {
        signingConfigs.create("release") {
            storeFile = file(keystorePath)
            storePassword = System.getenv("NOD_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("NOD_KEY_ALIAS")
            keyPassword = System.getenv("NOD_KEY_PASSWORD")
        }
    }

    buildTypes.named("release") {
        signingConfig = signingConfigs.findByName("release")
        isMinifyEnabled = true
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Screens render with the real graphics pipeline, so blur and clipping show up in the images.
            it.maxHeapSize = "3g"
            it.maxParallelForks = if (Runtime.getRuntime().availableProcessors() >= 4) 3 else 1
            it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
            it.systemProperty("roborazzi.test.record", "true")
            it.systemProperty("nod.screens", System.getenv("NOD_SCREENS") ?: "build/outputs/screens")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.activity.compose)
    implementation("com.google.firebase:firebase-messaging:25.0.1")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.9")
    implementation(libs.browser)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.navigation.compose)
    implementation(libs.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.compose.animation)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.compose.ui)
    implementation(libs.haze)
    implementation(libs.okhttp)
    implementation(libs.okhttp.sse)
    implementation(libs.scanner)
    implementation(libs.zxing)
    implementation(libs.splash)
    implementation(libs.shapes)
    implementation(libs.markdown)

    testImplementation(libs.junit)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.compose.ui.test)
    debugImplementation(libs.compose.ui.test.manifest)
}
