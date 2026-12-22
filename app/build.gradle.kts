// Aplikacja na Androida: Jetpack Compose, widok meczu 2D na żywo, orientacja pionowa i pozioma.
plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("plugin.compose")
}

repositories {
    google()
    maven("https://repo1.maven.org/maven2/")
    mavenCentral()
}

android {
    namespace = "efm.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "pl.eurofootball.manager"
        minSdk = 26
        targetSdk = 35
        // Każdy build z GitHub Actions ma wyższy numer, więc instaluje się jako aktualizacja.
        versionCode = 1 + (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0)
        versionName = "0.2.0"
    }

    // Stały klucz testowy w repozytorium: każda wersja z GitHub Actions instaluje się na poprzednią
    // bez odinstalowania (zapis kariery zostaje). Klucz nie chroni niczego, gra nie trafia do sklepu.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Gra nie jest publikowana: wydanie podpisane kluczem debug, do instalacji z pliku.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        // Zakładki (PrimaryTabRow) i przyciski segmentowe Material3 są oznaczone jako eksperymentalne.
        freeCompilerArgs += listOf("-opt-in=androidx.compose.material3.ExperimentalMaterial3Api", "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi")
    }

    buildFeatures { compose = true }

    // src/main: kod wspólny z wersją na Windowsa (moduł desktop); src/android: tylko Android (Activity, Platform.kt).
    sourceSets["main"].java.srcDir("src/android/java")

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "3g"
            it.testLogging {
                exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
                events("failed", "passed")
                showStandardStreams = true
            }
        }
    }

    packaging {
        resources {
            excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/versions/**/module-info.class", "module-info.class")
        }
    }
}

dependencies {
    implementation(project(":core-model"))
    implementation(project(":core-gen"))
    implementation(project(":core-sim"))
    implementation(project(":core-season"))

    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Test interfejsu na JVM (Robolectric): przejście przez ekrany od nowej gry do wyniku meczu.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
