package com.bobbyesp.core

interface KeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String?)
    fun getLong(key: String): Long
    fun putLong(key: String, value: Long)
}

object CoreStorage {
    @Volatile
    var store: KeyValueStore = InMemoryStore()

    fun getString(key: String): String? = store.getString(key)
    fun putString(key: String, value: String?) = store.putString(key, value)
    fun getLong(key: String): Long = store.getLong(key)
    fun putLong(key: String, value: Long) = store.putLong(key, value)

    private class InMemoryStore : KeyValueStore {
        private val values = HashMap<String, Any?>()

        override fun getString(key: String): String? = values[key] as? String
        override fun putString(key: String, value: String?) {
            values[key] = value
        }

        override fun getLong(key: String): Long = values[key] as? Long ?: 0L
        override fun putLong(key: String, value: Long) {
            values[key] = value
        }
    }
}
