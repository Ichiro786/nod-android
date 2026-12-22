plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "io.github.ichiro786.nodandroid"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.ichiro786.nodandroid"
        minSdk = 26
        targetSdk = 37
        versionCode = 14
        versionName = "0.11.2"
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

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.activity.compose)
    implementation("androidx.biometric:biometric:1.1.0")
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
}
