plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

/**
 * Release settings. Nothing secret lives in the repo:
 *  - application id and version come from gradle.properties (`sparklab.*`),
 *    and CI can override them with -P (e.g. -Psparklab.versionCode=42);
 *  - the upload key comes from environment variables or from properties in
 *    your user-level ~/.gradle/gradle.properties (see RELEASE.md):
 *    SPARKLAB_UPLOAD_STORE_FILE, SPARKLAB_UPLOAD_STORE_PASSWORD,
 *    SPARKLAB_UPLOAD_KEY_ALIAS, SPARKLAB_UPLOAD_KEY_PASSWORD.
 * Without a key, release builds are left unsigned (fine for CI checks; Play
 * needs a signed bundle).
 */
fun releaseSetting(name: String): String? =
    System.getenv(name)?.takeIf { it.isNotBlank() } ?: providers.gradleProperty(name).orNull?.takeIf { it.isNotBlank() }

val uploadStoreFile = releaseSetting("SPARKLAB_UPLOAD_STORE_FILE")

android {
    namespace = "com.sparklab.app"
    compileSdk {
        version = release(libs.versions.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
        }
    }

    defaultConfig {
        // Confirm the final id before the first Play upload: it can never change afterwards.
        applicationId = providers.gradleProperty("sparklab.applicationId").get()
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = providers.gradleProperty("sparklab.versionCode").get().toInt()
        versionName = providers.gradleProperty("sparklab.versionName").get()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (uploadStoreFile != null) {
            create("upload") {
                storeFile = file(uploadStoreFile)
                storePassword = releaseSetting("SPARKLAB_UPLOAD_STORE_PASSWORD")
                keyAlias = releaseSetting("SPARKLAB_UPLOAD_KEY_ALIAS")
                keyPassword = releaseSetting("SPARKLAB_UPLOAD_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("upload")
                // Local check of the shrunk build on a device: -Psparklab.signReleaseWithDebugKey=true.
                ?: if (providers.gradleProperty("sparklab.signReleaseWithDebugKey").orNull == "true") signingConfigs.getByName("debug") else null
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
    androidResources {
        // Only the shipped languages (sparklab.shippedLocales); i18next "sr-Latn" is Android's "b+sr+Latn".
        localeFilters += providers.gradleProperty("sparklab.shippedLocales").get().split(",").map { it.trim() }.filter { it.isNotEmpty() }
            .map { tag -> if ('-' in tag) "b+" + tag.replace('-', '+') else tag }
    }
}

dependencies {
    implementation(project(":core-ui"))
    implementation(project(":content"))
    implementation(project(":data"))
    implementation(project(":feature-game"))
    implementation(project(":feature-progress"))
    implementation(project(":feature-periodic"))
    implementation(project(":feature-parent"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)

    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
}
