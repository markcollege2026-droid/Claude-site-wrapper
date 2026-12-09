// Root build file. AGP 9.5 enables built-in Kotlin by default; aligning KGP on the buildscript
// classpath selects the current stable Kotlin compiler compatible with Gradle 9.9 (see
// https://developer.android.com/build/migrate-to-built-in-kotlin#kgp-version).
// Gradle compiles `buildscript {}` in Stage 1 BEFORE top-level script vals or type-safe `libs`
// accessors exist, so resolve the single-source TOML version locally inside `buildscript {}`.
buildscript {
    val kgpVersion: String = Regex("""(?m)^kotlin\s*=\s*"([^"]+)"""")
        .find(project.rootDir.resolve("gradle/libs.versions.toml").readText())
        ?.groupValues?.get(1)
        ?.takeIf { it.isNotBlank() }
        ?: error("Missing `kotlin` version in gradle/libs.versions.toml")

    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        mavenCentral()
        gradlePluginPortal()
    }
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:$kgpVersion")
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
}
