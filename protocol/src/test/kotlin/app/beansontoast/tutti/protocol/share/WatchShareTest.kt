package app.beansontoast.tutti.protocol.share

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Invented titles and channels only. */
class WatchShareTest {
    private val nb = ' '

    @Test
    fun `cast media with channel, app and time, in both languages`() {
        val w = Watching.Media("Lemon Tart Week", "Kitchen Corner", "YouTube", positionSec = 1421, durationSec = 3730)
        assertEquals("Je regarde «${nb}Lemon Tart Week$nb» (Kitchen Corner) sur YouTube, j'en suis à 23:41 sur 1:02:10.", WatchShare.text(w, ShareLanguage.FR))
        assertEquals("I'm watching “Lemon Tart Week” (Kitchen Corner) on YouTube, 23:41 into 1:02:10.", WatchShare.text(w, ShareLanguage.EN))
    }

    @Test
    fun `live content and an untrusted position leave the time out`() {
        assertEquals("I'm watching “Night Rail”.", WatchShare.text(Watching.Media("Night Rail", positionSec = 90), ShareLanguage.EN))
        assertEquals("I'm watching “Night Rail”.", WatchShare.text(Watching.Media("Night Rail", positionSec = 900, durationSec = 60), ShareLanguage.EN))
    }

    @Test
    fun `a secondary equal to the title is not repeated`() {
        assertEquals("Je regarde «${nb}Fog$nb».", WatchShare.text(Watching.Media("Fog", "Fog"), ShareLanguage.FR))
    }

    @Test
    fun `youtube link carries the current second`() {
        val w = Watching.Media("Lemon Tart Week", app = "YouTube", positionSec = 1421, durationSec = 3730, videoId = "AbCdEf_12-3")
        val text = WatchShare.text(w, ShareLanguage.EN)!!
        assertTrue(text.endsWith("\nhttps://youtu.be/AbCdEf_12-3?t=1421"), text)
        assertEquals("https://youtu.be/AbCdEf_12-3", WatchShare.youTubeLink("AbCdEf_12-3", 0))
        assertNull(WatchShare.youTubeLink("not an id", 3))
    }

    @Test
    fun `video id only from a youtube thumbnail url`() {
        assertEquals("AbCdEf_12-3", WatchShare.youTubeVideoId("https://i.ytimg.com/vi/AbCdEf_12-3/hqdefault.jpg"))
        assertEquals("AbCdEf_12-3", WatchShare.youTubeVideoId("https://i.ytimg.com/vi_webp/AbCdEf_12-3/maxresdefault.webp"))
        for (bad in listOf(
            null,
            "http://i.ytimg.com/vi/AbCdEf_12-3/hqdefault.jpg",
            "https://i.ytimg.com.example.org/vi/AbCdEf_12-3/hqdefault.jpg",
            "https://lh3.googleusercontent.com/vi/AbCdEf_12-3/x.jpg",
            "https://i.ytimg.com/vi/short/hqdefault.jpg",
            "https://i.ytimg.com/an/AbCdEf_12-3/hqdefault.jpg",
            "https://i.ytimg.com/vi/AbCdEf_12-3",
        )) assertNull(WatchShare.youTubeVideoId(bad), bad)
    }

    @Test
    fun `tuner channel with and without a programme`() {
        val c = Watching.Channel("7", "Canal Exemple", "Les Jardins du Nord")
        assertEquals("Je regarde «${nb}Les Jardins du Nord$nb» sur 7 Canal Exemple.", WatchShare.text(c, ShareLanguage.FR))
        assertEquals("I'm watching “Les Jardins du Nord” on 7 Canal Exemple.", WatchShare.text(c, ShareLanguage.EN))
        assertEquals("I'm watching 7 Canal Exemple.", WatchShare.text(Watching.Channel("7", "Canal Exemple", null), ShareLanguage.EN))
        assertNull(WatchShare.text(Watching.Channel(null, " ", null), ShareLanguage.EN))
    }

    @Test
    fun `an app alone names the app`() {
        assertEquals("Je regarde Example Flix.", WatchShare.text(Watching.App("Example Flix"), ShareLanguage.FR))
        assertNull(WatchShare.text(Watching.App(" "), ShareLanguage.EN))
    }

    @Test
    fun `clock`() {
        assertEquals("0:07", WatchShare.clock(7))
        assertEquals("23:41", WatchShare.clock(1421))
        assertEquals("1:02:10", WatchShare.clock(3730))
    }

    @Test
    fun `language falls back to english`() {
        assertEquals(ShareLanguage.FR, ShareLanguage.of("fr"))
        assertEquals(ShareLanguage.EN, ShareLanguage.of("de"))
        assertEquals(ShareLanguage.EN, ShareLanguage.of(null))
    }

    @Test
    fun `viewing data never reaches toString`() {
        val s = Watching.Media("Secret Title", "Secret Channel", "YouTube", 1, 2, "AbCdEf_12-3").toString() +
            Watching.Channel("7", "Secret Channel", "Secret Show").toString()
        assertFalse("Secret" in s, s)
        assertFalse("AbCdEf" in s, s)
    }

    @Test
    fun `title links are encoded`() {
        assertEquals("https://app.trakt.tv/search?m=media&q=Black+Bird", TitleLinks.trakt("Black Bird"))
        assertEquals("https://app.trakt.tv/search?m=media&q=L%27%C3%A9t%C3%A9+%26+co", TitleLinks.trakt(" L'été & co "))
        assertEquals("https://www.justwatch.com/fr/recherche?q=Night%20Rail", TitleLinks.justWatch("Night Rail", "FR", "fr"))
        assertEquals("https://www.justwatch.com/uk/search?q=Night%20Rail", TitleLinks.justWatch("Night Rail", "GB", "en"))
        assertEquals("https://www.justwatch.com/de/Suche?q=Night%20Rail", TitleLinks.justWatch("Night Rail", "AT", "de"))
        assertEquals("https://www.justwatch.com/us/search?q=Night%20Rail", TitleLinks.justWatch("Night Rail", null, null))
    }

    @Test
    fun `links show with their switch on and something to open`() {
        val media = Watching.Media("Night Rail", metadataType = 1)
        assertEquals(setOf(TitleLink.TRAKT, TitleLink.JUSTWATCH), TitleLinks.offered(media, trakt = true, justWatch = true))
        assertEquals(setOf(TitleLink.JUSTWATCH), TitleLinks.offered(media, trakt = false, justWatch = true))
        assertEquals(emptySet<TitleLink>(), TitleLinks.offered(media, trakt = false, justWatch = false))
        // An app that names nothing: Trakt still opens, at its own start; JustWatch has nothing to search.
        assertEquals(setOf(TitleLink.TRAKT), TitleLinks.offered(Watching.App("Example Flix", NETFLIX), trakt = true, justWatch = true))
        assertEquals(emptySet<TitleLink>(), TitleLinks.offered(Watching.App("Example Flix", NETFLIX), trakt = false, justWatch = true))
        assertEquals(emptySet<TitleLink>(), TitleLinks.offered(Watching.App("  ", NETFLIX), trakt = true, justWatch = true))
        assertEquals(emptySet<TitleLink>(), TitleLinks.offered(Watching.Channel("7", "Canal Exemple", null), trakt = true, justWatch = true))
        assertEquals(setOf(TitleLink.TRAKT), TitleLinks.offered(Watching.Channel("7", null, "Les Jardins du Nord"), trakt = true, justWatch = false))
        assertEquals(emptySet<TitleLink>(), TitleLinks.offered(null, trakt = true, justWatch = true))
    }

    @Test
    fun `trakt target is the search with a title, trakt itself with an app alone`() {
        val episode = Watching.Media("Night Rail", secondary = "S1:E5 – The Long Platform", app = "Example Player")
        assertEquals(TraktTarget.Search("Night Rail", Episode(1, 5)), TitleLinks.traktTarget(episode))
        assertEquals(TraktTarget.Search("Night Rail"), TitleLinks.traktTarget(Watching.Media("Night Rail", secondary = "Some Artist")))
        assertEquals(TraktTarget.Search("Les Jardins du Nord"), TitleLinks.traktTarget(Watching.Channel("7", null, "Les Jardins du Nord")))
        assertEquals(TraktTarget.Home, TitleLinks.traktTarget(Watching.App("Example Player")))
        assertNull(TitleLinks.traktTarget(Watching.Channel("7", "Canal Exemple", null)))
        assertNull(TitleLinks.traktTarget(null))
        assertEquals("https://app.trakt.tv/", TitleLinks.TRAKT_HOME)
        assertFalse("Night Rail" in TitleLinks.traktTarget(episode).toString())
    }

    @Test
    fun `episode markers are read strictly`() {
        assertEquals(Episode(1, 5), Episode.parse("S1:E5 – The Long Platform"))
        assertEquals(Episode(1, 5), Episode.parse("S01E05"))
        assertEquals(Episode(12, 103), Episode.parse("s12:e103: Finale"))
        assertEquals(Episode(0, 2), Episode.parse("S0:E2"))
        assertNull(Episode.parse(null))
        assertNull(Episode.parse("Some Artist"))
        assertNull(Episode.parse("The Long Platform S1:E5"))
        assertNull(Episode.parse("S1:E5x"))
        assertNull(Episode.parse("S1"))
        assertNull(Episode.parse("Season 1 Episode 5"))
        assertNull(Episode.parse("S1:E0"))
    }

    @Test
    fun `an episode secondary reads as marker and quoted name`() {
        val m = Watching.Media("Night Rail", secondary = "S1:E5 – The Long Platform", app = "Example Player", positionSec = 449, durationSec = 3259)
        assertEquals(
            "Je regarde «\u00a0Night Rail\u00a0» (S1:E5, «\u00a0The Long Platform\u00a0») sur Example Player, j'en suis à 7:29 sur 54:19.",
            WatchShare.sentence(m, ShareLanguage.FR),
        )
        assertEquals(
            "I'm watching “Night Rail” (S1:E5, “The Long Platform”) on Example Player, 7:29 into 54:19.",
            WatchShare.sentence(m, ShareLanguage.EN),
        )
        assertEquals("I'm watching “Night Rail” (S1:E5).", WatchShare.sentence(Watching.Media("Night Rail", secondary = "S01E05"), ShareLanguage.EN))
    }

    @Test
    fun `without an imdb id an episode searches its series title in the app first`() {
        val status = Watching.Media("Night Rail", secondary = "S1:E5 – The Long Platform", app = "Example Player")
        val target = TitleLinks.traktTarget(status)
        assertEquals(TraktTarget.Search("Night Rail", Episode(1, 5)), target)
        val url = "https://app.trakt.tv/search?m=media&q=Night+Rail"
        assertEquals(listOf(TraktStep.AppSearch("Night Rail"), TraktStep.LaunchApp, TraktStep.Web(url)), TitleLinks.traktSteps(target!!))
        assertEquals(listOf(TraktStep.LaunchApp, TraktStep.Web("https://app.trakt.tv/")), TitleLinks.traktSteps(TraktTarget.Home))
        assertFalse("Night" in TraktStep.Web(url).toString())
        assertFalse("Night" in TraktStep.AppSearch("Night Rail").toString())
    }

    @Test
    fun `with an imdb id an episode opens the title in the app and the exact episode on the web`() {
        val status = Watching.Media("Night Rail", secondary = "S2:E6 – Last Stop", imdbId = "tt0000001")
        val target = TitleLinks.traktTarget(status)
        assertEquals(TraktTarget.Search("Night Rail", Episode(2, 6), "tt0000001"), target)
        assertEquals(
            listOf(
                TraktStep.AppLink("https://www.imdb.com/title/tt0000001/"),
                TraktStep.AppSearch("Night Rail"),
                TraktStep.LaunchApp,
                TraktStep.Web("https://app.trakt.tv/shows/tt0000001/seasons/2/episodes/6"),
            ),
            TitleLinks.traktSteps(target!!),
        )
        assertFalse("tt0000001" in target.toString())
        assertFalse("tt0000001" in status.toString())
        assertFalse("tt0000001" in TraktStep.AppLink("https://www.imdb.com/title/tt0000001/").toString())
    }

    @Test
    fun `with an imdb id and no episode the web falls back to the search`() {
        val target = TitleLinks.traktTarget(Watching.Media("Night Rail", imdbId = "tt0000001"))!!
        assertEquals(
            listOf(
                TraktStep.AppLink("https://www.imdb.com/title/tt0000001/"),
                TraktStep.AppSearch("Night Rail"),
                TraktStep.LaunchApp,
                TraktStep.Web("https://app.trakt.tv/search?m=media&q=Night+Rail"),
            ),
            TitleLinks.traktSteps(target),
        )
    }

    @Test
    fun `a malformed imdb id is never put in a link`() {
        val target = TitleLinks.traktTarget(Watching.Media("Night Rail", secondary = "S1:E1", imdbId = "tt1/../x"))!!
        assertEquals(TraktTarget.Search("Night Rail", Episode(1, 1)), target)
        assertNull(TitleLinks.imdbTitle("nm0000001"))
        assertNull(TitleLinks.traktEpisode("tt12", Episode(1, 1)))
        assertEquals("https://app.trakt.tv/shows/tt0000001/seasons/0/episodes/2", TitleLinks.traktEpisode("tt0000001", Episode(0, 2)))
    }

    @Test
    fun `imdb opens the title page when the id is known, else its search`() {
        assertEquals("https://www.imdb.com/title/tt0000001/", TitleLinks.imdb(Watching.Media("Night Rail", secondary = "S1:E2", imdbId = "tt0000001")))
        assertEquals("https://www.imdb.com/find/?q=Night+Rail", TitleLinks.imdb(Watching.Media("Night Rail", secondary = "S1:E2")))
        assertEquals("https://www.imdb.com/find/?q=Night+Rail", TitleLinks.imdb(Watching.Media("Night Rail", imdbId = "nm0000001")))
        assertEquals("https://www.imdb.com/find/?q=The+News+%26+More", TitleLinks.imdb(Watching.Channel("1", "Example One", "The News & More")))
        assertNull(TitleLinks.imdb(Watching.App("Example Player")))
        assertNull(TitleLinks.imdb(Watching.Channel("1", "Example One")))
        assertNull(TitleLinks.imdb(null))
    }

    @Test
    fun `the imdb button is offered only when switched on and a title is known`() {
        val media = Watching.Media("Night Rail", metadataType = 2)
        assertEquals(setOf(TitleLink.IMDB), TitleLinks.offered(media, trakt = false, justWatch = false, imdb = true))
        assertEquals(emptySet<TitleLink>(), TitleLinks.offered(media, trakt = false, justWatch = false, imdb = false))
        assertEquals(emptySet<TitleLink>(), TitleLinks.offered(Watching.App("Example Player", NETFLIX), trakt = false, justWatch = false, imdb = true))
    }

    private val all = setOf(TitleLink.TRAKT, TitleLink.JUSTWATCH, TitleLink.IMDB)
    private fun offeredAll(w: Watching?) = TitleLinks.offered(w, trakt = true, justWatch = true, imdb = true)

    @Test
    fun `a film or a series episode gets its links, from cast's own word`() {
        assertEquals(all, offeredAll(Watching.Media("Night Rail", imdbId = "tt0000001")))
        assertEquals(all, offeredAll(Watching.Media("Night Rail", metadataType = 1)))
        assertEquals(all, offeredAll(Watching.Media("Night Rail", metadataType = 2)))
        assertEquals(all, offeredAll(Watching.Media("Night Rail", secondary = "S1:E5 – The Long Platform")))
        // Cast's word beats the app's: a film rented on YouTube is still a film.
        assertEquals(all, offeredAll(Watching.Media("Night Rail", metadataType = 1, appPackage = YOUTUBE)))
        // An IMDb id beats a music type: the artwork names the title for certain.
        assertEquals(all, offeredAll(Watching.Media("Night Rail", metadataType = 3, imdbId = "tt0000001")))
    }

    @Test
    fun `a generic item counts as a film only in a film or series app`() {
        for (pkg in listOf(NETFLIX, "com.nuvio.app", "com.nuvio.tv", "com.stremio.one", "com.plexapp.android", "org.xbmc.kodi")) {
            assertEquals(all, offeredAll(Watching.Media("Night Rail", metadataType = 0, appPackage = pkg)), pkg)
            assertEquals(all, offeredAll(Watching.Media("Night Rail", appPackage = pkg)), pkg)
        }
        assertEquals(emptySet<TitleLink>(), offeredAll(Watching.Media("Night Rail", metadataType = 0, appPackage = "com.example.unknown")))
        assertEquals(emptySet<TitleLink>(), offeredAll(Watching.Media("Night Rail")))
    }

    @Test
    fun `youtube, music and photos never get title links, and share stays`() {
        val music = listOf(YOUTUBE, "com.google.android.youtube.tvkids", "com.google.android.youtube.tvmusic", "com.spotify.tv.android", "deezer.android.app")
        for (pkg in music) {
            val clip = Watching.Media("Lemon Tart Week", secondary = "Kitchen Corner", app = "Example", metadataType = 0, appPackage = pkg)
            assertEquals(emptySet<TitleLink>(), offeredAll(clip), pkg)
            assertEquals(emptySet<TitleLink>(), offeredAll(Watching.App("Example", pkg)), pkg)
            assertNotNull(WatchShare.text(clip, ShareLanguage.EN))
            assertFalse(pkg in TitleLinks.FILM_APPS, pkg)
        }
        assertEquals(emptySet<TitleLink>(), offeredAll(Watching.Media("Night Rail", metadataType = 3, appPackage = NETFLIX)))
        assertEquals(emptySet<TitleLink>(), offeredAll(Watching.Media("Night Rail", metadataType = 4, appPackage = NETFLIX)))
        // A non-title IMDb id (a person's) is no signal.
        assertEquals(emptySet<TitleLink>(), offeredAll(Watching.Media("Night Rail", imdbId = "nm0000001")))
    }

    @Test
    fun `trakt home opens only with a film or series app in front`() {
        assertEquals(setOf(TitleLink.TRAKT), offeredAll(Watching.App("Nuvio", "com.nuvio.app")))
        assertEquals(emptySet<TitleLink>(), offeredAll(Watching.App("YouTube", YOUTUBE)))
        assertEquals(emptySet<TitleLink>(), offeredAll(Watching.App("Example Player", "com.example.unknown")))
        assertEquals(emptySet<TitleLink>(), offeredAll(Watching.App("Example Player")))
    }

    @Test
    fun `the film apps all resolve through the catalogue`() {
        assertTrue(NETFLIX in TitleLinks.FILM_APPS)
        assertTrue("com.disney.disneyplus" in TitleLinks.FILM_APPS)
        assertTrue("com.canal.android.canal" in TitleLinks.FILM_APPS)
        assertTrue("tv.arte.plus7" in TitleLinks.FILM_APPS)
        assertTrue("fr.francetv.pluzz" in TitleLinks.FILM_APPS)
    }

    private companion object {
        const val NETFLIX = "com.netflix.ninja"
        const val YOUTUBE = "com.google.android.youtube.tv"
    }
}
