pluginManagement {
    repositories {
        google()
        maven("https://repo1.maven.org/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}

rootProject.name = "eurofootball-manager"

include(
    "core-model",
    "core-gen",
    "core-sim",
    "core-season",
    "balance-harness",
    "desktop",
)

// Aplikacja na Androida wymaga Android SDK: w Android Studio ścieżka jest w local.properties (sdk.dir),
// w CI w zmiennej ANDROID_HOME. Bez SDK budują się i testują same moduły core.
val sdkDir: String? = run {
    val props = java.util.Properties()
    val local = file("local.properties")
    if (local.exists()) local.inputStream().use { props.load(it) }
    props.getProperty("sdk.dir") ?: System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT")
}
if (!sdkDir.isNullOrBlank() && file(sdkDir).isDirectory) include("app")
