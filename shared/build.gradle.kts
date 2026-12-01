import dev.nyawit.gradle.NyawitBuildConfigExtension

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.ksp)
    alias(libs.plugins.androidx.room)
    id("dev.nyawit.buildconfig")
}

val config = extensions.getByType<NyawitBuildConfigExtension>()
val buildConfigDir = config.outputDirectory
val generatedCatalogDir = layout.buildDirectory.dir("generated/catalogConfig")

val generateBundledCatalog by tasks.registering {
    val inputFile = rootProject.file("catalog.json")
    val outDir = generatedCatalogDir
    inputs.file(inputFile)
    outputs.dir(outDir)
    doLast {
        val raw = if (inputFile.exists()) inputFile.readText(Charsets.UTF_8) else "{}"
        val target = outDir.get().file("dev/nyawit/launcher/BundledCatalog.kt").asFile
        target.parentFile.mkdirs()
        target.writeText(
            buildString {
                appendLine("package dev.nyawit.launcher")
                appendLine()
                appendLine("internal object BundledCatalog {")
                appendLine("    val JSON: String = \"\"\"")
                appendLine(raw.replace("\"\"\"", "\\\"\\\"\\\""))
                appendLine("    \"\"\".trimIndent()")
                appendLine("}")
            },
            Charsets.UTF_8,
        )
    }
}

kotlin {
    android {
        namespace = "${config.appId.get()}.shared"
        compileSdk {
            version = release(config.androidCompileSdk.get()) {
                minorApiLevel = config.androidCompileSdkMinor.get()
            }
        }
        minSdk = config.androidMinSdk.get()
        androidResources.enable = true
    }
    jvm("desktop")
    jvmToolchain(config.jvmToolchain.get())

    sourceSets {
        getByName("commonMain") {
            // BuildConfig & BundledCatalog hasil generasi ikut terkompilasi di semua platform.
            kotlin.srcDir(buildConfigDir)
            kotlin.srcDir(generatedCatalogDir)
            dependencies {
                api(project(":core:ui"))
                implementation(libs.runtime)
                implementation(libs.foundation)
                implementation(libs.material3)
                implementation(compose.materialIconsExtended)
                implementation(libs.ui)
                implementation(libs.ktor.client.core)
                implementation(libs.ktor.client.content.negotiation)
                implementation(libs.ktor.serialization.json)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.compose.resources)
                implementation(libs.androidx.room.runtime)
                implementation(libs.androidx.sqlite.bundled)
            }
        }
        getByName("androidMain") {
            dependencies {
                implementation(libs.ktor.client.okhttp)
                implementation(libs.core.ktx)
                implementation(libs.activity.compose)
            }
        }
        getByName("desktopMain") {
            dependencies {
                implementation(libs.ktor.client.okhttp)
            }
        }
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    add("kspAndroid", libs.androidx.room.compiler)
    add("kspDesktop", libs.androidx.room.compiler)
}

tasks.configureEach {
    if (name.startsWith("ksp") || (name.startsWith("compile") && (name.contains("Kotlin") || name.endsWith("Main")))) {
        dependsOn(tasks.named("generateNyawitBuildConfig"))
        dependsOn(generateBundledCatalog)
    }
}
