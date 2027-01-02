package app.beansontoast.tutti.platform.net

import android.os.SystemClock
import android.util.LruCache
import app.beansontoast.tutti.protocol.details.Cinemeta
import app.beansontoast.tutti.protocol.details.CinemetaMeta
import app.beansontoast.tutti.protocol.details.CinemetaParser
import app.beansontoast.tutti.protocol.details.DetailsRequest
import app.beansontoast.tutti.protocol.details.TitleDetails
import app.beansontoast.tutti.protocol.privacy.NonFreeFeature
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Asks Cinemeta for the title Cast reports (`:protocol` `details/`), only when "Title details" is on
 * and "Only free services" is off: HTTPS to [Cinemeta.HOST] only, the system trust store, no
 * redirects, no cookies, no HTTP cache, no auth header, at most [Cinemeta.MAX_BYTES]. Parsed metas
 * live in a small memory LRU keyed by id and go with the process; nothing reaches the disk. Nothing
 * here logs: the id names what is playing, and a failure just means no Details section.
 */
internal object CinemetaClient {
    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .cookieJar(CookieJar.NO_COOKIES)
            .cache(null)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private sealed interface FetchResult {
        data class Found(val meta: CinemetaMeta) : FetchResult
        data object NotFound : FetchResult
        data object Transient : FetchResult
    }

    private val metas = LruCache<String, CinemetaMeta>(8)

    /** Ids that failed recently: holds elapsedRealtime until which we skip retrying. */
    private val failedUntil = LruCache<String, Long>(32)

    fun cached(request: DetailsRequest): TitleDetails? = if (!NonFreeGate.allows(NonFreeFeature.TITLE_DETAILS)) null else metas.get(request.id)?.let { TitleDetails.of(it, request.episode) }

    suspend fun load(request: DetailsRequest): TitleDetails? {
        if (!NonFreeGate.allows(NonFreeFeature.TITLE_DETAILS)) return null
        metas.get(request.id)?.let { return TitleDetails.of(it, request.episode) }
        val blockedUntil = failedUntil.get(request.id)
        if (blockedUntil != null && SystemClock.elapsedRealtime() < blockedUntil) return null

        var transientFailure = false
        var found: CinemetaMeta? = null
        for (type in request.types) {
            when (val res = fetchWithRetry(type, request.id)) {
                is FetchResult.Found -> {
                    found = res.meta
                    break
                }
                FetchResult.NotFound -> Unit
                FetchResult.Transient -> transientFailure = true
            }
        }
        if (found == null) {
            val cooldown = if (transientFailure) TRANSIENT_COOLDOWN_MS else NOT_FOUND_COOLDOWN_MS
            failedUntil.put(request.id, SystemClock.elapsedRealtime() + cooldown)
            return null
        }
        failedUntil.remove(request.id)
        metas.put(request.id, found)
        return TitleDetails.of(found, request.episode)
    }

    private suspend fun fetchWithRetry(type: String, id: String): FetchResult {
        val first = withContext(Dispatchers.IO) { fetch(type, id) }
        if (first !is FetchResult.Transient) return first
        delay(RETRY_DELAY_MS)
        return withContext(Dispatchers.IO) { fetch(type, id) }
    }

    private fun fetch(type: String, id: String): FetchResult {
        val request = Request.Builder().url(Cinemeta.url(type, id)).header("Accept", "application/json").build()
        if (request.url.host != Cinemeta.HOST || !request.url.isHttps) return FetchResult.NotFound
        return try {
            val text = http.newCall(request).execute().use { response ->
                val body = response.body
                if (response.code == 404 || response.code == 410) return FetchResult.NotFound
                if (response.code != 200) return FetchResult.Transient
                if (body.contentLength() > Cinemeta.MAX_BYTES) return FetchResult.NotFound
                val source = body.source()
                source.request(Cinemeta.MAX_BYTES + 1L)
                if (source.buffer.size > Cinemeta.MAX_BYTES) return FetchResult.NotFound
                source.buffer.readUtf8()
            }
            val parsed = CinemetaParser.parse(text, id)
            if (parsed != null) FetchResult.Found(parsed) else FetchResult.NotFound
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            FetchResult.Transient
        }
    }

    private const val RETRY_DELAY_MS = 400L
    private const val TRANSIENT_COOLDOWN_MS = 30_000L
    private const val NOT_FOUND_COOLDOWN_MS = 5 * 60_000L
}
