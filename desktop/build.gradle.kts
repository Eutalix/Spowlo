import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.gradle.api.artifacts.Configuration
import org.gradle.api.attributes.Attribute
import java.security.MessageDigest
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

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
    implementation(libs.jna)
    implementation(libs.dbus.java.core)
    implementation(libs.dbus.java.unixsocket)
}

// Windows artifacts resolved on any host: the host Compose/Skiko artifacts are swapped for the
// Windows ones so the portable zip can be assembled from Linux.
val hostRuntime = configurations.named("runtimeClasspath").get()
val windowsRuntime by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
    extendsFrom(hostRuntime)
    hostRuntime.attributes.keySet().forEach { key ->
        @Suppress("UNCHECKED_CAST")
        val attribute = key as Attribute<Any>
        hostRuntime.attributes.getAttribute(attribute)?.let { attributes.attribute(attribute, it) }
    }
    exclude(group = "org.jetbrains.compose.desktop", module = "desktop-jvm-linux-x64")
    exclude(group = "org.jetbrains.compose.desktop", module = "desktop-jvm-linux-arm64")
    exclude(group = "org.jetbrains.skiko", module = "skiko-awt-runtime-linux-x64")
    exclude(group = "org.jetbrains.skiko", module = "skiko-awt-runtime-linux-arm64")
}

dependencies {
    "windowsRuntime"(
        "org.jetbrains.compose.desktop:desktop-jvm-windows-x64:${libs.versions.composeMultiplatform.get()}",
    )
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

        buildTypes {
            release {
                proguard {
                    isEnabled = true
                    configurationFiles.from(project.file("proguard-desktop.pro"))
                }
            }
        }

        nativeDistributions {
            targetFormats(TargetFormat.Deb)
            packageName = "Spowlo"
            packageVersion = desktopVersion
            linux {
                iconFile.set(project.file("src/main/resources/icon.png"))
            }
            modules("java.sql")
        }
    }
}

file("devtools.gradle.kts").takeIf { it.isFile }?.let { apply(from = it) }

val appImageArch: String = when (val arch = System.getProperty("os.arch")) {
    "amd64", "x86_64" -> "x86_64"
    "aarch64", "arm64" -> "aarch64"
    else -> arch
}

private fun qjsAssetName(): String? {
    val os = System.getProperty("os.name").lowercase()
    val arch = when (System.getProperty("os.arch").lowercase()) {
        "amd64", "x86_64" -> "x86_64"
        "aarch64", "arm64" -> "aarch64"
        else -> return null
    }
    return when {
        os.contains("linux") -> "qjs-linux-$arch"
        os.contains("mac") -> "qjs-darwin-" + if (arch == "aarch64") "arm64" else arch
        os.contains("win") -> "qjs-windows-$arch.exe"
        else -> null
    }
}

val qjsAsset: String? = qjsAssetName()

tasks.named<org.gradle.language.jvm.tasks.ProcessResources>("processResources") {
    if (qjsAsset != null) {
        from(layout.projectDirectory.file("qjs/$qjsAsset")) {
            into("qjs")
            rename { if (qjsAsset.endsWith(".exe")) "qjs.exe" else "qjs" }
        }
    }
}

private data class IconRef(val directory: String, val name: String)

private val iconReference = Regex(
    """Icons\.(AutoMirrored\.)?(Filled|Outlined|Rounded|Sharp|TwoTone|Default)\.([A-Za-z0-9_]+)"""
)

private fun referencedIcons(sourceDir: File): Set<IconRef> {
    val refs = mutableSetOf<IconRef>()
    sourceDir.walkTopDown()
        .filter { it.isFile && it.extension == "kt" }
        .forEach { file ->
            iconReference.findAll(file.readText()).forEach { match ->
                val autoMirrored = match.groupValues[1].isNotEmpty()
                val family = match.groupValues[2].lowercase().let {
                    if (it == "default") "filled" else it
                }
                refs += IconRef(
                    directory = if (autoMirrored) "automirrored/$family" else family,
                    name = match.groupValues[3],
                )
            }
        }
    return refs
}

private fun filterJar(jar: File, keep: (String) -> Boolean) {
    val temp = File(jar.parentFile, "${jar.name}.tmp")
    ZipFile(jar).use { zip ->
        ZipOutputStream(temp.outputStream().buffered()).use { out ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory || !keep(entry.name)) continue
                val copy = ZipEntry(entry.name).apply {
                    time = entry.time
                    if (entry.method == ZipEntry.STORED) {
                        method = ZipEntry.STORED
                        size = entry.size
                        compressedSize = entry.compressedSize
                        crc = entry.crc
                    }
                }
                out.putNextEntry(copy)
                zip.getInputStream(entry).use { it.copyTo(out) }
                out.closeEntry()
            }
        }
    }
    check(temp.isFile && temp.length() > 0) { "Failed to trim ${jar.name}" }
    Files.move(temp.toPath(), jar.toPath(), StandardCopyOption.REPLACE_EXISTING)
}

private fun sqliteNativePrefixes(): List<String> {
    val os = System.getProperty("os.name").lowercase()
    val directories = when {
        os.contains("linux") -> listOf("Linux", "Linux-Musl")
        os.contains("win") -> listOf("Windows")
        os.contains("mac") -> listOf("Mac")
        os.contains("freebsd") -> listOf("FreeBSD")
        else -> return emptyList()
    }
    val arch = when (System.getProperty("os.arch").lowercase()) {
        "amd64", "x86_64" -> "x86_64"
        "aarch64", "arm64" -> "aarch64"
        else -> null
    }
    return directories.map { directory ->
        if (arch == null) "org/sqlite/native/$directory/" else "org/sqlite/native/$directory/$arch/"
    }
}

private fun stripNativeLibraries(appDir: File, logger: org.gradle.api.logging.Logger) {
    val os = System.getProperty("os.name").lowercase()
    val command = when {
        os.contains("linux") -> listOf("strip", "--strip-unneeded")
        os.contains("mac") -> listOf("strip", "-x")
        else -> return
    }
    var unavailable = false
    appDir.walkTopDown()
        .filter { it.isFile && (it.extension == "so" || it.extension == "dylib") }
        .forEach { file ->
            if (unavailable) return@forEach
            val before = file.length()
            try {
                val process = ProcessBuilder(command + file.absolutePath)
                    .redirectErrorStream(true)
                    .start()
                val output = process.inputStream.bufferedReader().readText()
                if (process.waitFor() != 0) {
                    logger.warn("strip failed for ${file.name}: $output")
                } else {
                    val saved = before - file.length()
                    if (saved > 0) logger.lifecycle("strip ${file.name}: -${saved / 1024} KiB")
                }
            } catch (error: java.io.IOException) {
                logger.warn("strip not available, skipping native symbol trimming")
                unavailable = true
            }
        }
}

private fun referencedIconClasses(
    appLib: File,
    sourceIcons: Set<IconRef>,
    extraJars: List<File> = emptyList(),
): Set<String> {
    val pattern = Regex(
        """androidx/compose/material/icons/((?:automirrored/)?(?:filled|outlined|rounded|sharp|twotone)/[A-Za-z0-9_]+Kt)"""
    )
    val refs = sourceIcons.mapTo(HashSet()) { "${it.directory}/${it.name}Kt" }
    val jars = appLib.listFiles { file ->
        file.isFile && file.extension == "jar" && !file.name.startsWith("material-icons-")
    }.orEmpty().toList() + extraJars
    jars.forEach { jar ->
        if (!jar.isFile) return@forEach
        ZipFile(jar).use { zip ->
            zip.entries().asSequence()
                .filter { !it.isDirectory && it.name.endsWith(".class") }
                .forEach { entry ->
                    zip.getInputStream(entry).use { input ->
                        val text = input.readBytes().toString(Charsets.ISO_8859_1)
                        pattern.findAll(text).forEach { refs += it.groupValues[1] }
                    }
                }
        }
    }
    return refs
}

private fun trimAppImage(appDir: File, icons: Set<IconRef>, logger: org.gradle.api.logging.Logger) {
    val appLib = File(appDir, "lib/app")
    check(appLib.isDirectory) { "Application lib directory missing: ${appLib.path}" }

    val keepIcons = referencedIconClasses(appLib, icons)
        .mapTo(HashSet()) { "androidx/compose/material/icons/$it.class" }
    appLib.listFiles { file ->
        file.isFile && file.name.startsWith("material-icons-") && file.extension == "jar"
    }?.forEach { iconsJar ->
        val before = iconsJar.length()
        filterJar(iconsJar) { name ->
            name == "META-INF/MANIFEST.MF" ||
                name in keepIcons ||
                name.startsWith("androidx/compose/material/icons/Icons")
        }
        logger.lifecycle("${iconsJar.name}: ${before / 1024} KiB -> ${iconsJar.length() / 1024} KiB")
    }

    appLib.listFiles { file -> file.isFile && file.name.startsWith("jna-platform-") }
        ?.forEach { jar ->
            jar.delete()
            logger.lifecycle("removed ${jar.name}")
        }

    val sqliteJar = appLib.listFiles { file ->
        file.isFile && file.name.startsWith("sqlite-jdbc-") && file.extension == "jar"
    }?.singleOrNull()
    if (sqliteJar == null) {
        logger.warn("sqlite-jdbc jar not found, skipping native trim")
    } else {
        val prefixes = sqliteNativePrefixes()
        if (prefixes.isNotEmpty()) {
            val before = sqliteJar.length()
            filterJar(sqliteJar) { name ->
                !name.startsWith("org/sqlite/native/") || prefixes.any(name::startsWith)
            }
            logger.lifecycle("sqlite natives: ${before / 1024} KiB -> ${sqliteJar.length() / 1024} KiB")
        }
    }

    stripNativeLibraries(appDir, logger)
}

private fun execCommand(
    vararg command: String,
    workdir: File? = null,
    env: Map<String, String> = emptyMap(),
) {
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

private fun sha256(file: File): String {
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

val trimDistributable by tasks.registering {
    group = "distribution"
    description = "Removes unused icons, foreign sqlite natives and native symbols from the app image"
    dependsOn("createReleaseDistributable")

    val appDir = layout.buildDirectory.dir("compose/binaries/main-release/app/Spowlo")
    val sourceDir = layout.projectDirectory.dir("src/main/kotlin")
    inputs.dir(sourceDir)

    doLast {
        val dir = appDir.get().asFile
        check(dir.isDirectory) { "App image missing: ${dir.path}" }
        trimAppImage(dir, referencedIcons(sourceDir.asFile), logger)
    }
}

val packageAppImage by tasks.registering {
    group = "distribution"
    description = "Packages the desktop app as a single-file AppImage"
    dependsOn("trimDistributable")

    val appDir = layout.buildDirectory.dir("compose/binaries/main-release/app/Spowlo")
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

        val dist = appDir.get().asFile
        require(dist.isDirectory) { "Run :desktop:createReleaseDistributable first" }
        val work = layout.buildDirectory.dir("appimage").get().asFile
        val root = work.resolve("Spowlo.AppDir")
        root.deleteRecursively()
        root.resolve("usr").mkdirs()
        execCommand("cp", "-a", "${dist.path}/.", root.resolve("usr").path)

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
                Comment=Download music from Spotify, powered by spotDL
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
            execCommand(
                "curl", "-fsSL", "--retry", "3", "-o", tool.path,
                "https://github.com/AppImage/appimagetool/releases/download/1.9.0/appimagetool-$appImageArch.AppImage",
            )
            check(sha256(tool) == expected) { "appimagetool checksum mismatch" }
        }
        tool.setExecutable(true)

        val extracted = work.resolve("tool-$appImageArch")
        if (!extracted.resolve("squashfs-root/AppRun").isFile) {
            extracted.mkdirs()
            execCommand(tool.path, "--appimage-extract", workdir = extracted)
        }

        val out = output.get().asFile
        out.parentFile.mkdirs()
        out.delete()
        execCommand(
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

private val nfpmVersion = "2.49.0"

val packageNative by tasks.registering {
    group = "distribution"
    description = "Builds deb, rpm and pacman packages from the trimmed distribution"
    dependsOn("trimDistributable")

    val dist = layout.buildDirectory.dir("compose/binaries/main-release/app/Spowlo")
    val nativeDir = layout.buildDirectory.dir("compose/binaries/main/native")
    inputs.dir(dist)
    outputs.dir(nativeDir)

    doLast {
        val arch = when (appImageArch) {
            "x86_64" -> "amd64"
            "aarch64" -> "arm64"
            else -> error("Unsupported package architecture: $appImageArch")
        }
        val assetArch = if (arch == "amd64") "x86_64" else "arm64"
        val checksums = mapOf(
            "amd64" to "2afaa5ffb5e3493402e31e7c67a5a1fb42133e3f66fc315ca0051934125561c7",
            "arm64" to "d4eee71839e92c68cbd3b101640bad32d2856fc551acae0635be9118e48c9d9c",
        )
        val expected = checksums.getValue(arch)

        val work = layout.buildDirectory.dir("native").get().asFile
        work.mkdirs()
        val tool = work.resolve("nfpm")
        val marker = work.resolve("nfpm.version")
        if (!tool.isFile || !marker.isFile || marker.readText() != nfpmVersion) {
            val tar = work.resolve("nfpm.tar.gz")
            execCommand(
                "curl", "-fsSL", "--retry", "3", "-o", tar.path,
                "https://github.com/goreleaser/nfpm/releases/download/v$nfpmVersion/nfpm_${nfpmVersion}_Linux_$assetArch.tar.gz",
            )
            check(sha256(tar) == expected) { "nfpm checksum mismatch" }
            execCommand("tar", "xzf", tar.path, "-C", work.path, "nfpm")
            tool.setExecutable(true)
            marker.writeText(nfpmVersion)
        }

        val distDir = dist.get().asFile
        require(distDir.isDirectory) { "Run :desktop:createReleaseDistributable first" }
        val icon = layout.projectDirectory.file("src/main/resources/spowlo.svg").asFile
        require(icon.isFile) { "Missing icon: ${icon.path}" }
        val desktopFile = work.resolve("spowlo.desktop").apply {
            writeText(
                """
                [Desktop Entry]
                Type=Application
                Name=Spowlo
                GenericName=Spotify Downloader
                Comment=Download music from Spotify, powered by spotDL
                Exec=/opt/spowlo/bin/Spowlo %U
                TryExec=/opt/spowlo/bin/Spowlo
                Icon=spowlo
                Terminal=false
                Categories=AudioVideo;Audio;Utility;
                StartupWMClass=com-bobbyesp-desktop-MainKt
                """.trimIndent() + "\n"
            )
        }

        fun quoted(path: String) = "\"" + path.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        val pngs = buildList<Pair<Int, java.io.File>> {
            mapOf(48 to "mdpi", 72 to "hdpi", 96 to "xhdpi", 192 to "xxxhdpi").forEach { (size, density) ->
                add(size to layout.projectDirectory.file("../app/src/main/res/mipmap-$density/ic_launcher.png").asFile)
            }
            listOf(16, 22, 24, 32, 64, 128, 256, 512).forEach { size ->
                add(size to layout.projectDirectory.file("packaging/icons/spowlo-$size.png").asFile)
            }
            forEach { (_, file) -> require(file.isFile) { "Missing icon: ${file.path}" } }
        }
        val pngEntries = pngs.joinToString("\n") { (size, file) ->
            "  - src: ${quoted(file.path)}\n" +
                "    dst: /usr/share/icons/hicolor/${size}x${size}/apps/spowlo.png"
        }
        val config = work.resolve("nfpm.yaml").apply {
            writeText(
                """
                name: spowlo
                arch: $arch
                platform: linux
                version: $desktopVersion
                section: sound
                priority: optional
                maintainer: Omar Ahmed <109975160+SomeRedstone@users.noreply.github.com>
                description: Download music from Spotify, powered by spotDL
                vendor: Spowlo
                homepage: https://github.com/Eutalix/Spowlo
                license: GPL-3.0-only
                overrides:
                  deb:
                    depends:
                      - "python3 (>= 3.10)"
                      - "python3-venv"
                      - "ffmpeg"
                  rpm:
                    depends:
                      - "python3 >= 3.10"
                      - "ffmpeg"
                  archlinux:
                    depends:
                      - "python>=3.10"
                      - "ffmpeg"
                contents:
                  - src: ${quoted(distDir.path)}
                    dst: /opt/spowlo
                  - src: /opt/spowlo/bin/Spowlo
                    dst: /usr/bin/spowlo
                    type: symlink
                  - src: ${quoted(desktopFile.path)}
                    dst: /usr/share/applications/spowlo.desktop
                  - src: ${quoted(icon.path)}
                    dst: /usr/share/icons/hicolor/scalable/apps/spowlo.svg
                PNG_ICONS
                """.trimIndent().replace("PNG_ICONS", pngEntries) + "\n"
            )
        }

        val out = nativeDir.get().asFile
        out.deleteRecursively()
        out.mkdirs()
        listOf("deb", "rpm", "archlinux").forEach { packager ->
            execCommand(
                tool.path, "package",
                "-f", config.path,
                "-p", packager,
                "-t", out.path,
                workdir = work,
            )
        }
        out.listFiles()?.sortedBy { it.name }?.forEach { logger.lifecycle("Package: ${it.name}") }
    }
}

val windowsLib = layout.buildDirectory.dir("windows/lib")

val prepareWindowsLib by tasks.registering(Sync::class) {
    group = "distribution"
    description = "Copies the Windows runtime jars and trims unused icons and foreign sqlite natives"
    dependsOn(tasks.named("jar"))
    from(windowsRuntime)
    into(windowsLib)

    val sourceDir = layout.projectDirectory.dir("src/main/kotlin")
    val appJar = tasks.named<Jar>("jar").flatMap { it.archiveFile }
    inputs.dir(sourceDir)
    inputs.file(appJar)

    doLast {
        val dir = windowsLib.get().asFile
        val keepIcons = referencedIconClasses(
            dir,
            referencedIcons(sourceDir.asFile),
            listOf(appJar.get().asFile),
        ).mapTo(HashSet()) { "androidx/compose/material/icons/$it.class" }
        dir.listFiles { file ->
            file.isFile && file.name.startsWith("material-icons-") && file.extension == "jar"
        }?.forEach { iconsJar ->
            val before = iconsJar.length()
            filterJar(iconsJar) { name ->
                name == "META-INF/MANIFEST.MF" ||
                    name in keepIcons ||
                    name.startsWith("androidx/compose/material/icons/Icons")
            }
            logger.lifecycle("${iconsJar.name}: ${before / 1024} KiB -> ${iconsJar.length() / 1024} KiB")
        }

        dir.listFiles { file -> file.isFile && file.name.startsWith("jna-platform-") }
            ?.forEach { it.delete() }

        val sqliteJar = dir.listFiles { file ->
            file.isFile && file.name.startsWith("sqlite-jdbc-") && file.extension == "jar"
        }?.singleOrNull()
        if (sqliteJar != null) {
            val prefix = "org/sqlite/native/Windows/x86_64/"
            val before = sqliteJar.length()
            filterJar(sqliteJar) { name -> !name.startsWith("org/sqlite/native/") || name.startsWith(prefix) }
            logger.lifecycle("sqlite natives: ${before / 1024} KiB -> ${sqliteJar.length() / 1024} KiB")
        }
    }
}

val packageWindowsPortable by tasks.registering(Zip::class) {
    group = "distribution"
    description = "Builds the portable Windows x64 zip (dev artifact), the target machine needs Java 17+, Python and ffmpeg"
    dependsOn(tasks.named("jar"), prepareWindowsLib)

    archiveFileName.set("Spowlo-$desktopVersion-$gitCommitHash-windows-x64-portable.zip")
    destinationDirectory.set(layout.buildDirectory.dir("compose/binaries/windows"))

    into("Spowlo") {
        from(tasks.named("jar")) { into("lib") }
        from(windowsLib) { into("lib") }
        from(layout.projectDirectory.dir("windows"))
        from(layout.projectDirectory.file("qjs/qjs-windows-x86_64.exe")) {
            into("qjs")
            rename { "qjs.exe" }
        }
    }
}

val windowsInstallerPayload by tasks.registering(Sync::class) {
    group = "distribution"
    description = "Unpacks the portable Windows zip for the NSIS installer"
    dependsOn(packageWindowsPortable)

    from(provider { zipTree(packageWindowsPortable.get().archiveFile.get().asFile) })
    into(layout.buildDirectory.dir("windows/installer/payload"))
}

val packageWindowsInstaller by tasks.registering {
    group = "distribution"
    description = "Builds the Windows x64 NSIS installer, needs makensis (NSIS 3)"
    dependsOn(windowsInstallerPayload)

    val payload = layout.buildDirectory.dir("windows/installer/payload/Spowlo")
    val icon = layout.projectDirectory.file("packaging/windows/spowlo.ico")
    val script = layout.projectDirectory.file("packaging/windows/installer.nsi")
    val output = layout.buildDirectory.file(
        "compose/binaries/windows/Spowlo-$desktopVersion-$gitCommitHash-windows-x64-setup.exe"
    )
    inputs.dir(payload)
    inputs.file(icon)
    inputs.file(script)
    outputs.file(output)

    doLast {
        val out = output.get().asFile
        out.parentFile.mkdirs()
        out.delete()
        val sizeKb = payload.get().asFile.walkTopDown()
            .filter { it.isFile }
            .sumOf { it.length() } / 1024
        try {
            execCommand(
                System.getenv("MAKENSIS") ?: "makensis",
                "-DAPP_VERSION=$desktopVersion",
                "-DAPP_COMMIT=$gitCommitHash",
                "-DAPP_VERSION4=$desktopVersion.0",
                "-DAPP_SIZE_KB=$sizeKb",
                "-DAPP_PAYLOAD=${payload.get().asFile.path}",
                "-DAPP_ICON=${icon.asFile.path}",
                "-DOUT_FILE=${out.path}",
                script.asFile.path,
            )
        } catch (error: java.io.IOException) {
            error("makensis not found, install NSIS or set MAKENSIS to the binary path (${error.message})")
        }
        logger.lifecycle("Installer: ${out.path}")
    }
}
