import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Pure Kotlin/JVM: no Android dependencies, so the chemistry engine and
// content validation run as plain JUnit tests (and could later become a
// Kotlin Multiplatform module shared with the web).
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        optIn.add("kotlinx.serialization.ExperimentalSerializationApi")
    }
}

dependencies {
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.kotlin.test)
    testImplementation(libs.junit)
}

// Content tests read the real web JSON so Android notices immediately when
// web content changes shape.
val webAppDir = rootProject.file(providers.gradleProperty("sparklab.webAppDir").get())
tasks.test {
    systemProperty("sparklab.webDataDir", webAppDir.resolve("public/data").absolutePath)
    inputs.dir(webAppDir.resolve("public/data")).withPropertyName("webData")
    inputs.dir(webAppDir.resolve("public/locales")).withPropertyName("webLocales")
    // Golden fixtures shared with the web's Vitest suite (GoldenFixturesTest).
    systemProperty("sparklab.goldenFixturesDir", webAppDir.resolve("tests/fixtures/engine").absolutePath)
    inputs.dir(webAppDir.resolve("tests/fixtures/engine")).withPropertyName("goldenFixtures")
    // Molecule3DTest compares the 3D presets with the web viewer's table.
    inputs.file(webAppDir.resolve("src/components/Molecule3DCanvas.tsx")).withPropertyName("web3dPresets")
}
