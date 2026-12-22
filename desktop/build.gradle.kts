// Wersja na Windowsa (Compose Multiplatform, JVM): te same ekrany i ta sama logika co na Androidzie.
// Kod wspólny jest w app/src/main/java; tu tylko okno (Main.kt) i elementy zależne od platformy (efm/app/Platform.kt).
// Instalator i wersja przenośna powstają na Windowsie (jpackage nie buduje dla innego systemu): zadanie windows w CI.
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("plugin.compose")
    id("org.jetbrains.compose")
}

repositories {
    google()
    maven("https://repo1.maven.org/maven2/")
    mavenCentral()
}

sourceSets["main"].java.srcDir("../app/src/main/java")

kotlin {
    compilerOptions {
        freeCompilerArgs.addAll(
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
        )
    }
}

dependencies {
    implementation(project(":core-model"))
    implementation(project(":core-gen"))
    implementation(project(":core-sim"))
    implementation(project(":core-season"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation("org.jetbrains.compose.material:material-icons-core:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")

    // Test przejścia przez grę w oknie (JUnit 4 przez silnik vintage, bo pozostałe moduły używają JUnit 5).
    testImplementation(compose.desktop.uiTestJUnit4)
    testImplementation("junit:junit:4.13.2")
    testRuntimeOnly("org.junit.vintage:junit-vintage-engine:5.10.2")
}

tasks.withType<Test>().configureEach {
    maxHeapSize = "3g"
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        events("failed", "passed")
        showStandardStreams = true
    }
}

compose.desktop {
    application {
        mainClass = "efm.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "EuroFootball Manager"
            packageVersion = "1.0." + (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0)
            // Instalator MSI (WiX) przyjmuje tylko znaki ze strony kodowej 1252: bez polskich liter (błąd LGHT0311).
            description = "Football manager"
            vendor = "EuroFootball Manager"
            // Zapis gry (Kryo, Objenesis) potrzebuje m.in. jdk.unsupported: pełny zestaw modułów zamiast zgadywania.
            includeAllModules = true
            windows {
                iconFile.set(project.file("icons/icon.ico"))
                menu = true
                shortcut = true
                dirChooser = true
                perUserInstall = true
                menuGroup = "EuroFootball Manager"
                // Stały identyfikator: nowa wersja instalatora aktualizuje poprzednią zamiast instalować obok.
                upgradeUuid = "6f1c2d9e-4b7a-4e2f-9c41-3a8e5d7b0f12"
            }
        }
    }
}
