import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The app on the watch. It shows what the phone tells it, and sends back what you tap.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val tVersion: String by rootProject.extra
val tVersionCode: Int by rootProject.extra

val keystorePath = providers.environmentVariable("T_KEYSTORE_FILE").orNull

android {
    namespace = "io.github.tomasmendes94.everything.wear"
    compileSdk = 36

    defaultConfig {
        // The same ID and signing key as the app on the phone, or Google Play services keeps the two apart.
        applicationId = "io.github.tomasmendes94.everything"
        minSdk = 33
        targetSdk = 36
        versionCode = tVersionCode
        versionName = tVersion
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("T_KEYSTORE_PASSWORD")
                keyAlias = "t"
                keyPassword = System.getenv("T_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            // Smaller, because every update goes over Bluetooth.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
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
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":core:watch"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.wear.compose.material3)
    implementation(libs.androidx.wear.compose.foundation)
    implementation(libs.androidx.wear.tiles)
    implementation(libs.androidx.wear.protolayout)
    implementation(libs.androidx.wear.protolayout.material3)
    implementation(libs.play.services.wearable)

    testImplementation(libs.junit)
    testImplementation(libs.org.json)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}
