import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

val repoRoot: File = rootProject.projectDir.parentFile
val rustProfile = "mobile"
val debugJniLibsDir = layout.buildDirectory.dir("generated/jniLibsDebug")
val releaseJniLibsDir = layout.buildDirectory.dir("generated/jniLibsRelease")
val bindingsDir = layout.buildDirectory.dir("generated/uniffi")

fun registerRustAndroid(
    name: String,
    out: Provider<Directory>,
    features: List<String>,
) = tasks.register<Exec>(name) {
    group = "rust"
    description = "Builds verso-mobile with cargo-ndk for arm64-v8a and x86_64"
    workingDir = repoRoot
    inputs.dir(repoRoot.resolve("crates"))
    inputs.file(repoRoot.resolve("Cargo.toml"))
    inputs.file(repoRoot.resolve("Cargo.lock"))
    inputs.file(repoRoot.resolve(".cargo/config.toml"))
    outputs.dir(out)
    outputs.upToDateWhen { false }
    val args = mutableListOf(
        "cargo", "ndk",
        "-t", "arm64-v8a",
        "-t", "x86_64",
        "-o", out.get().asFile.absolutePath,
        "build",
        "-p", "verso-mobile",
        "--lib",
        "--profile", rustProfile,
    )
    if (features.isNotEmpty()) {
        args += "--features"
        args += features.joinToString(",")
    }
    commandLine(args)
}

val buildRustAndroidDebug = registerRustAndroid(
    "buildRustAndroidDebug", debugJniLibsDir, listOf("fixture-locale"),
)
val buildRustAndroidRelease = registerRustAndroid(
    "buildRustAndroidRelease", releaseJniLibsDir, emptyList(),
)

val generateUniffiBindings = tasks.register<Exec>("generateUniffiBindings") {
    group = "rust"
    description = "Generates Kotlin bindings for verso-mobile with UniFFI"
    workingDir = repoRoot
    inputs.dir(repoRoot.resolve("crates/verso-mobile/src"))
    inputs.file(repoRoot.resolve("crates/verso-mobile/Cargo.toml"))
    inputs.file(repoRoot.resolve("crates/verso-mobile/uniffi.toml"))
    inputs.file(repoRoot.resolve("Cargo.lock"))
    outputs.dir(bindingsDir)
    doFirst {
        bindingsDir.get().asFile.deleteRecursively()
    }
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
        withHostTestBuilder {}.configure {
            // VersoLog also writes to logcat.
            isReturnDefaultValues = true
        }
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
