package com.bobbyesp.desktop

import com.bobbyesp.core.Log
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions

internal sealed interface InstanceMessage {
    data class Open(val value: String) : InstanceMessage
    data object Focus : InstanceMessage
}

internal class SingleInstance {
    private val socket = File(DesktopConfig.runtimeDir, "instance.sock")
    private val lockFile = File(DesktopConfig.runtimeDir, "instance.lock")
    private val pidFile = File(DesktopConfig.runtimeDir, "instance.pid")
    private val channel = Channel<InstanceMessage>(Channel.UNLIMITED)
    private var lockChannel: FileChannel? = null
    private var lock: FileLock? = null

    val messages: ReceiveChannel<InstanceMessage> = channel

    fun start(args: Array<String>): Boolean {
        DesktopConfig.runtimeDir.mkdirs()
        val fileChannel = FileChannel.open(
            lockFile.toPath(),
            StandardOpenOption.CREATE,
            StandardOpenOption.WRITE,
        )
        val acquired = runCatching { fileChannel.tryLock() }.getOrNull()
        if (acquired == null) {
            fileChannel.close()
            forward(args)
            return false
        }
        lockChannel = fileChannel
        lock = acquired
        runCatching { pidFile.writeText(ProcessHandle.current().pid().toString()) }
        Runtime.getRuntime().addShutdownHook(Thread { runCatching { pidFile.delete() } })
        val server = runCatching { serve() }.getOrNull()
        if (server == null) {
            Log.w("SingleInstance", "Could not start the instance socket")
            return true
        }
        firstArg(args)?.let { channel.trySend(InstanceMessage.Open(it)) }
        return true
    }

    private fun serve(): ServerSocketChannel {
        Files.deleteIfExists(socket.toPath())
        val server = ServerSocketChannel.open(StandardProtocolFamily.UNIX)
        server.bind(UnixDomainSocketAddress.of(socket.toPath()))
        runCatching {
            Files.setPosixFilePermissions(
                socket.toPath(),
                PosixFilePermissions.fromString("rw-------"),
            )
        }
        Runtime.getRuntime().addShutdownHook(Thread {
            runCatching { server.close() }
            runCatching { Files.deleteIfExists(socket.toPath()) }
        })
        Thread({ accept(server) }, "spowlo-instance").apply {
            isDaemon = true
            start()
        }
        return server
    }

    private fun accept(server: ServerSocketChannel) {
        while (server.isOpen) {
            val client = runCatching { server.accept() }.getOrNull() ?: break
            runCatching {
                client.use { connection ->
                    val text = read(connection)
                    if (text.isBlank() || text == "focus") {
                        channel.trySend(InstanceMessage.Focus)
                    } else {
                        text.lineSequence()
                            .filter { it.isNotBlank() }
                            .forEach { channel.trySend(InstanceMessage.Open(it)) }
                    }
                }
            }
        }
    }

    private fun read(connection: SocketChannel): String {
        val buffer = ByteBuffer.allocate(8 * 1024)
        val output = ByteArrayOutputStream()
        while (connection.read(buffer) > 0) {
            buffer.flip()
            val bytes = ByteArray(buffer.remaining())
            buffer.get(bytes)
            output.write(bytes)
            buffer.clear()
        }
        return output.toString(Charsets.UTF_8.name()).trim()
    }

    private fun forward(args: Array<String>) {
        val payload = firstArg(args) ?: "focus"
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            val sent = runCatching {
                SocketChannel.open(UnixDomainSocketAddress.of(socket.toPath())).use { connection ->
                    connection.write(ByteBuffer.wrap(payload.toByteArray()))
                }
                true
            }.getOrDefault(false)
            if (sent) return
            Thread.sleep(100)
        }
    }

    private fun firstArg(args: Array<String>): String? =
        args.firstOrNull { it.isNotBlank() && !it.startsWith("-") }
}
