package com.freecats.dynapins

import android.content.Context

/**
 * Persistence for verified pin sets. Only the signed **JWS** is stored; every read re-verifies it,
 * so a tampered store cannot inject pins without the signing key.
 */
internal interface PinsetStore {
    fun save(domain: String, jws: String)
    fun load(domain: String): String?
    fun delete(domain: String)
    fun allDomains(): Set<String>
}

internal class SharedPreferencesPinsetStore(context: Context) : PinsetStore {
    private val prefs = context.applicationContext
        .getSharedPreferences("com.freecats.dynapins.pinsets", Context.MODE_PRIVATE)

    override fun save(domain: String, jws: String) {
        prefs.edit().putString(normalize(domain), jws).apply()
    }

    override fun load(domain: String): String? = prefs.getString(normalize(domain), null)

    override fun delete(domain: String) {
        prefs.edit().remove(normalize(domain)).apply()
    }

    override fun allDomains(): Set<String> = prefs.all.keys

    private fun normalize(d: String): String = d.trim().lowercase().trimEnd('.')
}

/** In-memory store for tests and previews. */
internal class InMemoryPinsetStore : PinsetStore {
    private val map = java.util.concurrent.ConcurrentHashMap<String, String>()

    override fun save(domain: String, jws: String) {
        map[normalize(domain)] = jws
    }

    override fun load(domain: String): String? = map[normalize(domain)]

    override fun delete(domain: String) {
        map.remove(normalize(domain))
    }

    override fun allDomains(): Set<String> = map.keys

    private fun normalize(d: String): String = d.trim().lowercase().trimEnd('.')
}
