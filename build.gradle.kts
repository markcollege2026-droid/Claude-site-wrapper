// Root build file. AGP 9.5 enables built-in Kotlin by default; aligning KGP on the buildscript
// classpath selects the current stable Kotlin compiler compatible with Gradle 9.9 (see
// https://developer.android.com/build/migrate-to-built-in-kotlin#kgp-version).
// Type-safe `libs` accessors are NOT in scope inside `buildscript {}`; read the single source of
// truth in gradle/libs.versions.toml instead.
val kgpVersion: String = Regex("""(?m)^kotlin\s*=\s*"([^"]+)"""")
    .find(rootDir.resolve("gradle/libs.versions.toml").readText())
    ?.groupValues?.get(1)
    ?.takeIf { it.isNotBlank() }
    ?: error("Missing `kotlin` version in gradle/libs.versions.toml")

buildscript {
    repositories {
        google()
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
