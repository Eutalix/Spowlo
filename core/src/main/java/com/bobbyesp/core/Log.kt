package com.bobbyesp.core

object Log {

    enum class Level { DEBUG, INFO, WARN, ERROR }

    fun interface Sink {
        fun log(level: Level, tag: String, message: String, throwable: Throwable?)
    }

    @Volatile
    var sink: Sink = Sink { level, tag, message, throwable ->
        System.err.println("${level.name.first()}/$tag: $message")
        throwable?.printStackTrace()
    }

    @Volatile
    var debugEnabled: Boolean = false

    fun d(tag: String, message: String) {
        if (debugEnabled) sink.log(Level.DEBUG, tag, message, null)
    }

    fun i(tag: String, message: String) = sink.log(Level.INFO, tag, message, null)

    fun w(tag: String, message: String, throwable: Throwable? = null) =
        sink.log(Level.WARN, tag, message, throwable)

    fun e(tag: String, message: String, throwable: Throwable? = null) =
        sink.log(Level.ERROR, tag, message, throwable)
}
