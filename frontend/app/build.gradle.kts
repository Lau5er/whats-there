plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.androidx.room)
    // Collects the licenses of all dependencies at build time for the About page.
    alias(libs.plugins.aboutlibraries)

    id("org.openapi.generator") version "7.26.0"
}

// Exported Room schemas: the base for migration tests, so app updates keep unsynced local changes.
room {
    schemaDirectory("$projectDir/schemas")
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
        version = release(37)
    }

    defaultConfig {
        applicationId = "de.lau5er.whatsthere"
        minSdk = 31
        targetSdk = 37
        // Set by the release workflow from the git tag (v1.2.0 -> 1.2.0) and its run number.
        versionCode = providers.gradleProperty("appVersionCode").orNull?.toInt() ?: 1
        // Releases pass the tag; local builds show where they come from, e.g. "dev-1.0.0-3-gc8216d7" or "dev-c8216d7".
        versionName = providers.gradleProperty("appVersionName").orNull ?: "dev-$gitDescribe"
        // GitHub repository whose releases the opt-in update check looks at; forks set their own.
        val updateRepo = providers.gradleProperty("updateRepo").orNull ?: "Lau5er/whats-there"
        buildConfigField("String", "UPDATE_REPO", "\"$updateRepo\"")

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
        buildConfig = true
    }

}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.mlkit.barcode.scanning)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.aboutlibraries.compose.m3)
    implementation(libs.retrofit)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.jakewharton.retrofit.kotlinx.serialization.converter)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.volley)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.maplibre.android)
    implementation(libs.zxing.core) // QR codes for invite links
    ksp(libs.androidx.room.compiler)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.room.testing)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.logging.interceptor)
    implementation(libs.converter.scalars)
    implementation(libs.converter.kotlinx.serialization)
}


val generatedCodeDir = layout.buildDirectory.dir("generated/openapi").get().asFile.path

openApiGenerate {
    generatorName.set("kotlin")
    inputSpec.set(rootProject.file("../backend/WhatsThere.Api/openapi.yaml").absolutePath)
    outputDir.set(generatedCodeDir)
    packageName.set("de.lau5er.whatsthere.network")
    apiPackage.set("de.lau5er.whatsthere.network.api")
    modelPackage.set("de.lau5er.whatsthere.network.model")
    configOptions.set(
        mapOf(
            "library" to "jvm-retrofit2",
            "dateLibrary" to "java8",
            "serializationLibrary" to "kotlinx_serialization",
            "useCoroutines" to "true"
        )
    )
}

android {
    sourceSets {
        named("main") {
            kotlin.directories.add("$generatedCodeDir/src/main/kotlin")
        }
    }
}

// 4. DER ENTSCHEIDENDE SCHRITT: Vor jedem Compile ausführen!
tasks.named("preBuild") {
    dependsOn("openApiGenerate")
}
