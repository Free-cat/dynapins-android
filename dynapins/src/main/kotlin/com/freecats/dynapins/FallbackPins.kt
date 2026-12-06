package com.freecats.dynapins

import android.content.Context
import org.json.JSONObject

/**
 * Bundled fallback pins: a JSON object mapping a configured domain or wildcard pattern to a compact
 * JWS string (`{ "api.example.com": "eyJ...", "*.cdn.example.com": "eyJ..." }`). Every token is
 * verified before its pins are trusted, so a tampered/expired file fails closed.
 */
internal class FallbackPins(private val loader: () -> Map<String, String>?) {

    fun jws(domain: String): String? {
        val document = loader() ?: return null
        val key = normalize(domain)
        document[key]?.let { return it }
        for ((pattern, jws) in document) {
            if (!pattern.startsWith("*.")) continue
            val suffix = pattern.substring(2)
            if (suffix.isEmpty() || !key.endsWith(".$suffix")) continue
            val prefix = key.dropLast(suffix.length + 1)
            if (prefix.isNotEmpty() && !prefix.contains(".")) return jws
        }
        return null
    }

    private fun normalize(d: String): String = d.trim().lowercase().trimEnd('.')
}

/** Reads `PinsFallback.json` from the app assets, or `null` when absent/unreadable. */
internal fun loadFallbackFromAssets(context: Context): Map<String, String>? = try {
    val text = context.assets.open("PinsFallback.json").bufferedReader().use { it.readText() }
    val json = JSONObject(text)
    val result = HashMap<String, String>()
    for (key in json.keys()) {
        val jws = json.optString(key, "")
        if (key.isNotBlank() && jws.isNotBlank()) result[key.trim().lowercase().trimEnd('.')] = jws
    }
    result
} catch (_: Exception) {
    null
}
