package com.bobbyesp.desktop.setup

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.bobbyesp.desktop.BuildInfo
import com.bobbyesp.desktop.ChromeWindow
import com.bobbyesp.desktop.DesktopConfig
import com.bobbyesp.desktop.SpowloTheme
import com.bobbyesp.desktop.openExternal
import com.bobbyesp.desktop.openPath
import io.material.hct.Hct
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.util.concurrent.TimeUnit
import javax.swing.JFileChooser

private enum class Step { Tools, Location, Installing, Done, Failed }

private enum class Stage { Done, Current, Next }

private const val SETUP_GUIDE = "https://github.com/Eutalix/Spowlo#download"
private const val README_URL = "https://github.com/Eutalix/Spowlo#readme"

fun main(args: Array<String>) {
    val payload = args.firstOrNull()?.let(::File)
    if (payload == null) {
        System.err.println("Usage: SetupMainKt <payload-dir> [state-file]")
        return
    }
    val stateFile = args.getOrNull(1)?.let(::File)
    application {
        val seed = Hct.from(140.0, 40.0, 40.0).toInt().toLong() and 0xFFFFFFFFL
        SpowloTheme(dark = true, seedColor = seed, paletteStyle = 4) {
            SetupApp(payload, stateFile, onExit = ::exitApplication)
        }
    }
}

@Composable
private fun SetupApp(payload: File, stateFile: File?, onExit: () -> Unit) {
    val scope = rememberCoroutineScope()
    val existing = remember { runCatching { detectExistingInstall() }.getOrNull() }
    var prereqs by remember {
        mutableStateOf(
            runCatching { detectPrereqs() }
                .getOrDefault(PrereqState(PrereqInfo(false), PrereqInfo(false), PrereqInfo(false))),
        )
    }
    val showTools = remember { !prereqs.all }

    var step by remember { mutableStateOf(if (showTools) Step.Tools else Step.Location) }
    var installDir by remember {
        mutableStateOf((existing?.dir ?: defaultInstallDir()).absolutePath)
    }
    var downloadDir by remember {
        mutableStateOf((existingDownloadDir() ?: defaultDownloadDir()).absolutePath)
    }
    var desktopShortcut by remember {
        mutableStateOf(existing?.let { desktopShortcutExists() } ?: false)
    }
    var startMenuShortcut by remember {
        mutableStateOf(existing?.let { startMenuShortcutExists() } ?: true)
    }
    var launch by remember { mutableStateOf(true) }

    var installing by remember { mutableStateOf(emptySet<Prereq>()) }
    var prereqErrors by remember { mutableStateOf(emptyMap<Prereq, String>()) }
    var versions by remember { mutableStateOf(emptyMap<Prereq, String>()) }
    val versionCache = remember { mutableMapOf<String, String?>() }

    var installRun by remember { mutableStateOf(0) }
    var progress by remember { mutableStateOf(0f) }
    var phase by remember { mutableStateOf("") }
    var installedBytes by remember { mutableStateOf(0L) }
    var runtimeBytes by remember { mutableStateOf(0L) }
    var cancelRequested by remember { mutableStateOf(false) }
    var showCancelDialog by remember { mutableStateOf(false) }
    var versionCopied by remember { mutableStateOf(false) }
    var versionCopies by remember { mutableStateOf(0) }
    var locationError by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }

    fun installPrereq(prereq: Prereq) {
        prereqErrors = prereqErrors - prereq
        installing = installing + prereq
        val process = runCatching { openPrerequisiteInstaller(listOf(prereq)) }.getOrElse { error ->
            installing = installing - prereq
            prereqErrors = prereqErrors + (prereq to "Couldn't open the installer: ${error.message}")
            return
        }
        scope.launch {
            while (true) {
                delay(700)
                val state = withContext(Dispatchers.IO) {
                    runCatching { detectPrereqs() }.getOrDefault(prereqs)
                }
                prereqs = state
                if (state.found(prereq)) {
                    installing = installing - prereq
                    break
                }
                if (!process.isAlive) {
                    installing = installing - prereq
                    prereqErrors = prereqErrors + (
                        prereq to "winget closed before ${prereq.title} was found. Retry, or follow the setup guide."
                        )
                    break
                }
            }
        }
    }

    LaunchedEffect(showTools) {
        if (!showTools) return@LaunchedEffect
        while (true) {
            delay(2500)
            if (installing.isEmpty()) {
                prereqs = withContext(Dispatchers.IO) {
                    runCatching { detectPrereqs() }.getOrDefault(prereqs)
                }
            }
        }
    }

    LaunchedEffect(prereqs) {
        val targets = Prereq.entries.mapNotNull { prereq ->
            val info = prereqs.info(prereq)
            if (!info.found) null else info.path?.let { prereq to it }
        }
        if (targets.isEmpty()) return@LaunchedEffect
        val resolved = withContext(Dispatchers.IO) {
            targets.mapNotNull { (prereq, path) ->
                val cached = versionCache.containsKey(path)
                val version = if (cached) versionCache[path] else prereqVersion(prereq, path).also {
                    versionCache[path] = it
                }
                version?.let { prereq to it }
            }
        }
        if (resolved.isNotEmpty()) versions = versions + resolved.toMap()
    }

    LaunchedEffect(versionCopies) {
        if (versionCopies == 0) return@LaunchedEffect
        versionCopied = true
        delay(1600)
        versionCopied = false
    }

    LaunchedEffect(installRun) {
        if (installRun == 0) return@LaunchedEffect
        val options = InstallOptions(
            installDir = File(installDir),
            downloadDir = File(downloadDir),
            desktopShortcut = desktopShortcut,
            startMenuShortcut = startMenuShortcut,
        )
        val optionsFile = stateFile?.let { File(it.parentFile, "options.txt") }
        val result = runCatching {
            withContext(Dispatchers.IO) {
                install(
                    payload = payload,
                    options = options,
                    stateFile = stateFile,
                    optionsFile = optionsFile,
                    onProgress = { fraction, text ->
                        progress = fraction
                        phase = text
                    },
                    cancelled = { cancelRequested },
                )
            }
        }
        if (result.isSuccess) {
            installedBytes = withContext(Dispatchers.IO) { installSize(File(installDir)) }
            runtimeBytes = withContext(Dispatchers.IO) { installSize(DesktopConfig.runtimeDir) }
            step = Step.Done
        } else {
            val error = result.exceptionOrNull()
            if (error is SetupCancelled) {
                notice = "Setup stopped. No app files were replaced."
                step = Step.Location
            } else {
                failure = error?.message ?: error.toString()
                step = Step.Failed
            }
        }
    }

    fun submit() {
        when (step) {
            Step.Tools -> step = Step.Location
            Step.Location -> {
                notice = null
                val problem = validateFolders(installDir, downloadDir)
                if (problem != null) {
                    locationError = problem
                } else {
                    locationError = null
                    progress = 0f
                    phase = ""
                    cancelRequested = false
                    installRun += 1
                }
            }

            Step.Failed -> {
                failure = null
                progress = 0f
                phase = ""
                cancelRequested = false
                installRun += 1
            }

            Step.Done -> {
                if (launch) runCatching { launchApp(File(installDir)) }
                onExit()
            }

            Step.Installing -> Unit
        }
    }

    fun requestCancel() {
        if (step == Step.Installing) showCancelDialog = true
    }

    fun close() {
        when {
            showCancelDialog -> showCancelDialog = false
            step == Step.Installing -> showCancelDialog = true
            else -> onExit()
        }
    }

    val onPreviewKeyEvent: (KeyEvent) -> Boolean = { event ->
        if (event.type != KeyEventType.KeyDown) {
            false
        } else {
            when {
                event.key == Key.Escape -> {
                    close()
                    true
                }

                (event.key == Key.Enter || event.key == Key.NumPadEnter) &&
                    !showCancelDialog && step != Step.Installing -> {
                    submit()
                    true
                }

                else -> false
            }
        }
    }

    ChromeWindow(
        onCloseRequest = ::close,
        title = "Spowlo Setup",
        icon = painterResource("icon.png"),
        state = rememberWindowState(width = 800.dp, height = 580.dp),
        minSize = DpSize(760.dp, 520.dp),
        onPreviewKeyEvent = onPreviewKeyEvent,
    ) { window ->
        val labels = if (showTools) listOf("Tools", "Location", "Done") else listOf("Location", "Done")
        val active = when (step) {
            Step.Tools -> 0
            Step.Location, Step.Installing -> if (showTools) 1 else 0
            Step.Done, Step.Failed -> if (showTools) 2 else 1
        }

        Column(Modifier.fillMaxSize().padding(start = 30.dp, end = 30.dp, top = 18.dp, bottom = 14.dp)) {
            Stepper(labels = labels, active = active, complete = step == Step.Done)
            Spacer(Modifier.height(22.dp))

            Box(Modifier.weight(1f)) {
                when (step) {
                    Step.Tools -> ToolsPage(
                        state = prereqs,
                        versions = versions,
                        installing = installing,
                        errors = prereqErrors,
                        onInstall = ::installPrereq,
                    )

                    Step.Location -> LocationPage(
                        window = window,
                        update = existing,
                        installPath = installDir,
                        downloadPath = downloadDir,
                        desktopShortcut = desktopShortcut,
                        startMenuShortcut = startMenuShortcut,
                        error = locationError,
                        notice = notice,
                        onInstallPath = {
                            installDir = it
                            locationError = null
                        },
                        onDownloadPath = { downloadDir = it },
                        onDesktopShortcut = { desktopShortcut = it },
                        onStartMenuShortcut = { startMenuShortcut = it },
                    )

                    Step.Installing -> InstallingPage(progress, phase)

                    Step.Done -> DonePage(
                        installDir = installDir,
                        installedBytes = installedBytes,
                        runtimeBytes = runtimeBytes,
                        ffmpegPath = prereqs.ffmpeg.path,
                        launch = launch,
                        onLaunchChange = { launch = it },
                    )

                    Step.Failed -> FailedPage(failure ?: "Unknown error")
                }
            }

            Spacer(Modifier.height(10.dp))
            Footer(
                backEnabled = when (step) {
                    Step.Location, Step.Failed -> showTools || step == Step.Failed
                    else -> false
                },
                onBack = {
                    locationError = null
                    notice = null
                    failure = null
                    step = if (step == Step.Failed) Step.Location else Step.Tools
                },
                label = when (step) {
                    Step.Tools -> "Continue"
                    Step.Location -> if (existing == null) "Install" else "Update"
                    Step.Done -> "Finish"
                    Step.Failed -> "Retry"
                    Step.Installing -> null
                },
                primaryEnabled = step != Step.Installing,
                onPrimary = ::submit,
                versionLabel = if (versionCopied) "Copied!" else BuildInfo.VERSION_NAME,
                onVersion = {
                    copyText("Spowlo ${BuildInfo.VERSION_NAME} · Windows x64")
                    versionCopies += 1
                },
                onReadme = { openExternal(README_URL) },
                cancel = if (step == Step.Installing) ::requestCancel else null,
            )
        }

        if (showCancelDialog) {
            AlertDialog(
                onDismissRequest = { showCancelDialog = false },
                title = { Text("Stop setup?") },
                text = {
                    Text(
                        "Stops the copy and restores the files it already replaced.",
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showCancelDialog = false
                            if (step == Step.Installing) cancelRequested = true
                        },
                    ) { Text("Stop setup") }
                },
                dismissButton = {
                    TextButton(onClick = { showCancelDialog = false }) { Text("Keep installing") }
                },
            )
        }
    }
}

@Composable
private fun Stepper(labels: List<String>, active: Int, complete: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        labels.forEachIndexed { index, label ->
            if (index > 0) {
                Box(
                    Modifier
                        .padding(horizontal = 10.dp)
                        .width(26.dp)
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )
            }
            val stage = when {
                index < active -> Stage.Done
                index > active -> Stage.Next
                complete && index == labels.lastIndex -> Stage.Done
                else -> Stage.Current
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                StepDot(index + 1, stage)
                Spacer(Modifier.width(8.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (stage == Stage.Current) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (stage == Stage.Next) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun StepDot(number: Int, stage: Stage) {
    val filled = stage != Stage.Next
    val background = when (stage) {
        Stage.Done -> MaterialTheme.colorScheme.primaryContainer
        Stage.Current -> MaterialTheme.colorScheme.primary
        Stage.Next -> Color.Transparent
    }
    Box(
        Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(background)
            .then(
                if (filled) Modifier
                else Modifier.border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (stage == Stage.Done) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(13.dp),
            )
        } else {
            Text(
                "$number",
                style = MaterialTheme.typography.labelSmall,
                color = if (stage == Stage.Current) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ToolsPage(
    state: PrereqState,
    versions: Map<Prereq, String>,
    installing: Set<Prereq>,
    errors: Map<Prereq, String>,
    onInstall: (Prereq) -> Unit,
) {
    val missing = state.missing()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text(
            "What Spowlo needs",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Install what's missing please",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))

        PrereqRow(
            icon = Icons.Rounded.LocalCafe,
            prereq = Prereq.Java,
            info = state.java,
            version = versions[Prereq.Java],
            installing = Prereq.Java in installing,
            error = errors[Prereq.Java],
            onInstall = { onInstall(Prereq.Java) },
        )
        HorizontalDivider()
        PrereqRow(
            icon = Icons.Rounded.Terminal,
            prereq = Prereq.Python,
            info = state.python,
            version = versions[Prereq.Python],
            installing = Prereq.Python in installing,
            error = errors[Prereq.Python],
            onInstall = { onInstall(Prereq.Python) },
        )
        HorizontalDivider()
        PrereqRow(
            icon = Icons.Rounded.GraphicEq,
            prereq = Prereq.Ffmpeg,
            info = state.ffmpeg,
            version = versions[Prereq.Ffmpeg],
            installing = Prereq.Ffmpeg in installing,
            error = errors[Prereq.Ffmpeg],
            onInstall = { onInstall(Prereq.Ffmpeg) },
        )
        HorizontalDivider()

        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (missing.isNotEmpty()) {
                TextButton(onClick = { copyText(missing.joinToString("\n") { prerequisiteCommand(it) }) }) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Copy commands")
                }
            }
            TextButton(onClick = { openExternal(SETUP_GUIDE) }) { Text("Setup guide") }
        }
        if (missing.isNotEmpty()) {
            Text(
                "Install uses winget in a command window. You can do this later.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PrereqRow(
    icon: ImageVector,
    prereq: Prereq,
    info: PrereqInfo,
    version: String?,
    installing: Boolean,
    error: String?,
    onInstall: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(prereq.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                when {
                    error != null -> error
                    installing -> "Installing with winget…"
                    info.found -> buildString {
                        if (!version.isNullOrBlank()) {
                            append(version)
                            append(" · ")
                        }
                        append(info.path ?: "Installed")
                    }
                    else -> "Not found"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (error != null) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        when {
            installing -> CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
            )

            info.found -> Icon(
                Icons.Rounded.Check,
                contentDescription = "Found",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )

            else -> TextButton(onClick = onInstall) {
                Text(if (error != null) "Retry" else "Install")
            }
        }
    }
}

@Composable
private fun LocationPage(
    window: java.awt.Window,
    update: ExistingInstall?,
    installPath: String,
    downloadPath: String,
    desktopShortcut: Boolean,
    startMenuShortcut: Boolean,
    error: String?,
    notice: String?,
    onInstallPath: (String) -> Unit,
    onDownloadPath: (String) -> Unit,
    onDesktopShortcut: (Boolean) -> Unit,
    onStartMenuShortcut: (Boolean) -> Unit,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        val installed = update?.let(::installedLabel)
        val same = update != null &&
            update.version == BuildInfo.VERSION &&
            (update.commit == null || update.commit == BuildInfo.COMMIT)

        Text(
            when {
                update == null -> "Where should Spowlo live?"
                same -> "Reinstall Spowlo"
                else -> "Update Spowlo"
            },
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            when {
                update == null ->
                    "Where the app goes and where songs are saved. Both can be changed in Settings."

                same ->
                    "Spowlo $installed is already installed here. Setup will close it, reinstall the files and keep your settings and downloads."

                else ->
                    "Spowlo $installed is installed here. Setup will close it, update it and keep your settings and downloads."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (update != null && !same) {
            Spacer(Modifier.height(16.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        update?.let(::installedLabel).orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "  →  ",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        BuildInfo.VERSION_NAME,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        if (update == null) {
            FolderField(
                label = "App folder",
                value = installPath,
                defaultValue = defaultInstallDir().absolutePath,
                window = window,
                onValueChange = onInstallPath,
            )
            Spacer(Modifier.height(12.dp))
        } else {
            Text(
                installPath,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(16.dp))
        }

        FolderField(
            label = "Download folder",
            value = downloadPath,
            defaultValue = defaultDownloadDir().absolutePath,
            window = window,
            onValueChange = onDownloadPath,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Songs download here and any songs in this folder will show up in your library.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(20.dp))
        Text(
            "Shortcuts",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ShortcutRow("Desktop shortcut", desktopShortcut, onDesktopShortcut)
        ShortcutRow("Start Menu shortcut", startMenuShortcut, onStartMenuShortcut)

        if (notice != null) {
            Spacer(Modifier.height(14.dp))
            Text(notice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        if (error != null) {
            Spacer(Modifier.height(14.dp))
            Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun FolderField(
    label: String,
    value: String,
    defaultValue: String,
    window: java.awt.Window,
    onValueChange: (String) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.weight(1f),
            trailingIcon = {
                IconButton(onClick = { chooseDirectory(window, value)?.let(onValueChange) }) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = "Browse")
                }
            },
        )
        Spacer(Modifier.width(4.dp))
        TextButton(
            onClick = { onValueChange(defaultValue) },
            enabled = !samePath(value, defaultValue),
        ) { Text("Reset to default") }
    }
}

@Composable
private fun ShortcutRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onChange(!checked) }
            .padding(end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun InstallingPage(progress: Float, phase: String) {
    Column(Modifier.fillMaxSize()) {
        Text(
            "Installing Spowlo",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            phase,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(22.dp))
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "${(progress * 100).toInt()}%",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        Text(
            "Files are copied to a temporary folder and swapped in at the end.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DonePage(
    installDir: String,
    installedBytes: Long,
    runtimeBytes: Long,
    ffmpegPath: String?,
    launch: Boolean,
    onLaunchChange: (Boolean) -> Unit,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    "You're all set",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "Spowlo ${BuildInfo.VERSION_NAME} is installed and ready to go.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(22.dp))
        HorizontalDivider()
        SummaryRow(
            title = "Spowlo ${BuildInfo.VERSION}",
            detail = installDir,
            trailing = formatSize(installedBytes),
        )
        HorizontalDivider()
        SummaryRow(
            title = "Python runtime",
            detail = if (runtimeBytes > 0) {
                DesktopConfig.runtimeDir.absolutePath
            } else {
                "Set up when you first open Spowlo"
            },
            trailing = formatSize(runtimeBytes),
        )
        HorizontalDivider()
        SummaryRow(
            title = "FFmpeg",
            detail = ffmpegPath ?: "Found on PATH",
            trailing = "System",
        )
        HorizontalDivider()

        Spacer(Modifier.height(22.dp))
        Row(
            Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable { onLaunchChange(!launch) }
                .padding(end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = launch, onCheckedChange = onLaunchChange)
            Spacer(Modifier.width(8.dp))
            Text("Open Spowlo when I click Finish", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun SummaryRow(title: String, detail: String, trailing: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing.isNotEmpty()) {
            Spacer(Modifier.width(12.dp))
            Text(
                trailing,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FailedPage(message: String) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.errorContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    "Installation failed",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        Text(
            "The previous installation, if any, is unchanged.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            SetupLog.file.absolutePath,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        Row {
            TextButton(onClick = { copyText(SetupLog.tail()) }) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("Copy log")
            }
            TextButton(onClick = { openPath(SetupLog.file.parentFile?.absolutePath ?: "") }) {
                Text("Open log folder")
            }
        }
    }
}

@Composable
private fun Footer(
    backEnabled: Boolean,
    onBack: () -> Unit,
    label: String?,
    primaryEnabled: Boolean,
    onPrimary: () -> Unit,
    versionLabel: String,
    onVersion: () -> Unit,
    onReadme: () -> Unit,
    cancel: (() -> Unit)?,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBack, enabled = backEnabled) { Text("Back") }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = onReadme) {
            Text(
                "README",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onVersion) {
            Text(
                versionLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (cancel != null) {
            Spacer(Modifier.width(4.dp))
            TextButton(onClick = cancel) { Text("Cancel") }
        } else if (label != null) {
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onPrimary,
                enabled = primaryEnabled,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 26.dp, vertical = 12.dp),
            ) { Text(label) }
        }
    }
}

private fun installedLabel(install: ExistingInstall): String = buildString {
    append(install.version ?: "unknown version")
    install.commit?.takeIf { it.isNotBlank() }?.let { append("-$it") }
}

private fun samePath(a: String, b: String): Boolean =
    a.trim().trimEnd('\\', '/').equals(b.trim().trimEnd('\\', '/'), ignoreCase = true)

private fun copyText(text: String) {
    runCatching {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
    }
}

private fun prereqVersion(prereq: Prereq, path: String): String? = runCatching {
    val executable = when (prereq) {
        Prereq.Java -> File(path).let { file ->
            File(file.parentFile, "java.exe").takeIf(File::isFile)?.absolutePath ?: path
        }

        else -> path
    }
    val command = when (prereq) {
        Prereq.Java -> listOf(executable, "-version")
        Prereq.Python -> listOf(executable, "--version")
        Prereq.Ffmpeg -> listOf(executable, "-version")
    }
    val process = ProcessBuilder(command).redirectErrorStream(true).start()
    val text = process.inputStream.bufferedReader().use { it.readText().take(4000) }
    if (!process.waitFor(4, TimeUnit.SECONDS)) process.destroyForcibly()
    val first = text.lineSequence().firstOrNull { it.isNotBlank() } ?: return@runCatching null
    when (prereq) {
        Prereq.Java -> Regex("\"([^\"]+)\"").find(first)?.groupValues?.get(1)
        Prereq.Python -> first.trim().removePrefix("Python ").substringBefore(' ').trim().ifBlank { null }
        Prereq.Ffmpeg -> Regex("ffmpeg version (\\S+)").find(first)
            ?.groupValues?.get(1)?.substringBefore('-')
    }
}.getOrNull()

private fun formatSize(bytes: Long): String = when {
    bytes <= 0 -> ""
    bytes >= 1L shl 30 -> String.format("%.1f GB", bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> "${Math.round(bytes / (1L shl 20).toDouble())} MB"
    else -> "${bytes / 1024} KB"
}

private fun validateFolders(installPath: String, downloadPath: String): String? {
    prepareInstallDir(installPath)?.let { return it }
    if (downloadPath.isBlank()) return "Choose a folder for your downloads."
    val install = installPath.trim().let(::File)
    val download = downloadPath.trim().let(::File)
    val installCanonical = runCatching { install.canonicalFile }.getOrDefault(install.absoluteFile)
    val downloadCanonical = runCatching { download.canonicalFile }.getOrDefault(download.absoluteFile)
    if (downloadCanonical.toPath().startsWith(installCanonical.toPath())) {
        return "Choose a download folder outside the app folder, or updates would remove your songs."
    }
    return try {
        download.mkdirs()
        val probe = File(download, ".spowlo-write-test")
        probe.writeText("ok")
        probe.delete()
        null
    } catch (error: Exception) {
        "Can't save songs to ${download.path}: ${error.message}"
    }
}

private fun prepareInstallDir(path: String): String? {
    if (path.isBlank()) return "Choose a folder."
    val dir = path.trim().let(::File)
    return try {
        dir.mkdirs()
        val probe = File(dir, ".spowlo-write-test")
        probe.writeText("ok")
        probe.delete()
        null
    } catch (error: Exception) {
        "Can't write to ${dir.path}: ${error.message}"
    }
}

private fun chooseDirectory(window: java.awt.Window, current: String): String? {
    val chooser = JFileChooser(current).apply {
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        isAcceptAllFileFilterUsed = false
        dialogTitle = "Choose folder"
    }
    return if (chooser.showOpenDialog(window) == JFileChooser.APPROVE_OPTION) {
        chooser.selectedFile?.absolutePath
    } else {
        null
    }
}
