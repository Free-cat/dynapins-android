package com.freecats.dynapins

/** Matches hosts against configured domains and wildcard patterns. */
internal class PinningPolicy(patterns: Set<String>) {

    private val patterns: Set<String> = patterns.map { normalize(it) }.toSet()

    /** The configured pattern matching [host], or `null` when the host is not pinned. */
    fun match(host: String): String? {
        val h = normalize(host)
        if (patterns.contains(h)) return h
        for (pattern in patterns) {
            if (!pattern.startsWith("*.")) continue
            val suffix = pattern.substring(2)
            if (suffix.isEmpty() || !h.endsWith(".$suffix")) continue
            val prefix = h.dropLast(suffix.length + 1)
            if (prefix.isNotEmpty() && !prefix.contains(".")) return pattern
        }
        return null
    }

    private fun normalize(d: String): String = d.trim().lowercase().trimEnd('.')
}
