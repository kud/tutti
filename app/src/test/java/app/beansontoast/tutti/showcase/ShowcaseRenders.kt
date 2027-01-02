package app.beansontoast.tutti.showcase

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import app.beansontoast.tutti.R
import app.beansontoast.tutti.controller.Link
import app.beansontoast.tutti.controller.Links
import app.beansontoast.tutti.controller.SceneUi
import app.beansontoast.tutti.controller.TargetController
import app.beansontoast.tutti.controller.TuttiController
import app.beansontoast.tutti.controller.TuttiUiState
import app.beansontoast.tutti.controller.TvShown
import app.beansontoast.tutti.controller.TvState
import app.beansontoast.tutti.di.preferencesStore
import app.beansontoast.tutti.platform.bluetooth.HidLink
import app.beansontoast.tutti.platform.data.AppPrefs
import app.beansontoast.tutti.platform.data.BarDevice
import app.beansontoast.tutti.platform.data.DarkPalette
import app.beansontoast.tutti.platform.data.LightPalette
import app.beansontoast.tutti.platform.data.Devices
import app.beansontoast.tutti.platform.data.DockAction
import app.beansontoast.tutti.platform.data.DockConfig
import app.beansontoast.tutti.platform.data.DockLabels
import app.beansontoast.tutti.platform.data.DockSlot
import app.beansontoast.tutti.platform.data.PadMode
import app.beansontoast.tutti.platform.data.RemoteLayout
import app.beansontoast.tutti.platform.data.TuttiStore
import app.beansontoast.tutti.platform.data.TvDevice
import app.beansontoast.tutti.platform.discovery.TvDiscovery
import app.beansontoast.tutti.platform.net.LocalNetworkPermission
import app.beansontoast.tutti.platform.security.ClientIdentityStore
import app.beansontoast.tutti.platform.security.SecretCipher
import app.beansontoast.tutti.platform.security.SecureStore
import app.beansontoast.tutti.protocol.apps.KnownApp
import app.beansontoast.tutti.protocol.atv.ImeField
import app.beansontoast.tutti.protocol.atv.RemoteState
import app.beansontoast.tutti.protocol.bravia.PowerStatus
import app.beansontoast.tutti.protocol.cast.CastConnector
import app.beansontoast.tutti.protocol.grpc.UnavailableSonyCloudPlane
import app.beansontoast.tutti.protocol.net.TcpConnector
import app.beansontoast.tutti.protocol.net.TlsConnector
import app.beansontoast.tutti.protocol.scenes.StarterScenes
import app.beansontoast.tutti.protocol.theatre.TheatreFeature
import app.beansontoast.tutti.protocol.theatre.TheatreState
import app.beansontoast.tutti.ui.remote.AppsSheetContent
import app.beansontoast.tutti.ui.remote.RemoteScreen
import app.beansontoast.tutti.ui.remote.SoundSheet
import app.beansontoast.tutti.ui.scenes.ScenesScreen
import app.beansontoast.tutti.ui.settings.SettingsCategory
import app.beansontoast.tutti.ui.settings.SettingsPageScreen
import app.beansontoast.tutti.ui.settings.SettingsScreen
import app.beansontoast.tutti.ui.theme.TuttiTheme
import java.io.File
import java.io.IOException
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDisplay

/**
 * The showcase screenshots (README, F-Droid listing, landing page), drawn from invented fixtures:
 * made-up device names, private-range addresses, an invented app list. Nothing here is a capture
 * of a real device. Skipped unless `TUTTI_SHOWCASE` names an output folder:
 *
 *     TUTTI_SHOWCASE=<dir> ./gradlew --offline :app:testGithubDebugUnitTest --tests '*Showcase*'
 *
 * Writes `<dir>/<locale>/<shot>-<light|dark>.png` for `en` and `fr`, at a Pixel 10's size: 1080x2424
 * px at 420 dpi (density 2.625, about 411x923 dp; Google lists the panel at 1080x2424, 422 ppi), so
 * the width-based layout (the pad, the card room) spreads its space as it does on that phone. The
 * window is edge to edge, as in [app.beansontoast.tutti.MainActivity], under a status bar and a gesture
 * navigation bar given as insets ([STATUS_BAR], [NAVIGATION_BAR]); the bars themselves are not
 * drawn, so their space shows the app's own background.
 *
 * The screens take the real [TuttiController], built here from offline stand-ins (no connector ever
 * reaches the network: nothing is configured in its stores), while what they draw comes from the
 * [TuttiUiState] passed in, which is the fixture.
 */
/**
 * A Pixel 10 at its default display size: 1080x2424 px at 420 dpi. 411x923 dp is the nearest whole-dp
 * window the qualifiers can give; the display is then set to the panel's exact pixels.
 */
private const val SCREEN = "w411dp-h923dp"
private const val WIDTH_PX = 1080
private const val HEIGHT_PX = 2424

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "$SCREEN-420dpi")
class ShowcaseRenders {
    private val out: File? = System.getenv("TUTTI_SHOWCASE")?.takeIf { it.isNotBlank() }?.let(::File)

    @Test fun remote() = shoot("1-remote") { c, t, _ -> RemoteScreen(Fixture.home, c, t, onOpenScenes = {}, onOpenSettings = {}, onEditScene = {}) }

    @Test fun apps() = shoot("2-apps") { _, _, _ ->
        Sheet { AppsSheetContent(Fixture.home, onLaunch = { null }, onLaunched = {}, onAllApps = {}, onPin = { _, _ -> }, recents = Fixture.recents, onPlayStoreTv = {}) }
    }

    @Test fun sound() = shoot("3-sound") { c, _, _ -> Sheet { SoundSheet(Fixture.home, c) } }

    @Test fun typing() = shoot("4-typing") { c, t, locale -> RemoteScreen(Fixture.typing(locale), c, t, onOpenScenes = {}, onOpenSettings = {}, onEditScene = {}) }

    @Test fun scenes() = shoot("5-scenes") { c, _, _ -> ScenesScreen(Fixture.home, c, onBack = {}, onEdit = {}) }

    @Test fun sync() = shoot("6-sync") { c, _, _ ->
        SettingsPageScreen(SettingsCategory.SYNC, Fixture.home, c, onBack = {}, onOpenDiagnostic = {}, onPair = {}, onAddBar = {}, onOpenTechnical = {})
    }

    @Test fun settings() = shoot("7-settings") { _, _, _ -> SettingsScreen(Fixture.settled, onBack = {}, onOpen = {}) }

    @Test fun settingsNeedsAction() = shoot("8-settings-needs-action") { _, _, _ -> SettingsScreen(Fixture.ipLost, onBack = {}, onOpen = {}) }

    @Test fun remoteNoBar() = shoot("9-remote-no-bar") { c, t, _ -> RemoteScreen(Fixture.noBar, c, t, onOpenScenes = {}, onOpenSettings = {}, onEditScene = {}) }

    /** The fixed palettes (2026-12-28): Sand in light, monochrome in dark, then monochrome in light. */
    @Test fun remoteSand() = shoot("10-remote-sand", LightPalette.SAND, DarkPalette.MONO) { c, t, _ ->
        RemoteScreen(Fixture.home, c, t, onOpenScenes = {}, onOpenSettings = {}, onEditScene = {})
    }

    @Test fun remoteMono() = shoot("11-remote-mono", LightPalette.MONO, DarkPalette.MONO) { c, t, _ ->
        RemoteScreen(Fixture.home, c, t, onOpenScenes = {}, onOpenSettings = {}, onEditScene = {})
    }

    @Test fun appearanceSand() = shoot("12-appearance-sand", LightPalette.SAND, DarkPalette.MONO) { c, _, _ ->
        SettingsPageScreen(SettingsCategory.DISPLAY, Fixture.home, c, onBack = {}, onOpenDiagnostic = {}, onPair = {}, onAddBar = {}, onOpenTechnical = {})
    }

    /** A sheet's content on its own, under the status bar, as it reads once pulled up. */
    @Composable
    private fun Sheet(content: @Composable () -> Unit) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Box(Modifier.statusBarsPadding()) { content() }
        }
    }

    private fun shoot(
        name: String,
        lightPalette: LightPalette = LightPalette.DEFAULT,
        darkPalette: DarkPalette = DarkPalette.DEFAULT,
        screen: @Composable (TuttiController, TargetController, String) -> Unit,
    ) {
        val dir = out
        assumeTrue("TUTTI_SHOWCASE not set", dir != null)
        dir!!.mkdirs()
        val (controller, target) = Graph.build()
        Fixture.warm()
        for (locale in listOf("en", "fr")) {
            for (dark in listOf(false, true)) {
                RuntimeEnvironment.setQualifiers("$locale-$SCREEN-${if (dark) "night" else "notnight"}-420dpi")
                // Whole dp can't make 1080x2424 at 2.625 (411 dp is 1078.9 px): set the panel's pixels.
                shadowOf(ShadowDisplay.getDefaultDisplay()).apply {
                    setWidth(WIDTH_PX)
                    setHeight(HEIGHT_PX)
                    setRealWidth(WIDTH_PX)
                    setRealHeight(HEIGHT_PX)
                }
                val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
                val redispatch = withSystemBars(activity)
                var seen = "compose insets never read"
                var compositions = 0
                // Compose's own frame clock outlives the test that first made it: it stays bound to the
                // first test's Choreographer, so from the second test on nothing recomposes after the
                // first composition (no insets catching up, no entrance settling). Each shot gets a
                // recomposer on a clock driven here, frame by frame, on the main looper.
                val clock = BroadcastFrameClock()
                val scope = CoroutineScope(Handler(Looper.getMainLooper()).asCoroutineDispatcher() + clock + Job())
                val recomposer = Recomposer(scope.coroutineContext)
                scope.launch { recomposer.runRecomposeAndApplyChanges() }
                val frame = {
                    Snapshot.sendApplyNotifications()
                    shadowOf(Looper.getMainLooper()).idle()
                    clock.sendFrame(SystemClock.uptimeMillis() * 1_000_000L)
                    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FRAME_MS))
                }
                activity.setContent(recomposer) {
                    val px = LocalDensity.current
                    val status = WindowInsets.statusBars.getTop(px)
                    val navigation = WindowInsets.navigationBars.getBottom(px)
                    SideEffect {
                        compositions++
                        seen = "compose insets: status $status px, navigation $navigation px"
                    }
                    TuttiTheme(darkTheme = dark, dynamicColor = false, lightPalette = lightPalette, darkPalette = darkPalette) {
                        screen(controller, target, locale)
                    }
                }
                // The bars went out before the ComposeView existed: hand them over again now its
                // insets holder listens, then let two seconds of frames recompose and settle.
                frame()
                redispatch()
                repeat(SETTLE_MS / FRAME_MS.toInt()) { frame() }
                // App icons decode off the main thread: give that real time to land, then draw it.
                repeat(ICON_WAITS) { Thread.sleep(ICON_WAIT_MS); frame() }
                val view = activity.window.decorView
                val log = File(dir!!, "window.txt")
                val line = "$name $locale ${if (dark) "dark" else "light"}: window ${view.width}x${view.height}, screen ${activity.resources.configuration.screenWidthDp}x${activity.resources.configuration.screenHeightDp} dp, $seen, $compositions composition(s)"
                // Both flavours run this test into the same folder: one line per shot.
                if (!log.exists() || line !in log.readLines()) log.appendText("$line\n")
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bitmap))
                check(bitmap.width == WIDTH_PX && bitmap.height == HEIGHT_PX) { "$name rendered at ${bitmap.width}x${bitmap.height}" }
                val file = File(dir!!, "$locale/$name-${if (dark) "dark" else "light"}.png")
                file.parentFile!!.mkdirs()
                file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) { "$file not written" } }
                activity.finish()
                recomposer.cancel()
                scope.cancel()
            }
        }
    }

    /**
     * Robolectric draws no system bars and hands the window zero insets. Every dispatch through the
     * content frame is replaced by a phone's: a status bar on top and a gesture bar at the bottom,
     * so `statusBarsPadding`, `navigationBarsPadding` and the sheet's peek read what they read on
     * the phone. The same insets are dispatched once by hand in case nothing else asks; the returned
     * function dispatches them again, once the content is there to take them.
     */
    private fun withSystemBars(activity: ComponentActivity): () -> Unit {
        val density = activity.resources.displayMetrics.density
        val status = Insets.of(0, Math.round(STATUS_BAR * density), 0, 0)
        val navigation = Insets.of(0, 0, 0, Math.round(NAVIGATION_BAR * density))
        val bars = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), status)
            .setInsets(WindowInsetsCompat.Type.navigationBars(), navigation)
            .setInsets(WindowInsetsCompat.Type.systemGestures(), navigation)
            .setInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars(), status)
            .setInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars(), navigation)
            .setVisible(WindowInsetsCompat.Type.statusBars(), true)
            .setVisible(WindowInsetsCompat.Type.navigationBars(), true)
            .build()
        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        ViewCompat.setOnApplyWindowInsetsListener(content) { _, _ -> bars }
        ViewCompat.dispatchApplyWindowInsets(content, bars)
        return { ViewCompat.dispatchApplyWindowInsets(content, bars) }
    }

    /** The real controller over empty stores and connectors that refuse: it never reaches a device. */
    private object Graph {
        fun build(): Pair<TuttiController, TargetController> {
            val context = RuntimeEnvironment.getApplication()
            val dir = File(context.filesDir, "showcase").apply { mkdirs() }
            val store = TuttiStore(preferencesStore { File(dir, "tutti.preferences_pb") }, context)
            val secure = SecureStore(preferencesStore { File(dir, "secure.preferences_pb") }, SecretCipher())
            val lan = LocalNetworkPermission(context)
            val controller = TuttiController(
                context, store, secure, ClientIdentityStore(context, SecretCipher()),
                object : TlsConnector {
                    override suspend fun connect(host: String, port: Int, identity: app.beansontoast.tutti.protocol.net.ClientIdentity, expectedPin: app.beansontoast.tutti.protocol.net.CertificatePin?) = throw IOException("showcase")
                },
                object : TcpConnector {
                    override suspend fun connect(host: String, port: Int) = throw IOException("showcase")
                },
                UnavailableSonyCloudPlane(),
                object : CastConnector {
                    override suspend fun connect(host: String, port: Int) = throw IOException("showcase")
                },
                TvDiscovery(context, lan),
                lan,
            )
            return controller to TargetController(context, controller, store, secure, HidLink(context))
        }
    }

    private companion object {
        /** Two seconds of 16 ms frames: every entrance has settled. */
        const val SETTLE_MS = 2000
        const val FRAME_MS = 16L
        const val ICON_WAITS = 10
        const val ICON_WAIT_MS = 30L


        /**
         * The bars in dp, read off a screenshot of Erwann's Pixel 10 (dark remote, 2026-11-07): the
         * top bar's chip starts 193 px down (8 dp of row padding under the status bar), the Sound
         * sheet's edge 284 px above the bottom (72 dp of peek over the gesture strip), and the
         * gesture handle sits centred in that 95 px strip.
         */
        const val STATUS_BAR = 65f
        const val NAVIGATION_BAR = 36f
    }
}

/**
 * Invented: the addresses (private range), the apps and their icons; the devices keep the app's
 * default names. Set up as on Erwann's phone: the D-pad, an icons-only dock of two rows (the round
 * row joined in, then his pins), and the starter scenes named in the phone's language.
 */
internal object Fixture {
    private fun app(id: String, name: String) = KnownApp("app.invented.$id", name)

    val apps = listOf(
        app("lumen", "Lumen"),
        app("reelclub", "Reel Club"),
        app("harbourfm", "Harbour FM"),
        app("pebble", "Pebble Kids"),
        app("atlas", "Atlas Docs"),
        app("tempo", "Tempo"),
        app("cosy", "Cosy Kitchen"),
        app("orbit", "Orbit Sport"),
        app("lantern", "Lantern"),
    )

    val recents = listOf("app.invented.lumen", "app.invented.tempo", "app.invented.reelclub")

    /**
     * Launcher art for the invented apps, standing where the TV's own icons are cached: a rich
     * tonal ground and a crisp geometric emblem each, drawn here, so no real brand appears.
     */
    private val icons: Map<String, String> by lazy {
        val dir = File(RuntimeEnvironment.getApplication().cacheDir, "showcase-icons").apply { mkdirs() }
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFAF7F2.toInt() }
        val soft = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x52FAF7F2 }
        val stroke = Paint(ink).apply {
            style = Paint.Style.STROKE
            strokeWidth = 14f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val faces: Map<String, Triple<Int, Int, (Canvas) -> Unit>> = mapOf(
            // Lumen — warm golden aperture / sun disc with subtle halo ring
            "lumen" to Triple(0xFFF0A93B.toInt(), 0xFFD07A1D.toInt()) { c ->
                c.drawCircle(96f, 96f, 52f, soft)
                c.drawCircle(96f, 96f, 34f, ink)
                c.drawCircle(96f, 96f, 13f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD88424.toInt() })
            },
            // Reel Club — cinema film frame with crisp rounded play mark
            "reelclub" to Triple(0xFFD64556.toInt(), 0xFF9F2235.toInt()) { c ->
                val frame = Paint(stroke).apply { strokeWidth = 11f; color = 0x66FAF7F2 }
                c.drawRoundRect(RectF(38f, 48f, 154f, 144f), 20f, 20f, frame)
                val play = Path().apply {
                    moveTo(80f, 70f)
                    lineTo(126f, 96f)
                    lineTo(80f, 122f)
                    close()
                }
                c.drawPath(play, ink)
            },
            // Harbour FM — broadcast tower dot + two clean concentric signal arcs
            "harbourfm" to Triple(0xFF239E96.toInt(), 0xFF136A69.toInt()) { c ->
                val wave = Paint(stroke).apply { strokeWidth = 12f }
                c.drawArc(RectF(42f, 46f, 150f, 154f), 215f, 110f, false, Paint(wave).apply { color = 0x77FAF7F2 })
                c.drawArc(RectF(66f, 70f, 126f, 130f), 215f, 110f, false, wave)
                c.drawCircle(96f, 108f, 12f, ink)
                c.drawLine(96f, 120f, 96f, 146f, wave)
            },
            // Pebble Kids — playful stacked stones / cloud smile
            "pebble" to Triple(0xFF47B36B.toInt(), 0xFF2B8049.toInt()) { c ->
                c.drawRoundRect(RectF(48f, 96f, 144f, 142f), 23f, 23f, ink)
                c.drawRoundRect(RectF(64f, 52f, 128f, 88f), 18f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCCFAF7F2.toInt() })
            },
            // Atlas Docs — clean cartographic globe with meridian & equator
            "atlas" to Triple(0xFF4E62C4.toInt(), 0xFF2E3C8B.toInt()) { c ->
                val line = Paint(stroke).apply { strokeWidth = 10f }
                c.drawCircle(96f, 96f, 48f, line)
                c.drawOval(RectF(72f, 48f, 120f, 144f), Paint(line).apply { color = 0x88FAF7F2.toInt() })
                c.drawLine(48f, 96f, 144f, 96f, Paint(line).apply { color = 0x88FAF7F2.toInt() })
            },
            // Tempo — balanced 4-bar audio equalizer wave
            "tempo" to Triple(0xFFD64B98.toInt(), 0xFF9C286C.toInt()) { c ->
                val bar = Paint(stroke).apply { strokeWidth = 14f }
                for ((x, h) in listOf(54f to 22f, 82f to 48f, 110f to 36f, 138f to 20f)) {
                    c.drawLine(x, 96f - h, x, 96f + h, bar)
                }
            },
            // Cosy Kitchen — minimal bowl with two gentle rising steam curves
            "cosy" to Triple(0xFFE67745.toInt(), 0xFFB84C24.toInt()) { c ->
                c.drawArc(RectF(48f, 66f, 144f, 150f), 0f, 180f, true, ink)
                val steam = Paint(stroke).apply { strokeWidth = 9f; color = 0xB3FAF7F2.toInt() }
                c.drawPath(Path().apply { moveTo(78f, 88f); quadTo(70f, 70f, 80f, 52f) }, steam)
                c.drawPath(Path().apply { moveTo(114f, 88f); quadTo(106f, 70f, 116f, 52f) }, steam)
            },
            // Orbit Sport — clean tilted orbital track with bright satellite dot
            "orbit" to Triple(0xFF338AE0.toInt(), 0xFF1D5CA8.toInt()) { c ->
                c.drawCircle(96f, 96f, 20f, ink)
                c.save()
                c.rotate(-28f, 96f, 96f)
                c.drawOval(RectF(36f, 68f, 156f, 124f), Paint(stroke).apply { strokeWidth = 11f; color = 0xCCFAF7F2.toInt() })
                c.drawCircle(150f, 86f, 11f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF7D166.toInt() })
                c.restore()
            },
            // Lantern — warm glowing evening lantern on midnight indigo
            "lantern" to Triple(0xFF344366.toInt(), 0xFF1E2740.toInt()) { c ->
                val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33F5C85B }
                val amber = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF5C85B.toInt() }
                val cap = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99FAF7F2.toInt() }
                c.drawCircle(96f, 98f, 56f, glow)
                c.drawRoundRect(RectF(72f, 44f, 120f, 54f), 5f, 5f, cap)
                c.drawRoundRect(RectF(66f, 58f, 126f, 134f), 22f, 22f, amber)
                c.drawRoundRect(RectF(80f, 74f, 112f, 118f), 12f, 12f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66FFFDF5 })
                c.drawRoundRect(RectF(76f, 138f, 116f, 148f), 5f, 5f, cap)
            },
        )
        faces.map { (id, face) ->
            val bitmap = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
            Canvas(bitmap).apply {
                val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(0f, 0f, 0f, 192f, face.first, face.second, Shader.TileMode.CLAMP)
                }
                drawRect(0f, 0f, 192f, 192f, bg)
                face.third(this)
            }
            val file = File(dir, "$id.png")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            "app.invented.$id" to file.path
        }.toMap()
    }

    /**
     * Writes the icons and decodes one here, on the test's main thread. `AppIcon` decodes on an IO
     * thread, and the native graphics runtime looks its JNI classes up on first use: done first
     * from a thread outside Robolectric's class loader, that lookup fails ("Class not found:
     * java/nio/FloatBuffer") and aborts the test JVM.
     */
    fun warm() {
        icons.values.forEach { checkNotNull(BitmapFactory.decodeFile(it)) { "$it does not decode" } }
    }

    /** The starters read in the phone's language, as `TuttiStore` shows a scene he never renamed. */
    private val starterNames = mapOf(
        "starter-cinema" to R.string.scene_starter_cinema,
        "starter-serie" to R.string.scene_starter_serie,
        "starter-nuit" to R.string.scene_starter_nuit,
        "starter-musique" to R.string.scene_starter_musique,
        "starter-sport" to R.string.scene_starter_sport,
        "starter-jeu" to R.string.scene_starter_jeu,
        "starter-info" to R.string.scene_starter_info,
    )

    private fun scenes() = StarterScenes.all.map { scene ->
        val name = starterNames[scene.id]?.let { RuntimeEnvironment.getApplication().getString(it) } ?: scene.name
        SceneUi(scene.copy(name = name))
    }

    private val layout = RemoteLayout(dockLabels = DockLabels.ICON)

    private val bar = TheatreState(
        connected = true,
        confirmed = mapOf(
            TheatreFeature.POWER.key to "on",
            TheatreFeature.INPUT.key to "tv",
            TheatreFeature.VOLUME.key to "18",
            TheatreFeature.MUTE.key to "off",
            TheatreFeature.SOUND_FIELD.key to "on",
            TheatreFeature.VOICE.key to "upon",
            TheatreFeature.NIGHT.key to "off",
            TheatreFeature.DRC.key to "auto",
            TheatreFeature.AUTO_VOLUME.key to "off",
            TheatreFeature.SPATIAL_360.key to "on",
            TheatreFeature.IMAX.key to "auto",
            TheatreFeature.BASS.key to "2",
            TheatreFeature.REAR_LEVEL.key to "0",
        ),
    )

    /** Read per shot: the scene names follow the locale the shot is drawn in. */
    val home: TuttiUiState get() = TuttiUiState(
        loaded = true,
        devices = Devices(TvDevice(host = "192.168.1.40"), BarDevice(host = "192.168.1.41")),
        prefs = AppPrefs(padMode = PadMode.DPAD, layout = layout),
        dock = DockConfig(
            slots = listOf(
                DockSlot(DockAction.OpenApps),
                DockSlot(DockAction.OpenKeys),
                DockSlot(DockAction.LaunchApp("app.invented.lumen", "Lumen")),
                DockSlot(DockAction.LaunchApp("app.invented.reelclub", "Reel Club")),
                DockSlot(DockAction.LaunchApp("app.invented.tempo", "Tempo")),
                DockSlot(DockAction.ToggleBar("audio.nightmode")),
            ),
        ).normalised(layout),
        links = Links(tv = Link.ONLINE, rest = Link.ONLINE, bar = Link.ONLINE, tvShown = TvShown(Link.ONLINE)),
        tv = TvState(power = PowerStatus.ACTIVE),
        remote = RemoteState(ready = true, powered = true, currentApp = "app.invented.lumen"),
        bar = bar,
        scenes = scenes(),
        volume = 18,
        powered = true,
        apps = apps,
        appIcons = icons,
    )

    /** IP control set up with a key, so Settings reads a room with everything in place. */
    val settled: TuttiUiState get() = home.copy(pskSet = true)

    /** IP control lost its pairing: the TV's tile asks first. */
    val ipLost: TuttiUiState get() = settled.copy(links = home.links.copy(rest = Link.NEEDS_PAIRING))

    /** A TV and no soundbar: the remote with no Sound sheet. */
    val noBar: TuttiUiState get() = home.copy(devices = Devices(TvDevice(host = "192.168.1.40")), links = home.links.copy(bar = Link.ABSENT), bar = TheatreState())

    /** The TV's own search field, labelled in the phone's language as the TV would. */
    fun typing(locale: String) = home.copy(
        remote = home.remote.copy(
            ime = ImeField(text = "night garden", label = if (locale == "fr") "Rechercher" else "Search", selectionStart = 12, selectionEnd = 12),
            imeShows = 1,
        ),
    )
}
