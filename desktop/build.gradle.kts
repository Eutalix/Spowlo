import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import java.security.MessageDigest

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
kotlin.sourceSets.getByName("main").kotlin.srcDir("../color/src/main/java")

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
            linux {
                iconFile.set(project.file("src/main/resources/icon.png"))
            }
            modules("java.sql", "jdk.security.auth")
        }
    }
}



val appImageArch: String = when (val arch = System.getProperty("os.arch")) {
    "amd64", "x86_64" -> "x86_64"
    "aarch64", "arm64" -> "aarch64"
    else -> arch
}

val packageAppImage by tasks.registering {
    group = "distribution"
    description = "Packages the desktop app as a single-file AppImage"
    dependsOn("createDistributable")

    val appDir = layout.buildDirectory.dir("compose/binaries/main/app/Spowlo")
    val output = layout.buildDirectory.file(
        "compose/binaries/main/appimage/Spowlo-$desktopVersion-$gitCommitHash-$appImageArch.AppImage"
    )
    inputs.dir(appDir)
    outputs.file(output)

    doLast {
        val checksums = mapOf(
            "x86_64" to "46fdd785094c7f6e545b61afcfb0f3d98d8eab243f644b4b17698c01d06083d1",
            "aarch64" to "04f45ea45b5aa07bb2b071aed9dbf7a5185d3953b11b47358c1311f11ea94a96",
        )
        val expected = checksums[appImageArch]
            ?: error("Unsupported AppImage architecture: $appImageArch")

        fun run(vararg command: String, workdir: File? = null, env: Map<String, String> = emptyMap()) {
            val process = ProcessBuilder(*command)
                .directory(workdir)
                .redirectErrorStream(true)
                .apply { environment().putAll(env) }
                .start()
            val text = process.inputStream.bufferedReader().readText()
            val code = process.waitFor()
            check(code == 0) {
                "Command failed ($code): ${command.joinToString(" ")}\n$text"
            }
        }

        fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(8192)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        val dist = appDir.get().asFile
        require(dist.isDirectory) { "Run :desktop:createDistributable first" }
        val work = layout.buildDirectory.dir("appimage").get().asFile
        val root = work.resolve("Spowlo.AppDir")
        root.deleteRecursively()
        root.resolve("usr").mkdirs()
        run("cp", "-a", "${dist.path}/.", root.resolve("usr").path)

        val icon = dist.resolve("lib/Spowlo.png")
        icon.copyTo(root.resolve("spowlo.png"), overwrite = true)
        icon.copyTo(root.resolve(".DirIcon"), overwrite = true)

        root.resolve("AppRun").apply {
            writeText(
                """
                #!/bin/sh
                HERE="${'$'}(dirname "${'$'}(readlink -f "${'$'}0")")"
                exec "${'$'}HERE/usr/bin/Spowlo" "${'$'}@"
                """.trimIndent() + "\n"
            )
            setExecutable(true)
        }
        root.resolve("spowlo.desktop").apply {
            writeText(
                """
                [Desktop Entry]
                Type=Application
                Name=Spowlo
                GenericName=Spotify Downloader
                Comment=Download music from Spotify
                Exec=Spowlo
                Icon=spowlo
                Terminal=false
                Categories=AudioVideo;Audio;Utility;
                StartupWMClass=com-bobbyesp-desktop-MainKt
                """.trimIndent() + "\n"
            )
            setExecutable(true)
        }

        val tool = work.resolve("appimagetool-$appImageArch.AppImage")
        if (!tool.isFile || sha256(tool) != expected) {
            tool.parentFile.mkdirs()
            run(
                "curl", "-fsSL", "--retry", "3", "-o", tool.path,
                "https://github.com/AppImage/appimagetool/releases/download/1.9.0/appimagetool-$appImageArch.AppImage",
            )
            check(sha256(tool) == expected) { "appimagetool checksum mismatch" }
        }
        tool.setExecutable(true)

        val extracted = work.resolve("tool-$appImageArch")
        if (!extracted.resolve("squashfs-root/AppRun").isFile) {
            extracted.mkdirs()
            run(tool.path, "--appimage-extract", workdir = extracted)
        }

        val out = output.get().asFile
        out.parentFile.mkdirs()
        out.delete()
        run(
            extracted.resolve("squashfs-root/AppRun").path,
            "--no-appstream",
            root.path,
            out.path,
            workdir = work,
            env = mapOf("ARCH" to appImageArch),
        )
        out.setExecutable(true)
        logger.lifecycle("AppImage: ${out.path}")
    }
}
