package app.beansontoast.tutti.protocol.apps

import kotlin.test.Test
import kotlin.test.assertEquals

class PlayStoreLinksTest {

    @Test
    fun `blank query opens Play Store home on TV and phone`() {
        assertEquals("https://play.google.com/store/apps", PlayStoreLinks.tvLink("   "))
        assertEquals("market://apps", PlayStoreLinks.phoneMarketUri(""))
        assertEquals("https://play.google.com/store/apps", PlayStoreLinks.phoneWebUrl(""))
    }

    @Test
    fun `search query builds properly encoded market and web URLs`() {
        assertEquals("market://search?q=BBC%20iPlayer&c=apps", PlayStoreLinks.tvLink(" BBC iPlayer "))
        assertEquals("market://search?q=BBC%20iPlayer&c=apps", PlayStoreLinks.phoneMarketUri("BBC iPlayer"))
        assertEquals("https://play.google.com/store/search?q=BBC%20iPlayer&c=apps", PlayStoreLinks.phoneWebUrl("BBC iPlayer"))
    }
}
