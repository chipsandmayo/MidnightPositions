import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// CI passes the GitHub run number so every release has a higher version than the last.
val ciVersionCode = (System.getenv("VERSION_CODE") ?: "1").toInt()
val signingFile = System.getenv("SIGNING_STORE_FILE")?.let { file(it) }?.takeIf { it.exists() }
fun prop(name: String, default: String = "") = (project.findProperty(name) as String?)?.takeIf { it.isNotBlank() } ?: default
fun quoted(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "com.chipsandmayo.midnightpositions"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.chipsandmayo.midnightpositions"
        minSdk = 26
        targetSdk = 36
        versionCode = ciVersionCode
        versionName = "1.0.$ciVersionCode"
        // phones only (keeps the bundled OCR model small)
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }

        manifestPlaceholders["admobAppId"] = prop("admobAppId", "ca-app-pub-3940256099942544~3347511713")
        buildConfigField("String", "ADMOB_BANNER_ID", quoted(prop("admobBannerId", "ca-app-pub-3940256099942544/9214589741")))
        buildConfigField("String", "MAP_TILE_URL", quoted(prop("mapTileUrl")))
        buildConfigField("String", "MAP_TILE_ATTRIBUTION", quoted(prop("mapTileAttribution", "© OpenStreetMap contributors")))
        buildConfigField("String", "DEVELOPER_NAME", quoted(prop("developerName", "Midnight Positions developer")))
        buildConfigField("String", "CONTACT_EMAIL", quoted(prop("contactEmail", "")))
    }

    flavorDimensions += "store"
    productFlavors {
        // Google Play build: ads, updates only through Play.
        create("play") {
            dimension = "store"
            buildConfigField("boolean", "SELF_UPDATE", "false")
            buildConfigField("boolean", "ADS_ENABLED", "true")
        }
        // Direct download from GitHub: no ads, in-app updater.
        create("github") {
            dimension = "store"
            buildConfigField("boolean", "SELF_UPDATE", "true")
            buildConfigField("boolean", "ADS_ENABLED", "false")
        }
    }

    signingConfigs {
        create("release") {
            if (signingFile != null) {
                storeFile = signingFile
                storePassword = System.getenv("SIGNING_STORE_PASSWORD")
                keyAlias = System.getenv("SIGNING_KEY_ALIAS")
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (signingFile != null) signingConfigs.getByName("release")
            else signingConfigs.getByName("debug")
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
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        // keep native libraries uncompressed and page-aligned (Play's 16 KB page size requirement)
        jniLibs { useLegacyPackaging = false }
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation(platform("androidx.compose:compose-bom:2025.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.osmdroid:osmdroid-android:6.1.20")
    // on-device OCR for importing positions from scanned documents (bundled model, works offline)
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // ads (Play build) + Google's consent form for UK/EEA users
    implementation("com.google.android.gms:play-services-ads:24.3.0")
    implementation("com.google.android.ump:user-messaging-platform:3.2.0")
}
