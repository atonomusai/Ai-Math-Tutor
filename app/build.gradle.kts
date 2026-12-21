import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.navigation.safeargs)
}

// Firebase turns on by itself once app/google-services.json (Firebase console > Project settings >
// Your apps) is in place. Without it the app still builds and runs, just without sign-in.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
    apply(plugin = "com.google.firebase.crashlytics")
}

// Backend address comes from local.properties (not committed), e.g.
// BACKEND_BASE_URL=https://ai-tutor.<your-subdomain>.workers.dev/
// Default points the emulator at `wrangler dev` running on this computer.
val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val backendBaseUrl: String = localProps.getProperty("BACKEND_BASE_URL") ?: "http://10.0.2.2:8787/"

android {
    namespace = "com.autonoumus.ai.aitutormathhelpertimeline"
    compileSdk {
        version = release(36)
    }

    defaultConfig {
        applicationId = "com.autonoumus.ai.aitutormathhelpertimeline"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }

        buildConfigField("String", "BACKEND_BASE_URL", "\"$backendBaseUrl\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    testOptions {
        // android.util.Log and similar return defaults in JVM unit tests instead of throwing.
        unitTests.isReturnDefaultValues = true
    }
    androidResources {
        // Only the languages the app is translated into; drops library translations we never show.
        localeFilters += listOf("en", "es", "de", "fr", "it", "ru", "pt", "ja")
    }
    packaging {
        resources {
            // PdfBox brings BouncyCastle for encrypted PDFs; these post-quantum tables (~4 MB) are never used.
            excludes += "org/bouncycastle/pqc/**"
        }
    }
    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    // Core and views
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    // Chrome Custom Tabs for Privacy Policy / Terms (back to the app with Back)
    implementation(libs.androidx.browser)
    implementation(libs.material)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.navigation.fragment.ktx)
    implementation(libs.androidx.navigation.ui.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    // Hilt
    implementation(libs.hilt.android)
    implementation(libs.navigation.fragment.ktx)
    implementation(libs.navigation.ui.ktx)
    ksp(libs.hilt.compiler)

    // Local storage
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)

    // Networking
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.sse)
    implementation(libs.okhttp.logging)

    // Images, camera, on-device ML
    implementation(libs.coil)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.play.services.base)
    // Reads the text stored in PDFs (whole books, fast) for File Upload.
    implementation(libs.pdfbox.android)

    // Google Play subscriptions (PRO)
    implementation(libs.play.billing)
    // Google Play in-app review card (after a liked answer)
    implementation(libs.play.review)

    // Firebase: Anonymous Auth (backend sign-in), Remote Config, Crashlytics, Analytics
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.config)
    implementation(libs.firebase.crashlytics)
    implementation(libs.firebase.analytics)

    // Tests
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
