package com.freecats.dynapins

import android.content.Context
import android.util.Log
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Entry point for the Dynapins Android SDK.
 *
 * Call [initialize] once, then use [session] to get an [OkHttpClient] that pins configured domains
 * by SPKI. Pins are fetched as signed JWS, verified, persisted (JWS at rest) and refreshed.
 */
object DynamicPinning {

    private val lock = Any()
    private val executor = Executors.newSingleThreadExecutor()

    @Volatile private var config: Configuration? = null
    @Volatile private var lifecycle: PinsetLifecycle? = null
    @Volatile private var pinningClient: OkHttpClient? = null
    @Volatile private var observeOnly = false
    @Volatile private var handler: ((PinningEvent) -> Unit)? = null

    private val pinsByPattern = ConcurrentHashMap<String, Set<String>>()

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
            lc.verifiedPinset(domain)?.let { pinsByPattern[normalize(domain)] = it.pins.toSet() }
        }
        val fallback = FallbackPins { loadFallbackFromAssets(appContext) }
        for (domain in configuration.domains) {
            if (pinsByPattern.containsKey(normalize(domain))) continue
            val jws = fallback.jws(domain) ?: continue
            runCatching {
                val pinset = crypto.verify(jws, configuration.signingPublicKeys, expectedDomain = normalize(domain))
                if (lc.accept(domain, jws, pinset.iat)) pinsByPattern[normalize(domain)] = pinset.pins.toSet()
            }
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
                    pinsetProvider = { pattern -> pinsByPattern[pattern] },
                    observeOnly = { observeOnly },
                    onEvent = { event -> handler?.invoke(event) },
                ),
            )
            .build()

        refresh(null)
    }

    /** The pinned OkHttp client. Requires [initialize]. */
    fun session(): OkHttpClient =
        pinningClient ?: error("DynamicPinning.initialize() must be called before session()")

    /** Re-fetches and re-verifies pins for all configured domains. */
    fun refresh(completion: ((success: Int, failure: Int) -> Unit)? = null) {
        executor.execute { doRefresh(completion) }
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

    private fun doRefresh(completion: ((Int, Int) -> Unit)?) {
        val cfg = config ?: return
        val lc = lifecycle ?: return
        val crypto = CryptoService()
        val client = OkHttpClient()
        var success = 0
        var failure = 0
        for (domain in cfg.domains) {
            try {
                val url = cfg.serviceUrl.toHttpUrlOrNull()?.newBuilder()
                    ?.addQueryParameter("domain", domain)?.build()
                    ?: throw PinningException("invalid serviceUrl")
                client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    if (!response.isSuccessful) throw PinningException("HTTP ${response.code}")
                    val jws = JSONObject(response.body?.string().orEmpty()).optString("jws", "")
                    if (jws.isEmpty()) throw PinningException("empty jws")
                    val pinset = crypto.verify(jws, cfg.signingPublicKeys, expectedDomain = normalize(domain))
                    if (lc.accept(domain, jws, pinset.iat)) {
                        pinsByPattern[normalize(domain)] = pinset.pins.toSet()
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
        completion?.invoke(success, failure)
    }

    private fun normalize(d: String): String = d.trim().lowercase().trimEnd('.')

    private const val TAG = "DynamicPinning"
}
