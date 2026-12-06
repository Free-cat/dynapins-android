package com.freecats.dynapins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ConfigurationTest {

    private fun config(domains: List<String>) = Configuration(
        signingPublicKeys = listOf("MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE"),
        serviceUrl = "https://pins.example.com/v1/pins",
        domains = domains,
    )

    @Test
    fun acceptsConcreteHosts() {
        val config = config(listOf("api.example.com", "cdn.example.com"))
        assertEquals(2, config.domains.size)
    }

    @Test
    fun rejectsWildcardHosts() {
        assertThrows(IllegalArgumentException::class.java) {
            config(listOf("*.example.com"))
        }
    }

    @Test
    fun rejectsEmptyInputs() {
        assertThrows(IllegalArgumentException::class.java) {
            Configuration(emptyList(), "https://pins.example.com/v1/pins", listOf("api.example.com"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            Configuration(listOf("key"), "https://pins.example.com/v1/pins", emptyList())
        }
    }
}
