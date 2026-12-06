package com.freecats.dynapins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PinningPolicyTest {

    @Test
    fun exactMatchIsCaseAndDotInsensitive() {
        val policy = PinningPolicy(setOf("api.example.com"))
        assertEquals("api.example.com", policy.match("Api.Example.com."))
    }

    @Test
    fun wildcardMatchesExactlyOneExtraLabel() {
        val policy = PinningPolicy(setOf("*.example.com"))
        assertEquals("*.example.com", policy.match("api.example.com"))
        assertNull(policy.match("example.com"))
        assertNull(policy.match("a.b.example.com"))
        assertNull(policy.match("notexample.com"))
    }

    @Test
    fun unconfiguredHostReturnsNull() {
        val policy = PinningPolicy(setOf("api.example.com"))
        assertNull(policy.match("other.com"))
    }
}
