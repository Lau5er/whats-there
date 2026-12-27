import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Everything the Android app and the web app share: screens, view models, the offline database and sync.
// Android-only parts (camera scanner, map, WorkManager, notifications, updates) live in androidMain,
// their web counterparts in wasmJsMain.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room3)
    // Collects the licenses of all dependencies at build time for the About page.
    alias(libs.plugins.aboutlibraries.kmp)
    id("org.openapi.generator") version "7.28.0"
    // Static analysis (rules in detekt.yml); CI fails on any finding.
    id("dev.detekt") version "2.0.0-alpha.8"
}

val generatedApiDir = layout.buildDirectory.dir("generated/openapi")
val generatedBuildInfoDir = layout.buildDirectory.dir("generated/buildinfo")

val gitDescribe: String = runCatching {
    providers.exec {
        commandLine("git", "describe", "--tags", "--always", "--dirty")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim()
}.getOrNull()?.takeIf { it.isNotEmpty() } ?: "unknown"

// Releases pass the tag; local builds show where they come from, e.g. "dev-1.0.0-3-gc8216d7".
val appVersionName = providers.gradleProperty("appVersionName").orNull ?: "dev-$gitDescribe"
// GitHub repository whose releases the opt-in update check looks at; forks set their own.
val updateRepo = providers.gradleProperty("updateRepo").orNull ?: "Lau5er/whats-there"

val generateBuildInfo = tasks.register("generateBuildInfo") {
    val out = generatedBuildInfoDir
    val version = appVersionName
    val repo = updateRepo
    inputs.property("version", version)
    inputs.property("repo", repo)
    outputs.dir(out)
    doLast {
        val file = out.get().file("de/lau5er/whatsthere/AppBuild.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            "package de.lau5er.whatsthere\n\n" +
                "object AppBuild {\n" +
                "    const val VERSION_NAME = \"$version\"\n" +
                "    const val UPDATE_REPO = \"$repo\"\n" +
                "}\n"
        )
    }
}

kotlin {
    android {
        namespace = "de.lau5er.whatsthere.shared"
        compileSdk { version = release(37) { minorApiLevel = 1 } }
        minSdk = 31
        compilerOptions { jvmTarget = JvmTarget.JVM_11 }
        androidResources { enable = true }
        withHostTest {}
        withDeviceTest { instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" }
    }

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        // The browser glue (JS modules, DOM) is what the web target is for.
        compilerOptions { optIn.add("kotlin.js.ExperimentalWasmJsInterop") }
        outputModuleName = "whatsthere"
        browser {
            commonWebpackConfig { outputFileName = "whatsthere.js" }
        }
        binaries.executable()
    }

    compilerOptions {
        optIn.addAll("kotlin.uuid.ExperimentalUuidApi", "kotlin.time.ExperimentalTime", "kotlin.concurrent.atomics.ExperimentalAtomicApi")
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    sourceSets {
        commonMain {
            // Through the task, so everything that reads these sources (compile, KSP, R8 profiles) runs it first.
            kotlin.srcDir(tasks.named("openApiGenerate").map { generatedApiDir.get().dir("src/commonMain/kotlin") })
            kotlin.srcDir(generateBuildInfo)
            dependencies {
                implementation(libs.jb.compose.material3)
                implementation(libs.jb.compose.icons.extended)
                implementation(libs.jb.compose.resources)
                implementation(libs.jb.compose.ui.tooling.preview)
                implementation(libs.jb.navigation.compose)
                implementation(libs.jb.lifecycle.viewmodel.compose)
                implementation(libs.jb.lifecycle.runtime.compose)
                implementation(libs.room3.runtime)
                implementation(libs.ktor.client.core)
                implementation(libs.ktor.client.auth)
                implementation(libs.ktor.client.content.negotiation)
                implementation(libs.ktor.serialization.kotlinx.json)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.kotlinx.datetime)
                implementation(libs.coil.compose)
                implementation(libs.coil.network.ktor)
                implementation(libs.aboutlibraries.compose.m3)
                implementation(libs.qrose) // QR codes for invite links
            }
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.core.ktx)
            implementation(libs.sqlite.framework)
            implementation(libs.ktor.client.okhttp)
            implementation(libs.okhttp)
            implementation(libs.mlkit.barcode.scanning)
            implementation(libs.androidx.camera.core)
            implementation(libs.androidx.camera.camera2)
            implementation(libs.androidx.camera.lifecycle)
            implementation(libs.androidx.camera.view)
            implementation(libs.androidx.work.runtime.ktx)
            implementation(libs.maplibre.android)
        }
        wasmJsMain.dependencies {
            implementation(libs.sqlite.web)
            implementation(libs.ktor.client.js)
            implementation(libs.kotlinx.browser)
            // SQLite in a web worker (stored in the browser's private file system) and barcode detection.
            npm("@whatsthere/web", file("web"))
        }
        getByName("androidHostTest").dependencies {
            implementation(libs.junit)
            implementation(libs.ktor.client.mock)
        }
        getByName("androidDeviceTest").dependencies {
            implementation(libs.androidx.junit)
            implementation(libs.androidx.test.runner)
            implementation(libs.room3.testing)
            implementation(libs.ktor.client.mock)
            implementation(project.dependencies.platform(libs.androidx.compose.bom))
            implementation(libs.androidx.compose.ui.test.junit4)
            implementation(libs.androidx.compose.ui.test.manifest)
        }
    }
}

dependencies {
    add("kspAndroid", libs.room3.compiler)
    add("kspWasmJs", libs.room3.compiler)
}

// Exported Room schemas: the base for migration tests, so app updates keep unsynced local changes.
room3 {
    schemaDirectory("$projectDir/schemas")
}

compose.resources {
    packageOfResClass = "de.lau5er.whatsthere.resources"
    publicResClass = true
}

// Generated (git-ignored) before the resources are packed; covers the libraries of both platforms.
aboutLibraries {
    export {
        outputFile = file("src/commonMain/composeResources/files/aboutlibraries.json")
        prettyPrint = false
    }
}
tasks.matching { it.name.endsWith("ResourcesForCommonMain") || it.name == "generateComposeResClass" }.configureEach {
    dependsOn("exportLibraryDefinitions")
}

openApiGenerate {
    generatorName.set("kotlin")
    library.set("multiplatform")
    inputSpec.set(rootProject.file("../backend/WhatsThere.Api/openapi.yaml").absolutePath)
    outputDir.set(generatedApiDir.get().asFile.path)
    packageName.set("de.lau5er.whatsthere.network")
    apiPackage.set("de.lau5er.whatsthere.network.api")
    modelPackage.set("de.lau5er.whatsthere.network.model")
    configOptions.set(mapOf("dateLibrary" to "kotlinx-datetime"))
}

// AGP looks for baseline profiles next to every source folder, including the generated one.
tasks.matching { it.name.endsWith("ArtProfile") }.configureEach {
    dependsOn("openApiGenerate")
}

// Yarn copies the local npm package (web/) only once; keep its files current for every web build.
val syncWebHelpers = tasks.register<Copy>("syncWebHelpers") {
    from("web") { include("*.js", "package.json") }
    into(rootProject.layout.buildDirectory.dir("wasm/node_modules/@whatsthere/web"))
    mustRunAfter(":kotlinWasmNpmInstall")
}
tasks.matching { it.name.startsWith("wasmJsBrowser") && it.name.endsWith("Webpack") }.configureEach {
    dependsOn(syncWebHelpers)
}

detekt {
    buildUponDefaultConfig = true
    source.setFrom("src/commonMain/kotlin", "src/androidMain/kotlin", "src/wasmJsMain/kotlin")
    config.setFrom("detekt.yml")
}
