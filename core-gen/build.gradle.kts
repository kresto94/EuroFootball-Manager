dependencies {
    "implementation"(project(":core-model"))
    // Tylko parser JSON (bez pluginu serializacji): pliki danych w resources/data są edytowalne przez gracza.
    "implementation"("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
}
