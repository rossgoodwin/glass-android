plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.rossgoodwin.glass"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "com.rossgoodwin.glass"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    buildFeatures { compose = true; buildConfig = true }

    // Signing comes from the environment and nowhere else: no key is in this repo. With GLASS_KEYSTORE unset, Release
    // builds unsigned and Beta takes the debug key, so it still installs on an emulator.
    val keystore: String? = System.getenv("GLASS_KEYSTORE")
    signingConfigs {
        if (keystore != null) create("upload") {
            storeFile = file(keystore)
            storePassword = System.getenv("GLASS_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("GLASS_KEY_ALIAS")
            keyPassword = System.getenv("GLASS_KEY_PASSWORD")
        }
    }

    // Debug for the emulator. Beta: a release build with the tuning panel, for Play's test tracks. Release: for
    // production, with no tuning panel (TuningBuildTest holds it).
    //   TUNING  the tuning panel is in the build: Debug and Beta, never Release.
    //   BETA    this is the Beta build: what only a tester's build does, and a Debug build doesn't.
    buildTypes {
        debug {
            buildConfigField("boolean", "TUNING", "true")
            buildConfigField("boolean", "BETA", "false")
        }
        release {
            isMinifyEnabled = false
            isDebuggable = false
            buildConfigField("boolean", "TUNING", "false")
            buildConfigField("boolean", "BETA", "false")
            signingConfig = signingConfigs.findByName("upload")
        }
        create("beta") {
            initWith(getByName("release"))
            isDebuggable = false
            versionNameSuffix = "-beta"
            buildConfigField("boolean", "TUNING", "true")
            buildConfigField("boolean", "BETA", "true")
            signingConfig = signingConfigs.findByName("upload") ?: signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }

    // The tuning panel's code and words (src/tuning) are compiled into Debug and Beta only. Release compiles
    // src/release's empty stand-in, so nothing of the panel is in the production build.
    sourceSets {
        // Files that are the author's alone (a story, a prompt) are not in this repository. Where a checkout has
        // them, under private/ (never committed), the app carries them; where it doesn't, the app does without.
        getByName("main") { assets.directories.add(rootProject.file("private/assets").path) }
        getByName("debug") { kotlin.directories.add("src/tuning/java"); res.directories.add("src/tuning/res") }
        getByName("beta") { kotlin.directories.add("src/tuning/java"); res.directories.add("src/tuning/res") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

// The tests' stand-in for Android (Robolectric's copies of Android 14 and 15) is fetched by Gradle with everything else and
// handed to the tests, which then fetch nothing themselves: their own fetch failed on the build machine.
// One configuration a version: asked for together, Gradle would keep only the newer.
val robolectricAndroid14 by configurations.creating
val robolectricAndroid15 by configurations.creating
val robolectricJars = layout.buildDirectory.dir("robolectric-android")
val fetchRobolectricAndroid by tasks.registering(Copy::class) { from(robolectricAndroid14, robolectricAndroid15); into(robolectricJars) }
tasks.withType<Test>().configureEach {
    dependsOn(fetchRobolectricAndroid)
    testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
    systemProperty("robolectric.offline", "true")
    systemProperty("robolectric.dependency.dir", robolectricJars.get().asFile.path)
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":core"))
    // The sky: Astronomy Engine's Kotlin edition, the library the glass has always used.
    implementation("io.github.cosinekitty:astronomy:2.1.19")
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.window:window:1.5.1")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("com.android.billingclient:billing-ktx:9.1.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    robolectricAndroid14("org.robolectric:android-all-instrumented:14-robolectric-10818077-i7") { isTransitive = false }
    robolectricAndroid15("org.robolectric:android-all-instrumented:15-robolectric-12650502-i7") { isTransitive = false }
}
