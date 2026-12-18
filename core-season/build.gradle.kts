// Sezon: terminarze, kalendarz, tabele, szybki model meczu, awanse i spadki, symulacja tygodnia.
dependencies {
    "implementation"(project(":core-model"))
    "implementation"(project(":core-sim"))
    "implementation"(project(":core-gen"))
    // Zapis gry: cały graf obiektów (świat, sezony, puchary, kariera) bez ręcznego mapowania.
    "implementation"("com.esotericsoftware:kryo:5.6.2")
}
