// Root build file for the claude.ai WebView wrapper.
//
// There is deliberately no build logic beyond the Android Gradle Plugin: the security behaviour of
// this app is meant to be readable, and third-party build plugins are extra code in the trust path.
plugins {
    alias(libs.plugins.android.application) apply false
}

tasks.register<Delete>("clean") {
    delete(layout.buildDirectory)
}
