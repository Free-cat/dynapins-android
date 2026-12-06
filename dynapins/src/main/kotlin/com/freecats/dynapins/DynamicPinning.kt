package com.freecats.dynapins

import android.content.Context
import android.util.Log
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Entry point for the Dynapins Android SDK.
 *
 * Call [initialize] once, then use [session] to get an [OkHttpClient] that pins configured domains
 * by SPKI. Pins are fetched as signed JWS, verified, persisted (JWS at rest) and refreshed.
 *
 * In-memory pins are expiry-aware: an expired entry yields no pins, so a configured host fails
 * closed rather than being authorized by a stale set. Pins are refreshed shortly before expiry
 * and after a pinning failure, and concurrent refresh requests are coalesced into one run.
 */
object DynamicPinning {

    private val lock = Any()
    private val executor = Executors.newSingleThreadExecutor()

    /**
     * Shared client for pin fetches. One instance is reused by every refresh (and never closed)
     * so repeated runs share connections and timeouts instead of leaking a client per run.
     */
    private val fetchClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(FETCH_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(FETCH_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(FETCH_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    @Volatile private var config: Configuration? = null
    @Volatile private var lifecycle: PinsetLifecycle? = null
    @Volatile private var pinningClient: OkHttpClient? = null
    @Volatile private var observeOnly = false
    @Volatile private var handler: ((PinningEvent) -> Unit)? = null

    /** Epoch seconds of the last refresh that fetched at least one pinset. */
    @Volatile private var lastRefreshAt: Long? = null

    /** Verified pins per normalized domain, gated by their JWS expiry. */
    private val pinsByPattern = ConcurrentHashMap<String, CachedPins>()

    // Refresh coalescing: at most one run is queued or in flight. A refresh() call made while a
    // run is active is merged into it and its completion receives that run's result, instead of
    // queueing a duplicate fetch. This bounds work during startup bursts and pin failures.
    private val refreshLock = Any()
    private var refreshActive = false
    private val pendingCompletions = mutableListOf<(success: Int, failure: Int) -> Unit>()

    fun initialize(context: Context, configuration: Configuration) {
        synchronized(lock) {
            if (config != null) {
                Log.w(TAG, "initialize() called more than once; ignoring")
                return
            }
            config = configuration
        }

        val appContext = context.applicationContext
        val store = SharedPreferencesPinsetStore(appContext)
        val crypto = CryptoService()
        val lc = PinsetLifecycle(store, crypto, configuration.signingPublicKeys)
        lifecycle = lc

        // Bootstrap from verified stored pinsets, then the bundled fallback.
        for (domain in configuration.domains) {
            lc.verifiedPinset(domain)?.let { remember(domain, it) }
        }
        val fallback = FallbackPins { loadFallbackFromAssets(appContext) }
        for (domain in configuration.domains) {
            val key = normalize(domain)
            if (pinsByPattern.containsKey(key)) continue
            val jws = fallback.jws(key) ?: continue
            // The bundled fallback is applied to memory only: it is never persisted and never
            // lowers the anti-rollback marker, so an older bundled set can still rescue an
            // offline cold start after a newer stored set has expired.
            val pinset = lc.verifiedFallback(key, jws) ?: continue
            remember(key, pinset)
        }

        val policy = PinningPolicy(configuration.domains.toSet())
        configuration.serviceUrl.toHttpUrlOrNull()?.host?.let { host ->
            if (policy.match(host) != null) {
                Log.w(
                    TAG,
                    "serviceUrl host '$host' is also a protected domain; use a separate " +
                        "domain so TLS connection reuse cannot bypass pinning",
                )
            }
        }
        pinningClient = OkHttpClient.Builder()
            .addNetworkInterceptor(
                PinningInterceptor(
                    policy = policy,
                    pinsetProvider = { pattern -> pinsValidAt(pinsByPattern[pattern], now()) },
                    observeOnly = { observeOnly },
                    onEvent = { event -> handler?.invoke(event) },
                    onRefreshNeeded = { refresh() },
                ),
            )
            .build()

        refresh(null)
    }

    /** The pinned OkHttp client. Requires [initialize]. */
    fun session(): OkHttpClient {
        val client = pinningClient
            ?: error("DynamicPinning.initialize() must be called before session()")
        // Refresh in the background when pins are missing, expired, or about to expire. The
        // client is returned immediately; the next request uses whatever pins are available now.
        if (needsRefresh()) refresh()
        return client
    }

    /**
     * Re-fetches and re-verifies pins for all configured domains.
     *
     * Runs are coalesced: at most one refresh is queued or in flight. A call made while a run is
     * active is merged into that run, and its [completion] is invoked with that run's result
     * rather than starting another fetch.
     */
    fun refresh(completion: ((success: Int, failure: Int) -> Unit)? = null) {
        synchronized(refreshLock) {
            completion?.let { pendingCompletions += it }
            if (refreshActive) return
            refreshActive = true
        }
        executor.execute { runRefresh() }
    }

    /** Optional observability hook. Called on the OkHttp network thread. */
    fun setObservabilityHandler(handler: ((PinningEvent) -> Unit)?) {
        this.handler = handler
    }

    /** Observe-only is a debug-only mode; ignored in release builds. */
    fun setObserveOnly(enabled: Boolean) {
        if (BuildConfig.DEBUG) {
            observeOnly = enabled
        } else {
            Log.w(TAG, "observe-only is a debug-only mode; ignoring in release")
        }
    }

    /** True when any configured domain has no pins, expired pins, or pins near expiry. */
    internal fun needsRefresh(): Boolean {
        val cfg = config ?: return false
        val now = now()
        if (periodicRefreshDue(lastRefreshAt, now)) return true
        return cfg.domains.any { needsRefresh(pinsByPattern[normalize(it)], now) }
    }

    private fun runRefresh() {
        val result = try {
            doRefresh()
        } catch (e: Exception) {
            Log.w(TAG, "pin refresh failed: ${e.message}")
            0 to (config?.domains?.size ?: 0)
        }
        val completions = synchronized(refreshLock) {
            refreshActive = false
            if (result.first > 0) lastRefreshAt = now()
            pendingCompletions.toList().also { pendingCompletions.clear() }
        }
        for (completion in completions) {
            runCatching { completion(result.first, result.second) }
                .onFailure { Log.w(TAG, "refresh completion threw: ${it.message}") }
        }
    }

    private fun doRefresh(): Pair<Int, Int> {
        val cfg = config ?: return 0 to 0
        val lc = lifecycle ?: return 0 to 0
        val crypto = CryptoService()
        var success = 0
        var failure = 0
        for (domain in cfg.domains) {
            try {
                val url = cfg.serviceUrl.toHttpUrlOrNull()?.newBuilder()
                    ?.addQueryParameter("domain", domain)?.build()
                    ?: throw PinningException("invalid serviceUrl")
                fetchClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    if (!response.isSuccessful) throw PinningException("HTTP ${response.code}")
                    val jws = JSONObject(readPinResponseBody(response.body)).optString("jws", "")
                    if (jws.isEmpty()) throw PinningException("empty jws")
                    val pinset = crypto.verify(jws, cfg.signingPublicKeys, expectedDomain = normalize(domain))
                    if (lc.accept(domain, jws, pinset.iat)) {
                        remember(domain, pinset)
                        success++
                    } else {
                        failure++
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "failed to refresh pins for $domain: ${e.message}")
                failure++
            }
        }
        return success to failure
    }

    private fun remember(domain: String, pinset: Pinset) {
        pinsByPattern[normalize(domain)] = CachedPins(pinset.pins.toSet(), pinset.exp, pinset.iat)
    }

    private fun now(): Long = System.currentTimeMillis() / 1000

    private fun normalize(d: String): String = d.trim().lowercase().trimEnd('.')

    private const val TAG = "DynamicPinning"
    private const val FETCH_TIMEOUT_SECONDS = 10L
}
