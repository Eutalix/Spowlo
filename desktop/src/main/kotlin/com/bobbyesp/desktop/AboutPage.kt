package com.bobbyesp.desktop

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.bobbyesp.spowlo.resources.Res
import com.bobbyesp.spowlo.resources.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

private const val SPOWLO_REPO = "https://github.com/Eutalix/Spowlo"

@Composable
fun AboutPage(status: SpotDLRuntime.Status, onBack: () -> Unit) {
    val scroll = rememberScrollState()

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back))
            }
            Text(stringResource(Res.string.about), style = MaterialTheme.typography.titleMedium)
        }

        Box(Modifier.weight(1f)) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(scroll),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 860.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(top = 8.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    HeroCard(status)

                    AboutSectionTitle(stringResource(Res.string.head_developer))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LeadCard(
                            modifier = Modifier.weight(1f),
                            name = "BobbyESP",
                            role = "Original creator",
                            avatarUrl = "https://avatars.githubusercontent.com/u/60316747",
                            profileUrl = "https://github.com/BobbyESP",
                        )
                        LeadCard(
                            modifier = Modifier.weight(1f),
                            name = "Eutalix",
                            role = "Maintainer",
                            avatarUrl = "https://github.com/Eutalix.png",
                            profileUrl = "https://github.com/Eutalix",
                        )
                        LeadCard(
                            modifier = Modifier.weight(1f),
                            name = "SomeRedstone",
                            role = "Maintainer",
                            avatarUrl = "https://github.com/SomeRedstone.png",
                            profileUrl = "https://github.com/SomeRedstone",
                        )
                    }

                    ContributorsSection()
                    LinksSection()

                    SettingsSection(stringResource(Res.string.app_name)) {
                        SettingsRow(
                            title = "spotDL",
                            description = "The engine behind Spowlo",
                            onClick = { openExternal("https://github.com/spotDL/spotify-downloader") },
                        ) { ExternalIcon() }
                        SettingsRow(
                            title = stringResource(Res.string.application_data),
                            onClick = { openFolder(DesktopConfig.dataDir.absolutePath) },
                        ) {
                            Icon(
                                Icons.Outlined.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            ColumnScrollbar(scroll, Modifier.align(Alignment.CenterEnd))
        }
    }
}

@Composable
private fun HeroCard(status: SpotDLRuntime.Status) {
    val icon = remember { loadAppIcon() }
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }

    SurfaceCard(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Image(
                    bitmap = icon,
                    contentDescription = null,
                    modifier = Modifier.size(72.dp).clip(RoundedCornerShape(18.dp)),
                )
                Spacer(Modifier.width(18.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(Res.string.app_name), style = MaterialTheme.typography.headlineSmall)
                Text(
                    BuildInfo.VERSION_NAME,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                TextButton(
                    onClick = {
                        scope.launch {
                            val report = withContext(Dispatchers.IO) { versionReport(status) }
                            clipboard.setText(AnnotatedString(report))
                            copied = true
                            delay(1600)
                            copied = false
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 0.dp),
                ) {
                    Text(
                        if (copied) stringResource(Res.string.copied_to_clipboard)
                        else stringResource(Res.string.copy_version_info)
                    )
                }
            }
        }
    }
}

@Composable
private fun AboutSectionTitle(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        letterSpacing = 1.2.sp,
        modifier = Modifier.padding(start = 4.dp),
    )
}

@Composable
private fun LeadCard(
    modifier: Modifier,
    name: String,
    role: String,
    avatarUrl: String,
    profileUrl: String,
) {
    SurfaceCard(modifier) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AsyncImage(
                model = avatarUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(80.dp).clip(CircleShape),
            )
            Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                role,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = { openExternal(profileUrl) }) {
                Text(stringResource(Res.string.github))
            }
        }
    }
}

private data class Contributor(
    val name: String,
    val description: String,
    val avatarUrl: String,
    val linkUrl: String? = null,
)

@Composable
private fun ContributorsSection() {
    val contributors = listOf(
        Contributor(
            "xnetcat",
            "The main developer of the Python spotDL library",
            "https://avatars.githubusercontent.com/u/42355410",
            "https://github.com/xnetcat",
        ),
        Contributor(
            "decipher",
            "A nice artist that created our logo!",
            "https://i.ibb.co/Y8G4SZg/image.png",
            "https://t.me/decipher3114",
        ),
        Contributor(
            "Wolf 🐺",
            "The best app tester and helper! Thanks for your HUGE help!",
            "https://i.ibb.co/3zzdbq7/wolf-avatar.png",
        ),
        Contributor(
            "JunkFood02",
            "The Seal's app creator! Without him, this app wouldn't exist!",
            "https://avatars.githubusercontent.com/u/69683722",
            "https://github.com/JunkFood02",
        ),
        Contributor(
            "Katoka",
            "The app name creator! Nice words game hahah",
            "https://i.ibb.co/kMXk6X6/STK-20230214-WA0124.webp",
        ),
    )

    SettingsSection(stringResource(Res.string.contributors)) {
        contributors.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { contributor ->
                    ContributorRow(Modifier.weight(1f), contributor)
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ContributorRow(modifier: Modifier, contributor: Contributor) {
    Row(
        modifier = modifier
            .then(
                if (contributor.linkUrl != null) {
                    Modifier.clickable { openExternal(contributor.linkUrl) }
                } else {
                    Modifier
                }
            )
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = contributor.avatarUrl,
            contentDescription = stringResource(Res.string.contributor_avatar),
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(44.dp).clip(CircleShape),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                contributor.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                contributor.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (contributor.linkUrl != null) {
            Spacer(Modifier.width(12.dp))
            ExternalIcon()
        }
    }
}

@Composable
private fun LinksSection() {
    SettingsSection(stringResource(Res.string.about_links)) {
        SettingsRow(
            title = stringResource(Res.string.telegram_channel),
            description = stringResource(Res.string.join_telegram_channel),
            onClick = { openExternal("https://t.me/spowlo_chatroom") },
        ) { ExternalIcon() }
        SettingsRow(
            title = stringResource(Res.string.source_code),
            description = stringResource(Res.string.check_source_code),
            onClick = { openExternal(SPOWLO_REPO) },
        ) { ExternalIcon() }
        SettingsRow(
            title = stringResource(Res.string.report_issue),
            description = stringResource(Res.string.report_issue_description),
            onClick = { openExternal("$SPOWLO_REPO/issues/new") },
        ) { ExternalIcon() }
        SettingsRow(
            title = stringResource(Res.string.feature_request),
            description = stringResource(Res.string.feature_request_description),
            onClick = { openExternal("$SPOWLO_REPO/issues/new") },
        ) { ExternalIcon() }
    }
}

@Composable
private fun ExternalIcon() {
    Icon(
        Icons.AutoMirrored.Outlined.OpenInNew,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun loadAppIcon(): ImageBitmap? = runCatching {
    val stream = ClassLoader.getSystemResourceAsStream("icon.png")
        ?: Thread.currentThread().contextClassLoader?.getResourceAsStream("icon.png")
        ?: ClassLoader.getSystemClassLoader().getResourceAsStream("icon.png")
    stream?.use { loadImageBitmap(it) }
}.getOrNull()

private fun versionReport(status: SpotDLRuntime.Status): String = buildString {
    append("App version: ${BuildInfo.VERSION_NAME}\n")
    append(
        "OS: ${System.getProperty("os.name")} ${System.getProperty("os.version")} " +
            "(${System.getProperty("os.arch")})\n"
    )
    append("Java: ${System.getProperty("java.version")} (${System.getProperty("java.home")})\n")
    append("Python: ${commandVersion(status.python, "-V")}\n")
    append("ffmpeg: ${commandVersion(status.ffmpeg, "-version")}\n")
    append("Dependencies:\n")
    dependencyVersions(status.python).forEach { line -> append("  $line\n") }
}

private fun commandVersion(path: String?, arg: String): String {
    if (path == null) return "not found"
    val line = runCatching {
        val process = ProcessBuilder(path, arg).redirectErrorStream(true).start()
        process.inputStream.bufferedReader().use { it.readLine() }
    }.getOrNull() ?: return "$path (unknown version)"
    return "$line ($path)"
}

private fun dependencyVersions(python: String?): List<String> {
    if (python == null) return listOf("not installed")
    val output = runCatching {
        val process = ProcessBuilder(python, "-m", "pip", "freeze").redirectErrorStream(true).start()
        process.inputStream.bufferedReader().use { it.readText() }
    }.getOrNull()
    return output
        ?.lineSequence()
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        ?.sorted()
        ?.toList()
        .orEmpty()
        .ifEmpty { listOf("not installed") }
}
