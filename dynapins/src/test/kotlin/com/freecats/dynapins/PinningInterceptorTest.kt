package com.freecats.dynapins

import java.util.concurrent.TimeUnit
import okhttp3.Handshake
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * End-to-end tests for the security gate: a real TLS handshake against MockWebServer plus the
 * network [PinningInterceptor].
 */
class PinningInterceptorTest {

    private lateinit var server: MockWebServer
    private lateinit var certificates: HandshakeCertificates
    private lateinit var leafPin: String

    private val events = mutableListOf<PinningEvent>()
    private var refreshRequests = 0
    private var observedHandshake: Handshake? = null

    @Before
    fun setUp() {
        val leaf = HeldCertificate.Builder()
            .commonName("localhost")
            .addSubjectAlternativeName("localhost")
            .build()
        certificates = HandshakeCertificates.Builder()
            .heldCertificate(leaf)
            .addTrustedCertificate(leaf.certificate)
            .build()
        leafPin = Spki.pin(leaf.certificate)

        server = MockWebServer()
        server.useHttps(certificates.sslSocketFactory(), false)
        server.start()
        server.enqueue(MockResponse().setBody("ok"))
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun matchingLeafPinSucceeds() {
        val client = client(setOf(leafPin))

        assertEquals(200, execute(client))

        assertEquals(listOf<PinningEvent>(PinningEvent.Success("localhost")), events)
        // Success requires a non-null handshake inside the interceptor, which only a network
        // interceptor sees; the probe below observes the same connection.
        assertNotNull("interceptor must run as a network interceptor", observedHandshake)
        assertEquals(0, refreshRequests)
    }

    @Test
    fun mismatchingPinFailsClosedAndRequestsRefresh() {
        val client = client(setOf(Spki.pin(byteArrayOf(1, 2, 3))))

        assertThrows(PinningException::class.java) { execute(client) }

        assertEquals(
            listOf<PinningEvent>(PinningEvent.Failure("localhost", PinningFailureReason.PIN_MISMATCH)),
            events,
        )
        assertEquals(1, refreshRequests)
    }

    @Test
    fun missingPinsetFailsClosedAndRequestsRefresh() {
        val client = client(pins = null)

        assertThrows(PinningException::class.java) { execute(client) }

        assertEquals(
            listOf<PinningEvent>(PinningEvent.Failure("localhost", PinningFailureReason.NO_PINSET)),
            events,
        )
        assertEquals(1, refreshRequests)
    }

    @Test
    fun cleartextForConfiguredHostFailsClosed() {
        val plaintext = MockWebServer()
        plaintext.start()
        plaintext.enqueue(MockResponse().setBody("ok"))
        try {
            val client = client(setOf(leafPin))

            assertThrows(PinningException::class.java) {
                execute(client, plaintext.url("/").toString())
            }

            assertEquals(
                listOf<PinningEvent>(PinningEvent.Failure("localhost", PinningFailureReason.TLS_FAILURE)),
                events,
            )
            assertEquals("a missing handshake cannot be fixed by a refresh", 0, refreshRequests)
        } finally {
            plaintext.shutdown()
        }
    }

    @Test
    fun unconfiguredHostProceedsWithoutEvent() {
        val client = client(pins = null, domains = setOf("example.com"))

        assertEquals(200, execute(client))

        assertTrue(events.isEmpty())
        assertEquals(0, refreshRequests)
    }

    private fun client(
        pins: Set<String>?,
        domains: Set<String> = setOf("localhost"),
    ): OkHttpClient = OkHttpClient.Builder()
        .sslSocketFactory(certificates.sslSocketFactory(), certificates.trustManager)
        // One interceptor pass per call keeps the callback counts deterministic.
        .retryOnConnectionFailure(false)
        .addNetworkInterceptor(
            PinningInterceptor(
                policy = PinningPolicy(domains),
                pinsetProvider = { pins },
                observeOnly = { false },
                onEvent = { events += it },
                onRefreshNeeded = { refreshRequests++ },
            ),
        )
        .addNetworkInterceptor { chain ->
            observedHandshake = chain.connection()?.handshake()
            chain.proceed(chain.request())
        }
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    private fun execute(
        client: OkHttpClient,
        url: String = server.url("/").toString(),
    ): Int = client.newCall(Request.Builder().url(url).build()).execute().use { it.code }
}
