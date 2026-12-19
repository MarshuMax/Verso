import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

val repoRoot: File = rootProject.projectDir.parentFile
val rustProfile = "mobile"
val jniLibsDir = layout.buildDirectory.dir("generated/jniLibs")
val bindingsDir = layout.buildDirectory.dir("generated/uniffi")

val buildRustAndroid = tasks.register<Exec>("buildRustAndroid") {
    group = "rust"
    description = "Builds verso-mobile with cargo-ndk for arm64-v8a and x86_64"
    workingDir = repoRoot
    inputs.dir(repoRoot.resolve("crates"))
    inputs.file(repoRoot.resolve("Cargo.toml"))
    inputs.file(repoRoot.resolve("Cargo.lock"))
    inputs.file(repoRoot.resolve(".cargo/config.toml"))
    outputs.dir(jniLibsDir)
    outputs.upToDateWhen { false }
    commandLine(
        "cargo", "ndk",
        "-t", "arm64-v8a",
        "-t", "x86_64",
        "-o", jniLibsDir.get().asFile.absolutePath,
        "build",
        "-p", "verso-mobile",
        "--lib",
        "--profile", rustProfile,
    )
}

val generateUniffiBindings = tasks.register<Exec>("generateUniffiBindings") {
    group = "rust"
    description = "Generates Kotlin bindings for verso-mobile with UniFFI"
    dependsOn(buildRustAndroid)
    workingDir = repoRoot
    inputs.dir(repoRoot.resolve("crates/verso-mobile/src"))
    inputs.file(repoRoot.resolve("crates/verso-mobile/Cargo.toml"))
    inputs.file(repoRoot.resolve("crates/verso-mobile/uniffi.toml"))
    inputs.file(repoRoot.resolve("Cargo.lock"))
    outputs.dir(bindingsDir)
    commandLine(
        "cargo", "run",
        "-p", "verso-mobile",
        "--features", "uniffi-bindgen",
        "--bin", "uniffi-bindgen",
        "--",
        "generate", "src:verso-mobile",
        "--language", "kotlin",
        "--out-dir", bindingsDir.get().asFile.absolutePath,
        "--no-format",
    )
}

kotlin {
    android {
        namespace = "app.versoreader.shared"
        compileSdk {
            version = release(37) {
                minorApiLevel = 2
            }
        }
        minSdk = 26
        withHostTestBuilder {}.configure {}
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }
    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.ui.backhandler)
            api(libs.kotlinx.coroutines.core)
            implementation(libs.navigation.compose)
            implementation(libs.lifecycle.viewmodel.compose)
            api(libs.coil.compose)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
        androidMain.dependencies {
            implementation(libs.androidx.core)
            implementation("net.java.dev.jna:jna:" + libs.versions.jna.get() + "@aar")
        }
    }
}

androidComponents {
    onVariants { variant ->
        variant.sources.kotlin?.addStaticSourceDirectory(bindingsDir.get().asFile.absolutePath)
    }
}

tasks.matching {
    (it.name.startsWith("compile") && (it.name.contains("Android") || it.name.contains("Kotlin"))) ||
        it.name == "extractAndroidMainAnnotations"
}.configureEach {
    dependsOn(generateUniffiBindings)
}
