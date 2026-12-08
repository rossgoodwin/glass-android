// Plain Kotlin, no Android: the rules, tables and arithmetic, so their tests run anywhere a JVM does.
plugins { id("org.jetbrains.kotlin.jvm") }
kotlin { jvmToolchain(21) }
dependencies {
    testImplementation(kotlin("test"))
    testImplementation("org.json:json:20250517")
}
tasks.test { useJUnitPlatform() }
