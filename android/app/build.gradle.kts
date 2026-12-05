plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// The app shares the repo's version: release-please owns the root version.txt (release-type "simple"); never edit
// it by hand.
val appVersion: String = rootProject.file("../version.txt").readText().trim()

// 1.2.3 -> 1002003, so every release has a larger versionCode than the one before (at least 1: 0.0.0 is the
// placeholder before the first release).
val appVersionCode: Int = appVersion.substringBefore('-').split('.').map(String::toInt).let { (major, minor, patch) ->
    major * 1_000_000 + minor * 1_000 + patch
}.coerceAtLeast(1)

// Release signing comes from the environment (CI secrets, or your shell when building a release locally).
val signingStoreFile = providers.environmentVariable("ANDROID_KEYSTORE_FILE")
val signingStorePassword = providers.environmentVariable("ANDROID_KEYSTORE_PASSWORD")
val signingKeyAlias = providers.environmentVariable("ANDROID_KEY_ALIAS")
val signingKeyPassword = providers.environmentVariable("ANDROID_KEY_PASSWORD")

android {
    namespace = "io.github.kelsin.quests"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.kelsin.quests"
        minSdk = 30
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersion
    }

    signingConfigs {
        if (signingStoreFile.isPresent) {
            create("release") {
                storeFile = file(signingStoreFile.get())
                storePassword = signingStorePassword.get()
                keyAlias = signingKeyAlias.get()
                keyPassword = signingKeyPassword.get()
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        warningsAsErrors = false
        abortOnError = true
    }
}

// The rules conformance cases live outside android/, shared with the Python app; tests find them via this property.
val rulesCases: File = rootProject.file("../rules/cases")

tasks.withType<Test>().configureEach {
    systemProperty("rules.cases", rulesCases.absolutePath)
    inputs.dir(rulesCases).withPropertyName("rulesCases").withPathSensitivity(PathSensitivity.RELATIVE)
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.activity.compose)
    implementation(libs.material3)

    testImplementation(libs.junit)
    testImplementation(libs.org.json)
}
