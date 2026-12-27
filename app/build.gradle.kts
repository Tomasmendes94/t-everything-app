import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.google.services)
}

val tVersion: String by rootProject.extra
val tVersionCode: Int by rootProject.extra

// Only the release workflow (or a local release build) sets these. The key is never in the repo.
val keystorePath = providers.environmentVariable("T_KEYSTORE_FILE").orNull

// Which Firebase project a release talks to. Not in the repo: the release workflow writes it from a secret.
// Debug builds don't need it, see core/data/src/debug.
googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.IGNORE }
if (keystorePath != null) {
    // client_type 3 is what Google sign-in needs. Without it T would install and then not let you in.
    val config = file("src/release/google-services.json")
    require(config.exists() && Regex("\"client_type\":\\s*3").containsMatchIn(config.readText())) { "$config is missing or has no sign-in client" }
}

android {
    namespace = "io.github.tomasmendes94.everything"
    compileSdk = 36

    defaultConfig {
        // Registered with Google together with the signing key. Changing it makes a different app.
        applicationId = "io.github.tomasmendes94.everything"
        minSdk = 31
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
            // Lets a test build sit next to the real app.
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // Readium, the book reader, does not build without it.
        isCoreLibraryDesugaringEnabled = true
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
    implementation(project(":core:ai"))
    implementation(project(":core:data"))
    implementation(project(":core:files"))
    implementation(project(":core:module"))
    implementation(project(":core:push"))
    implementation(project(":core:reminders"))
    implementation(project(":core:ui"))
    implementation(project(":core:watch"))
    implementation(project(":feature:alerts"))
    implementation(project(":feature:audiobooks"))
    implementation(project(":feature:birthdays"))
    implementation(project(":feature:books"))
    implementation(project(":feature:codes"))
    implementation(project(":feature:diet"))
    implementation(project(":feature:money"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.play.services.wearable)
    implementation(libs.kotlinx.coroutines.play.services)

    coreLibraryDesugaring(libs.desugar)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // Android's org.json is only a stub in local unit tests.
    testImplementation(libs.org.json)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.uiautomator)
    androidTestImplementation(libs.androidx.health.connect)
}
