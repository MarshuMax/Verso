import java.util.zip.ZipFile
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

val sharedJniLibs = project(":shared").layout.buildDirectory.dir("generated/jniLibs")
val repoRoot: File = rootProject.projectDir.parentFile
val engineAssetsDir = layout.buildDirectory.dir("generated/engineAssets")
val appVersion = Regex("(?m)^version\\s*=\\s*\"([^\"]+)\"")
    .find(repoRoot.resolve("Cargo.toml").readText())?.groupValues?.get(1) ?: "0"

val stageEngineAssets = tasks.register<Sync>("stageEngineAssets") {
    group = "build"
    description = "Stages crengine's CSS and hyphenation patterns and Verso's book fonts as APK assets"
    from(repoRoot.resolve("third_party/crengine/cr3gui/data")) {
        include("epub.css", "html5.css", "fb2.css", "hyph/**")
        into("engine/cre")
    }
    from(repoRoot.resolve("assets/fonts")) {
        include("Literata-*.ttf")
        into("engine/fonts")
    }
    from(repoRoot.resolve("assets/fonts/Literata-LICENSE.txt")) {
        into("licenses")
    }
    into(engineAssetsDir)
}

android {
    namespace = "app.versoreader"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "app.versoreader"
        versionName = appVersion
        minSdk = 26
        targetSdk = 37
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

androidComponents {
    onVariants { variant ->
        variant.sources.jniLibs?.addStaticSourceDirectory(sharedJniLibs.get().asFile.absolutePath)
        variant.sources.assets?.addStaticSourceDirectory(engineAssetsDir.get().asFile.absolutePath)
    }
}

tasks.matching { it.name.startsWith("merge") && it.name.endsWith("Assets") }.configureEach {
    dependsOn(stageEngineAssets)
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_11)
    }
}

tasks.named("preBuild") {
    dependsOn(":shared:buildRustAndroid", stageEngineAssets)
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.androidx.activity.compose)
    debugImplementation(libs.compose.material3)
    debugImplementation(libs.compose.foundation)
    implementation(libs.lifecycle.process)
    testImplementation(libs.junit)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
}

tasks.register("verifyReleaseHygiene") {
    group = "verification"
    description = "Verifies that the release APK contains no debug scenario controls or sample fixtures"
    dependsOn("assembleRelease")
    doLast {
        val apkDir = layout.buildDirectory.dir("outputs/apk/release").get().asFile
        val apk = apkDir.listFiles()?.firstOrNull { it.extension == "apk" }
            ?: error("no release APK found in $apkDir")
        val forbiddenDexTokens = listOf(
            "DebugScenario",
            "GalleryActivity",
            "DebugScenarioSeeder",
            "verso.debug.scenario",
            "debug-fixtures",
        )
        ZipFile(apk).use { zip ->
            val entries = zip.entries().asSequence().toList()
            val fixtureAssets = entries.map { it.name }.filter { it.startsWith("assets/debug-fixtures/") }
            if (fixtureAssets.isNotEmpty()) {
                error("release APK must not contain debug fixtures: $fixtureAssets")
            }
            for (entry in entries.filter { it.name.endsWith(".dex") }) {
                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                val text = String(bytes, Charsets.ISO_8859_1)
                for (token in forbiddenDexTokens) {
                    if (text.contains(token)) {
                        error("release APK DEX ${entry.name} must not contain '$token'")
                    }
                }
            }
        }
    }
}
