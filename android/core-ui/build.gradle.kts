import com.sparklab.build.GenerateAndroidStringsTask

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.sparklab.core.ui"
    compileSdk {
        version = release(libs.versions.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
        }
    }
    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
}

// UI strings are generated from the web's i18next files so all screens share
// one translation source. Features use com.sparklab.core.ui.R.string.*.
val webAppDir = rootProject.layout.projectDirectory.dir(providers.gradleProperty("sparklab.webAppDir").get())

androidComponents {
    onVariants { variant ->
        val gen = tasks.register<GenerateAndroidStringsTask>("generate${variant.name.replaceFirstChar(Char::uppercase)}AndroidStrings") {
            localesDir.set(webAppDir.dir("public/locales"))
            baseLocale.set("en")
            shippedLocales.set(providers.gradleProperty("sparklab.shippedLocales").get().split(",").map { it.trim() }.filter { it.isNotEmpty() })
        }
        variant.sources.res?.addGeneratedSourceDirectory(gen, GenerateAndroidStringsTask::outputDir)
    }
}

dependencies {
    api(project(":engine"))
    api(platform(libs.androidx.compose.bom))
    api(libs.androidx.compose.ui)
    api(libs.androidx.compose.ui.graphics)
    api(libs.androidx.compose.foundation)
    api(libs.androidx.compose.material3)
    api(libs.androidx.compose.material.icons.extended)
    api(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
}

// Unit tests read the web's badges.json to check icon coverage.
tasks.withType<Test>().configureEach {
    systemProperty("sparklab.webDataDir", webAppDir.dir("public/data").asFile.absolutePath)
}
