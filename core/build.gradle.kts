// Plain Kotlin, no Android: the rules, tables and arithmetic, so their tests run anywhere a JVM does.
plugins { id("org.jetbrains.kotlin.jvm") }
kotlin { jvmToolchain(21) }
dependencies {
    // The flight asks where the planets are around the Sun: the same library the app's sky already uses.
    implementation("io.github.cosinekitty:astronomy:2.1.19")
    testImplementation(kotlin("test"))
    testImplementation("org.json:json:20250517")
}
tasks.test { useJUnitPlatform() }
// Answers recorded from files that are the author's alone live outside this repository; a test that needs one skips
// where private/ is absent.
sourceSets { test { resources.srcDir(rootProject.file("private/test-resources")) } }
