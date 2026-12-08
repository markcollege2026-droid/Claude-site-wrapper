// Root build file. AGP 9.5 enables built-in Kotlin by default; aligning KGP on the buildscript
// classpath selects the current stable Kotlin compiler compatible with Gradle 9.9 (see
// https://developer.android.com/build/migrate-to-built-in-kotlin#kgp-version).
buildscript {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    dependencies {
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
}
