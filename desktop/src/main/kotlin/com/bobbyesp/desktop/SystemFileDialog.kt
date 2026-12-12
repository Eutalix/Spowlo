package com.bobbyesp.desktop

import com.bobbyesp.core.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.annotations.DBusInterfaceName
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.interfaces.DBusInterface
import org.freedesktop.dbus.interfaces.DBusSigHandler
import org.freedesktop.dbus.matchrules.DBusMatchRuleBuilder
import org.freedesktop.dbus.messages.DBusSignal
import org.freedesktop.dbus.types.UInt32
import org.freedesktop.dbus.types.Variant
import java.io.File
import java.net.URI
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import javax.swing.JFileChooser
import javax.swing.SwingUtilities

@DBusInterfaceName("org.freedesktop.portal.FileChooser")
private interface PortalFileChooser : DBusInterface {
    fun OpenFile(parentWindow: String, title: String, options: Map<String, Variant<*>>): DBusPath
    fun SaveFile(parentWindow: String, title: String, options: Map<String, Variant<*>>): DBusPath
}

@DBusInterfaceName("org.freedesktop.portal.Request")
private interface PortalRequest : DBusInterface {
    class Response(
        path: String,
        val code: UInt32,
        val results: Map<String, Variant<*>>,
    ) : DBusSignal(path, code, results)
}

object SystemFileDialog {
    private const val BUS = "org.freedesktop.portal.Desktop"
    private const val OBJECT = "/org/freedesktop/portal/desktop"

    suspend fun open(title: String, initial: String? = null, directory: Boolean = false): File? =
        withContext(Dispatchers.IO) {
            if (DesktopConfig.isWindows) return@withContext fallback(title, initial, directory, save = false)
            val portal = runCatching { portalDialog(title, initial, directory, save = false) }
            if (portal.isSuccess) {
                portal.getOrNull()
            } else {
                Log.w("FileDialog", "XDG portal unavailable: ${portal.exceptionOrNull()?.message}")
                fallback(title, initial, directory, save = false)
            }
        }

    suspend fun save(title: String, initial: String? = null): File? =
        withContext(Dispatchers.IO) {
            if (DesktopConfig.isWindows) return@withContext fallback(title, initial, directory = false, save = true)
            val portal = runCatching { portalDialog(title, initial, save = true) }
            if (portal.isSuccess) {
                portal.getOrNull()
            } else {
                Log.w("FileDialog", "XDG portal unavailable: ${portal.exceptionOrNull()?.message}")
                fallback(title, initial, directory = false, save = true)
            }
        }

    private fun portalDialog(
        title: String,
        initial: String?,
        directory: Boolean = false,
        save: Boolean,
    ): File? {
        DBusConnectionBuilder.forSessionBus().build().use { connection ->
            val token = "spowlo_" + UUID.randomUUID().toString().replace("-", "")
            val unique = connection.uniqueName.removePrefix(":").replace('.', '_')
            val expected = "/org/freedesktop/portal/desktop/request/$unique/$token"
            val responses = ArrayBlockingQueue<PortalRequest.Response>(1)
            val handler = DBusSigHandler<PortalRequest.Response> { signal -> responses.offer(signal) }
            fun listen(path: String) {
                connection.addSigHandler(
                    DBusMatchRuleBuilder.create()
                        .withType(PortalRequest.Response::class.java)
                        .withPath(path)
                        .build(),
                    handler,
                )
            }
            listen(expected)

            val file = initial?.takeIf(String::isNotBlank)?.let(::File)
            val options = buildMap<String, Variant<*>> {
                put("handle_token", Variant(token, "s"))
                put("modal", Variant(true, "b"))
                if (save) {
                    put("current_name", Variant(file?.name ?: "export", "s"))
                    file?.parentFile?.let { put("current_folder", Variant(folderBytes(it), "ay")) }
                } else {
                    put("directory", Variant(directory, "b"))
                    file?.let { put("current_folder", Variant(folderBytes(if (it.isDirectory) it else it.parentFile), "ay")) }
                }
            }

            val chooser = connection.getRemoteObject(BUS, OBJECT, PortalFileChooser::class.java, false)
            val handle = if (save) chooser.SaveFile("", title, options) else chooser.OpenFile("", title, options)
            if (handle.path != expected) {
                listen(handle.path)
            }

            val response = responses.poll(30, TimeUnit.MINUTES) ?: return null
            if (response.code.toInt() != 0) return null
            val uri = (response.results["uris"]?.value as? List<*>)?.firstOrNull() as? String
            return uri?.let { runCatching { File(URI(it)) }.getOrNull() }
        }
    }

    private fun folderBytes(folder: File?): ByteArray =
        ((folder?.absolutePath ?: DesktopConfig.defaultDownloadDir.absolutePath) + "\u0000").toByteArray()

    private fun fallback(title: String, initial: String?, directory: Boolean, save: Boolean): File? {
        var result: File? = null
        SwingUtilities.invokeAndWait {
            val chooser = JFileChooser().apply {
                dialogTitle = title
                fileSelectionMode = if (directory) JFileChooser.DIRECTORIES_ONLY else JFileChooser.FILES_ONLY
                initial?.takeIf(String::isNotBlank)?.let {
                    val file = File(it)
                    if (save) {
                        selectedFile = file
                        currentDirectory = file.parentFile
                    } else {
                        currentDirectory = if (file.isDirectory) file else file.parentFile
                    }
                }
            }
            val outcome = if (save) chooser.showSaveDialog(null) else chooser.showOpenDialog(null)
            if (outcome == JFileChooser.APPROVE_OPTION) result = chooser.selectedFile
        }
        return result
    }
}
