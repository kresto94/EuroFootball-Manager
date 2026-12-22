import org.jetbrains.kotlin.gradle.dsl.JvmTarget

buildscript {
    repositories {
        google()
        maven("https://repo1.maven.org/maven2/")
        mavenCentral()
    }
    // Android Gradle Plugin tylko gdy moduł app jest włączony (jest Android SDK, patrz settings.gradle.kts),
    // żeby moduły core budowały się także bez dostępu do repozytorium Google.
    if (findProject(":app") != null) dependencies { classpath("com.android.tools.build:gradle:8.7.3") }
}

plugins {
    kotlin("jvm") version "2.1.20" apply false
    kotlin("plugin.compose") version "2.1.20" apply false
    // Wersja na Windowsa (moduł desktop).
    id("org.jetbrains.compose") version "1.7.3" apply false
}

// Moduły core są czystym Kotlinem/JVM; używa ich aplikacja na Androida (moduł app).
configure(subprojects.filter { it.name != "app" }) {
    repositories { maven("https://repo1.maven.org/maven2/"); mavenCentral() }

    apply(plugin = "org.jetbrains.kotlin.jvm")

    extensions.configure<org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension> {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
            // Lambdy jako zwykłe klasy (nie ukryte klasy invokedynamic), żeby zapis gry (Kryo) mógł zapisać
            // obiekty trzymające funkcje, np. wybór gospodarza meczu pucharowego.
            freeCompilerArgs.addAll("-Xlambdas=class", "-Xsam-conversions=class")
        }
    }
    extensions.configure<JavaPluginExtension> {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    dependencies {
        "testImplementation"(kotlin("test"))
    }

    tasks.withType<Test>().configureEach { useJUnitPlatform() }
}
