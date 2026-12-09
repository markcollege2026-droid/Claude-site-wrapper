// Shared GitHub Actions egress IPs intermittently receive HTTP 429 from repo.maven.apache.org
// (run 48192557695, 27 JAR GETs). Google's GCS bucket below is an official byte-identical mirror
// of Maven Central over HTTPS; mavenCentral() remains configured as fallback.
pluginManagement {
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        mavenCentral()
    }
}

rootProject.name = "ClaudeWebViewWrapper"
include(":app")
