package app.beansontoast.tutti.platform.net

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.LruCache
import app.beansontoast.tutti.protocol.apps.AppIcons
import app.beansontoast.tutti.protocol.cast.CastArtwork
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
 * Fetches the artwork a Cast status names (`CastArtwork`): HTTPS to an allowed host only, the
 * system trust store with normal verification, at most one redirect (only if its target also
 * passes [CastArtwork.isAllowed]), no cookies, no auth header, no HTTP cache, at most
 * [CastArtwork.MAX_BYTES]. Decoded bitmaps live in memory only, keyed by URL, and go with the
 * process; nothing reaches the disk. Nothing here logs: the URL names what is playing, and a
 * failure just means the card keeps the app's icon.
 */
internal object CastArtworkLoader {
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
        data class Found(val bitmap: Bitmap) : FetchResult
        data object Permanent : FetchResult
        data object Transient : FetchResult
    }

    private val bitmaps = LruCache<String, Bitmap>(6)

    /** URLs that failed recently: holds elapsedRealtime until which we skip retrying. */
    private val failedUntil = LruCache<String, Long>(32)

    /**
     * Only while [feature] is allowed (`NonFreeGate`): the Cast picture by default, Cinemeta's
     * poster for the Details section. Off, nothing is fetched or even read from memory.
     */
    fun cached(url: String, feature: NonFreeFeature = NonFreeFeature.CAST_ARTWORK): Bitmap? =
        if (NonFreeGate.allows(feature)) bitmaps.get(url) else null

    /** The artwork scaled down to about [widthPx] wide, or null for anything not allowed or not an image. */
    suspend fun load(url: String, widthPx: Int, feature: NonFreeFeature = NonFreeFeature.CAST_ARTWORK): Bitmap? {
        if (!NonFreeGate.allows(feature) || !CastArtwork.isAllowed(url)) return null
        bitmaps.get(url)?.let { return it }
        val blockedUntil = failedUntil.get(url)
        if (blockedUntil != null && SystemClock.elapsedRealtime() < blockedUntil) return null

        var result = withContext(Dispatchers.IO) { fetch(url, widthPx) }
        if (result is FetchResult.Transient) {
            delay(RETRY_DELAY_MS)
            result = withContext(Dispatchers.IO) { fetch(url, widthPx) }
        }
        return when (result) {
            is FetchResult.Found -> {
                failedUntil.remove(url)
                bitmaps.put(url, result.bitmap)
                result.bitmap
            }
            FetchResult.Transient -> {
                failedUntil.put(url, SystemClock.elapsedRealtime() + TRANSIENT_COOLDOWN_MS)
                null
            }
            FetchResult.Permanent -> {
                failedUntil.put(url, SystemClock.elapsedRealtime() + PERMANENT_COOLDOWN_MS)
                null
            }
        }
    }

    private fun fetch(url: String, widthPx: Int, hopsLeft: Int = 1): FetchResult {
        val request = Request.Builder().url(url).header("Accept", "image/*").build()
        var redirectTo: String? = null
        val bytes = try {
            http.newCall(request).execute().use { response ->
                if (response.code in REDIRECT_CODES && hopsLeft > 0) {
                    val location = response.header("Location") ?: return FetchResult.Permanent
                    val resolved = response.request.url.resolve(location)?.toString() ?: return FetchResult.Permanent
                    if (!CastArtwork.isAllowed(resolved)) return FetchResult.Permanent
                    redirectTo = resolved
                    return@use null
                }
                if (response.code == 403 || response.code == 404 || response.code == 410) return FetchResult.Permanent
                if (response.code != 200) return FetchResult.Transient
                val body = response.body
                if (body.contentLength() > CastArtwork.MAX_BYTES) return FetchResult.Permanent
                val source = body.source()
                source.request(CastArtwork.MAX_BYTES + 1L)
                if (source.buffer.size > CastArtwork.MAX_BYTES) return FetchResult.Permanent
                val raw = source.buffer.readByteArray()
                val isImage = body.contentType()?.type == "image" || AppIcons.looksLikeImage(raw)
                if (!isImage) return FetchResult.Permanent
                raw
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return FetchResult.Transient
        }
        redirectTo?.let { return fetch(it, widthPx, hopsLeft - 1) }
        if (bytes == null) return FetchResult.Permanent
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || bounds.outWidth > MAX_SIDE || bounds.outHeight > MAX_SIDE) {
            return FetchResult.Permanent
        }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= widthPx.coerceAtLeast(1)) sample *= 2
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        return if (bitmap != null) FetchResult.Found(bitmap) else FetchResult.Permanent
    }

    /** A thumbnail is at most a few hundred pixels a side; past this it is not one. */
    private const val MAX_SIDE = 4096
    private const val RETRY_DELAY_MS = 300L
    private const val TRANSIENT_COOLDOWN_MS = 30_000L
    private const val PERMANENT_COOLDOWN_MS = 5 * 60_000L
    private val REDIRECT_CODES = setOf(301, 302, 307, 308)
}
