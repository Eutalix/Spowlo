package com.bobbyesp.spowlo

import android.util.Log as AndroidLog
import com.bobbyesp.core.CoreStorage
import com.bobbyesp.core.KeyValueStore
import com.bobbyesp.core.Log
import com.tencent.mmkv.MMKV

/** Wires `:core` logging and storage to Android. */
object AppCore {

    fun init(debug: Boolean) {
        Log.debugEnabled = debug
        Log.sink = Log.Sink { level, tag, message, throwable ->
            when (level) {
                Log.Level.DEBUG -> AndroidLog.d(tag, message)
                Log.Level.INFO -> AndroidLog.i(tag, message)
                Log.Level.WARN -> AndroidLog.w(tag, message, throwable)
                Log.Level.ERROR -> AndroidLog.e(tag, message, throwable)
            }
        }
        CoreStorage.store = MmkvStore(MMKV.defaultMMKV())
    }

    private class MmkvStore(private val kv: MMKV) : KeyValueStore {
        override fun getString(key: String): String? = kv.decodeString(key)
        override fun putString(key: String, value: String?) {
            kv.encode(key, value)
        }

        override fun getLong(key: String): Long = kv.decodeLong(key, 0L)
        override fun putLong(key: String, value: Long) {
            kv.encode(key, value)
        }
    }
}
