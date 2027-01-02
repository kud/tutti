package app.beansontoast.tutti.ui.settings

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import app.beansontoast.tutti.controller.Link
import app.beansontoast.tutti.controller.Links
import app.beansontoast.tutti.controller.TargetController
import app.beansontoast.tutti.controller.TuttiController
import app.beansontoast.tutti.controller.TuttiUiState
import app.beansontoast.tutti.controller.TvShown
import app.beansontoast.tutti.controller.TvState
import app.beansontoast.tutti.di.preferencesStore
import app.beansontoast.tutti.platform.bluetooth.HidLink
import app.beansontoast.tutti.platform.data.AppPrefs
import app.beansontoast.tutti.platform.data.BarDevice
import app.beansontoast.tutti.platform.data.Devices
import app.beansontoast.tutti.platform.data.DockAction
import app.beansontoast.tutti.platform.data.DockConfig
import app.beansontoast.tutti.platform.data.DockSlot
import app.beansontoast.tutti.platform.data.TuttiStore
import app.beansontoast.tutti.platform.data.TvDevice
import app.beansontoast.tutti.platform.data.VibrationLevel
import app.beansontoast.tutti.platform.discovery.TvDiscovery
import app.beansontoast.tutti.platform.net.LocalNetworkPermission
import app.beansontoast.tutti.platform.security.ClientIdentityStore
import app.beansontoast.tutti.platform.security.SecretCipher
import app.beansontoast.tutti.platform.security.SecureStore
import app.beansontoast.tutti.protocol.atv.RemoteState
import app.beansontoast.tutti.protocol.bravia.PowerStatus
import app.beansontoast.tutti.protocol.cast.CastConnector
import app.beansontoast.tutti.protocol.grpc.UnavailableSonyCloudPlane
import app.beansontoast.tutti.protocol.net.TcpConnector
import app.beansontoast.tutti.protocol.net.TlsConnector
import app.beansontoast.tutti.protocol.theatre.TheatreFeature
import app.beansontoast.tutti.protocol.theatre.TheatreState
import app.beansontoast.tutti.ui.theme.TuttiTheme
import java.io.File
import java.io.IOException
import java.time.Duration
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Settings' pickers (Display & feedback, Soundbar) in both locales and themes, to judge the
 * segmented rows and the choice sheet. Invented fixtures. Skipped unless `TUTTI_RENDERS` names an
 * output folder:
 *
 *     TUTTI_RENDERS=<dir> ./gradlew --offline :app:testGithubDebugUnitTest --tests '*PickerRenders*'
 *
 * Writes `<dir>/<locale>/<shot>-<light|dark>.png` at 1080x2400.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi")
class PickerRenders {
    private val out: File? = System.getenv("TUTTI_RENDERS")?.takeIf { it.isNotBlank() }?.let(::File)

    @Test fun home() = shootContent("settings-home") { _, state ->
        SettingsScreen(state, onBack = {}, onOpen = {})
    }

    @Test fun display() = shoot("settings-display", SettingsCategory.DISPLAY, Fixture.essentials)

    @Test fun feedback() = shoot("settings-feedback", SettingsCategory.FEEDBACK, Fixture.essentials)

    @Test fun soundbar() = shootContent("settings-soundbar") { controller, state ->
        BarSettingsScreen(state, controller, onBack = {})
    }

    @Test fun layoutEditor() = shootContent("layout-editor") { controller, state ->
        app.beansontoast.tutti.ui.remote.LayoutEditorScreen(state, controller, onClose = {})
    }

    private fun shoot(name: String, category: SettingsCategory, state: TuttiUiState) =
        shootContent(name, state) { controller, s ->
            SettingsPageScreen(category, s, controller, onBack = {}, onOpenDiagnostic = {}, onPair = {}, onAddBar = {}, onOpenTechnical = {})
        }

    private fun shootContent(
        name: String,
        state: TuttiUiState = Fixture.essentials,
        body: @androidx.compose.runtime.Composable (TuttiController, TuttiUiState) -> Unit,
    ) {
        val dir = out
        assumeTrue("TUTTI_RENDERS not set", dir != null)
        val (controller, _) = graph()
        for (locale in listOf("fr", "en")) {
            for (dark in listOf(false, true)) {
                RuntimeEnvironment.setQualifiers("$locale-w360dp-h800dp-${if (dark) "night" else "notnight"}-xxhdpi")
                val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
                activity.setContent {
                    TuttiTheme(darkTheme = dark, dynamicColor = false) {
                        body(controller, state)
                    }
                }
                repeat(16) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(125)) }
                val view = activity.window.decorView
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bitmap))
                val file = File(dir!!, "$locale/$name-${if (dark) "dark" else "light"}.png")
                file.parentFile!!.mkdirs()
                file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) { "$file not written" } }
                activity.finish()
            }
        }
    }

    /** The real controller over empty stores and connectors that refuse: it never reaches a device. */
    private fun graph(): Pair<TuttiController, TargetController> {
        val context = RuntimeEnvironment.getApplication()
        val dir = File(context.filesDir, "renders").apply { mkdirs() }
        val store = TuttiStore(preferencesStore { File(dir, "tutti.preferences_pb") }, context)
        val secure = SecureStore(preferencesStore { File(dir, "secure.preferences_pb") }, SecretCipher())
        val lan = LocalNetworkPermission(context)
        val controller = TuttiController(
            context, store, secure, ClientIdentityStore(context, SecretCipher()),
            object : TlsConnector {
                override suspend fun connect(host: String, port: Int, identity: app.beansontoast.tutti.protocol.net.ClientIdentity, expectedPin: app.beansontoast.tutti.protocol.net.CertificatePin?) = throw IOException("render")
            },
            object : TcpConnector {
                override suspend fun connect(host: String, port: Int) = throw IOException("render")
            },
            UnavailableSonyCloudPlane(),
            object : CastConnector {
                override suspend fun connect(host: String, port: Int) = throw IOException("render")
            },
            TvDiscovery(context, lan),
            lan,
        )
        return controller to TargetController(context, controller, store, secure, HidLink(context))
    }

    private object Fixture {
        private val bar = TheatreState(
            connected = true,
            confirmed = mapOf(
                TheatreFeature.POWER.key to "on",
                TheatreFeature.INPUT.key to "tv",
                TheatreFeature.DRC.key to "auto",
                TheatreFeature.IMAX.key to "off",
                TheatreFeature.HDMI_ARC.key to "earc",
                TheatreFeature.HDMI_PASSTHROUGH.key to "auto",
            ),
        )

        val essentials = TuttiUiState(
            loaded = true,
            devices = Devices(TvDevice(host = "192.168.1.40"), BarDevice(host = "192.168.1.41")),
            links = Links(tv = Link.ONLINE, rest = Link.ONLINE, bar = Link.ONLINE, tvShown = TvShown(Link.ONLINE)),
            bar = bar,
            prefs = AppPrefs(vibration = VibrationLevel.ESSENTIALS),
        )
    }
}
