package app.beansontoast.tutti.protocol.apps

import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Pure URL builders for reaching Google Play Store on the TV (via Android TV Remote v2 app links)
 * or on the phone (where Google Play natively offers "Install on other devices" for Google TV).
 */
object PlayStoreLinks {
    const val PLAY_STORE_PACKAGE = "com.android.vending"
    private const val WEB_STORE_HOME = "https://play.google.com/store/apps"

    /** Deep link sent to the TV over Android TV Remote v2. Blank opens Play Store home. */
    fun tvLink(query: String): String {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return WEB_STORE_HOME
        return "market://search?q=${encode(trimmed)}&c=apps"
    }

    /** Native market:// URI to open Google Play directly on the phone. */
    fun phoneMarketUri(query: String): String {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return "market://apps"
        return "market://search?q=${encode(trimmed)}&c=apps"
    }

    /** HTTPS fallback when Google Play is not installed on the phone (e.g. F-Droid / de-Googled devices). */
    fun phoneWebUrl(query: String): String {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return WEB_STORE_HOME
        return "https://play.google.com/store/search?q=${encode(trimmed)}&c=apps"
    }

    private fun encode(text: String): String =
        URLEncoder.encode(text, StandardCharsets.UTF_8.name()).replace("+", "%20")
}
