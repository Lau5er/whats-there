plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val gitDescribe: String = runCatching {
    providers.exec {
        commandLine("git", "describe", "--tags", "--always", "--dirty")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim()
}.getOrNull()?.takeIf { it.isNotEmpty() } ?: "unknown"

android {
    namespace = "de.lau5er.whatsthere"
    compileSdk {
        // 37.1: needed by Compose 1.13 (from Compose Multiplatform); targetSdk stays 37.
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "de.lau5er.whatsthere"
        minSdk = 31
        targetSdk = 37
        // Set by the release workflow from the git tag (v1.2.0 -> 1.2.0) and its run number.
        versionCode = providers.gradleProperty("appVersionCode").orNull?.toInt() ?: 1
        // Releases pass the tag; local builds show where they come from, e.g. "dev-1.0.0-3-gc8216d7" or "dev-c8216d7".
        versionName = providers.gradleProperty("appVersionName").orNull ?: "dev-$gitDescribe"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Release signing comes from the environment (CI secrets or a local shell), never from the repo.
    // Without WHATSTHERE_KEYSTORE the release APK is built unsigned.
    val keystore = providers.environmentVariable("WHATSTHERE_KEYSTORE").orNull
    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = file(keystore)
                storePassword = providers.environmentVariable("WHATSTHERE_KEYSTORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("WHATSTHERE_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("WHATSTHERE_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        release {
            if (keystore != null) signingConfig = signingConfigs.getByName("release")
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    // One APK per CPU architecture (most of the size is MapLibre's native code), plus a universal one.
    // Phones need arm64-v8a; x86_64 is for emulators and Chromebooks.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }

    buildFeatures {
        compose = true
    }

}

dependencies {
    implementation(project(":shared"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
