import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("org.jetbrains.kotlin.jvm")
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(17)
}

val desktopVersion = "2.0.0"

val gitCommitHash: String = System.getenv("GITHUB_SHA")?.take(7)
    ?: runCatching {
        providers.exec {
            commandLine("git", "rev-parse", "--short=7", "HEAD")
        }.standardOutput.asText.get().trim()
    }.getOrDefault("nogit")

val generateBuildInfo by tasks.registering {
    val outputDir = layout.buildDirectory.dir("generated/buildInfo/kotlin")
    inputs.property("version", desktopVersion)
    inputs.property("commit", gitCommitHash)
    outputs.dir(outputDir)
    doLast {
        val dir = outputDir.get().dir("com/bobbyesp/desktop").asFile
        dir.mkdirs()
        dir.resolve("BuildInfo.kt").writeText(
            """
            package com.bobbyesp.desktop

            object BuildInfo {
                const val VERSION = "$desktopVersion"
                const val COMMIT = "$gitCommitHash"
                const val VERSION_NAME = "$desktopVersion-$gitCommitHash"
            }
            """.trimIndent() + "\n"
        )
    }
}

kotlin.sourceSets.getByName("main").kotlin.srcDir(generateBuildInfo)

dependencies {
    implementation(project(":core"))

    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(compose.components.resources)
    implementation(libs.coil3.compose)
    implementation(libs.coil3.network.okhttp)

    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.jaudiotagger)
    implementation(libs.sqlite.jdbc)
    implementation(libs.dbus.java.core)
    implementation(libs.dbus.java.unixsocket)
}

compose.resources {
    packageOfResClass = "com.bobbyesp.spowlo.resources"
    customDirectory(
        sourceSetName = "main",
        directoryProvider = provider { layout.projectDirectory.dir("../shared-res") },
    )
}

compose.desktop {
    application {
        mainClass = "com.bobbyesp.desktop.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Deb)
            packageName = "Spowlo"
            packageVersion = desktopVersion
            modules("java.sql", "jdk.security.auth")
        }
    }
}
