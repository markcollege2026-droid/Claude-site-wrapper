plugins {
    alias(libs.plugins.android.application)
}

fun setting(key: String, envKey: String = key): String? =
    providers.gradleProperty(key).orNull?.takeIf { it.isNotBlank() }
        ?: providers.environmentVariable(envKey).orNull?.takeIf { it.isNotBlank() }

val appId = setting("APP_ID") ?: "app.claudewrapper.locked"
val appNamespace = setting("APP_NAMESPACE") ?: "app.claudewrapper.locked"
val debugSuffix = providers.gradleProperty("DEBUG_APP_ID_SUFFIX").orNull ?: ".debug"
val versionCodeValue = (setting("APP_VERSION_CODE") ?: "1").toInt()
val versionNameValue = setting("APP_VERSION_NAME") ?: "1.0.0"

// Release signing is configured ONLY from external secrets/environment. There is no fallback
// keystore or password anywhere in this repository. When secrets are absent, `assembleRelease`
// still compiles and packages an *unsigned* APK; CI uploads signed release APKs only when all
// signing secrets are present.
val signingFilePath = setting("SIGNING_KEYSTORE_PATH")
val signingStorePassword = setting("SIGNING_STORE_PASSWORD")
val signingKeyAlias = setting("SIGNING_KEY_ALIAS")
val signingKeyPassword = setting("SIGNING_KEY_PASSWORD")
val hasCompleteSigningConfig = listOf(
    signingFilePath, signingStorePassword, signingKeyAlias, signingKeyPassword,
).all { !it.isNullOrBlank() }

android {
    namespace = appNamespace
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = appId
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = versionCodeValue
        versionName = versionNameValue
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Mirror resolved identity into BuildConfig for diagnostics (never secrets).
        buildConfigField("String", "BASE_APPLICATION_ID", "\"$appId\"")
    }

    signingConfigs {
        if (hasCompleteSigningConfig) {
            create("release") {
                storeFile = file(signingFilePath!!)
                storePassword = signingStorePassword
                keyAlias = signingKeyAlias
                keyPassword = signingKeyPassword
                storeType = setting("SIGNING_STORE_TYPE") ?: "PKCS12"
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = debugSuffix
            isMinifyEnabled = false
        }
        release {
            // Kept readable/auditable for a small wrapper; no security claim rests on obfuscation.
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasCompleteSigningConfig) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
        checkDependencies = false
        // Target/compile SDK 36 is an explicit project gate (CI apk_inspect asserts targetSdk 36);
        // androidx.core 1.19+ requires compileSdk 37 (see docs/blockers.md). All other checks stay on.
        disable += setOf("OldTargetApi", "GradleDependency")
        // AGP 9 always emits HTML/XML/TXT lint reports; htmlReport/xmlReport/textReport are deprecated.
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.browser)

    testImplementation(libs.junit)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
}
