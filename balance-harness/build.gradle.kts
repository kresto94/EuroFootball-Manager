plugins {
    application
}

dependencies {
    "implementation"(project(":core-model"))
    "implementation"(project(":core-gen"))
    "implementation"(project(":core-sim"))
    "implementation"(project(":core-season"))
}

application {
    mainClass.set("efm.harness.MainKt")
}

tasks.named<JavaExec>("run") {
    jvmArgs("-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8")
}
