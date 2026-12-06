// Root build file. Plugins are declared here (apply false) so every module
// resolves the same versions from gradle/libs.versions.toml.
//
// AGP 9 has built-in Kotlin support for Android modules, so there is no
// `org.jetbrains.kotlin.android` plugin. Declaring the Kotlin Compose /
// serialization plugins here puts the catalog's Kotlin Gradle Plugin on the
// build classpath, which AGP's built-in Kotlin then uses.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.room) apply false
}
