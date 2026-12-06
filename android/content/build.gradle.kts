import com.sparklab.build.SyncWebContentTask

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.sparklab.content"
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
}

// The web app's public/ folder is the single source of content. Each variant
// gets a generated assets directory synced from it on every build.
val webAppDir = rootProject.layout.projectDirectory.dir(providers.gradleProperty("sparklab.webAppDir").get())

androidComponents {
    onVariants { variant ->
        val sync = tasks.register<SyncWebContentTask>("sync${variant.name.replaceFirstChar(Char::uppercase)}WebContent") {
            dataDir.set(webAppDir.dir("public/data"))
            elementsDir.set(webAppDir.dir("public/elements"))
            localesDir.set(webAppDir.dir("public/locales"))
            shippedLocales.set(providers.gradleProperty("sparklab.shippedLocales").get().split(",").map { it.trim() }.filter { it.isNotEmpty() })
        }
        variant.sources.assets?.addGeneratedSourceDirectory(sync, SyncWebContentTask::outputDir)
    }
}

dependencies {
    api(project(":engine"))
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
}
