plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Numer builda z GitHub Actions (github.run_number). Lokalnie = 1.
val buildNumber = (System.getenv("BUILD_NUMBER") ?: "1").toInt()
// Wersja stabilna (stableVersion) albo testowa (BETA=1). versionCode rośnie razem z numerem builda w obu,
// więc z bety można przejść na stabilną i odwrotnie bez odinstalowania.
val beta = System.getenv("BETA") == "1"
val betaBase = (project.findProperty("betaBase") as String?)?.toIntOrNull() ?: 0

val stableVersion = (project.findProperty("stableVersion") as String?) ?: "2.0"
val betaVersion = (project.findProperty("betaVersion") as String?) ?: stableVersion

android {
    namespace = "pl.mati.carosconnect"
    compileSdk = 34

    defaultConfig {
        applicationId = "pl.mati.carosconnect"
        minSdk = 26
        targetSdk = 34
        versionCode = 100_000 + buildNumber
        versionName = if (beta) "$betaVersion-beta.${buildNumber - betaBase}" else stableVersion
        // tylko ARM (radio i telefony) – mniejszy plik aktualizacji
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        buildConfigField("String", "UPDATE_REPO", "\"matixpompayt/Caros-connect\"")
        buildConfigField("boolean", "BETA", beta.toString())
    }

    signingConfigs {
        create("caros") {
            storeFile = rootProject.file("keystore/caros.jks")
            storePassword = "caros-2026"
            keyAlias = "caros"
            keyPassword = "caros-2026"
        }
    }

    buildTypes {
        debug { signingConfig = signingConfigs.getByName("caros") }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("caros")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }

    packaging {
        // biblioteki natywne (mapa) skompresowane w APK – szybsze pobieranie aktualizacji
        jniLibs { useLegacyPackaging = true }
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.activity:activity-compose:1.8.2")
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    implementation(project(":core"))
    // mapa wektorowa 3D (OpenFreeMap, bez klucza)
    implementation("org.maplibre.gl:android-sdk:11.5.2")
    implementation("androidx.work:work-runtime-ktx:2.9.0")
    // skaner kodów QR (bez Usług Google – działa na każdym Androidzie)
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("com.google.zxing:core:3.5.3")
}

// zrzuty nowego wyglądu: ./gradlew :app:recordPaparazziDebug -Pscreens (workflow „Zrzuty ekranu”)
if (project.hasProperty("screens")) {
    apply(plugin = "app.cash.paparazzi")
    android.sourceSets.getByName("test").java.srcDir("src/screens/java")
}
