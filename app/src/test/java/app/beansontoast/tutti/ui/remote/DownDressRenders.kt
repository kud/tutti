package app.beansontoast.tutti.ui.remote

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
import app.beansontoast.tutti.controller.TvLevel
import app.beansontoast.tutti.controller.TvShown
import app.beansontoast.tutti.controller.TvState
import app.beansontoast.tutti.di.preferencesStore
import app.beansontoast.tutti.platform.bluetooth.HidLink
import app.beansontoast.tutti.platform.data.BarDevice
import app.beansontoast.tutti.platform.data.Devices
import app.beansontoast.tutti.platform.data.DockAction
import app.beansontoast.tutti.platform.data.DockConfig
import app.beansontoast.tutti.platform.data.DockLabels
import app.beansontoast.tutti.platform.data.DockSlot
import app.beansontoast.tutti.platform.data.TuttiStore
import app.beansontoast.tutti.platform.data.TvDevice
import app.beansontoast.tutti.platform.discovery.TvDiscovery
import app.beansontoast.tutti.platform.net.LocalNetworkPermission
import app.beansontoast.tutti.platform.security.ClientIdentityStore
import app.beansontoast.tutti.platform.security.SecretCipher
import app.beansontoast.tutti.platform.security.SecureStore
import app.beansontoast.tutti.protocol.apps.AppShortcut
import app.beansontoast.tutti.protocol.atv.RemoteState
import app.beansontoast.tutti.protocol.bravia.BraviaService
import app.beansontoast.tutti.protocol.bravia.Capabilities
import app.beansontoast.tutti.protocol.bravia.MethodInfo
import app.beansontoast.tutti.protocol.bravia.PowerStatus
import app.beansontoast.tutti.protocol.cast.CastConnector
import app.beansontoast.tutti.protocol.grpc.UnavailableSonyCloudPlane
import app.beansontoast.tutti.protocol.net.TcpConnector
import app.beansontoast.tutti.protocol.net.TlsConnector
import app.beansontoast.tutti.protocol.theatre.TheatreFeature
import app.beansontoast.tutti.protocol.theatre.TheatreState
import app.beansontoast.tutti.ui.theme.TuttiTheme
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.IOException
import java.time.Duration

/**
 * The remote with the TV out of reach and the bar connected, beside the same room all up, to judge
 * the down dress, in the dock's default dress and in icons only, with YouTube pinned to its
 * Subscriptions tab so a destination badge is in the row. Invented fixtures: private-range addresses, the app's default device names.
 * Skipped unless `TUTTI_RENDERS` names an output folder:
 *
 *     TUTTI_RENDERS=<dir> ./gradlew --offline :app:testGithubDebugUnitTest --tests '*DownDressRenders*'
 *
 * Writes `<dir>/<locale>/<shot>-<light|dark>.png` at 1080x2400.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi")
class DownDressRenders {
    private val out: File? = System.getenv("TUTTI_RENDERS")?.takeIf { it.isNotBlank() }?.let(::File)

    @Test fun unreachable() = shoot("remote-tv-unreachable", Fixture.unreachable)

    @Test fun connected() = shoot("remote-connected", Fixture.online)

    // The TV alone, no bar: the same floor as with one, the Sound sheet simply absent (2026-12-18).
    @Test fun connectedNoBar() = shoot("remote-connected-no-bar", Fixture.tvAlone)

    // Icons only, the dress where a destination badge overhangs the face with no name beside it:
    // the down fade once clipped it (2026-11-15).
    @Test fun unreachableIcons() = shoot("remote-tv-unreachable-icons", Fixture.unreachable.iconsOnly())

    @Test fun connectedIcons() = shoot("remote-connected-icons", Fixture.online.iconsOnly())

    // The Sound sheet open, the sound on the bar, on the TV's speakers, and on a TV that can't say (2027-01-01).
    @Test fun soundOnTheBar() = sheet("sound-bar", Fixture.sound("audioSystem"))

    @Test fun soundOnTheTv() = sheet("sound-tv", Fixture.sound("speaker"))

    @Test fun soundUnreported() = sheet("sound-unreported", Fixture.sound(null))

    @Test fun railOnTheTv() = shoot("remote-sound-tv", Fixture.sound("speaker"))

    @Test fun railUnsure() = shoot("remote-sound-unsure", Fixture.sound(null))

    @Test fun railOnTheBar() = shoot("remote-sound-bar", Fixture.sound("audioSystem"))

    private fun sheet(name: String, state: TuttiUiState) = shoot(name, state) { controller, _ ->
        androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow) { SoundSheet(state, controller) }
    }

    private fun shoot(name: String, state: TuttiUiState) = shoot(name, state) { controller, target ->
        RemoteScreen(state, controller, target, onOpenScenes = {}, onOpenSettings = {}, onEditScene = {})
    }

    private fun shoot(name: String, state: TuttiUiState, content: @androidx.compose.runtime.Composable (TuttiController, TargetController) -> Unit) {
        val dir = out
        assumeTrue("TUTTI_RENDERS not set", dir != null)
        val (controller, target) = graph()
        for (locale in listOf("fr", "en")) {
            for (dark in listOf(false, true)) {
                RuntimeEnvironment.setQualifiers("$locale-w360dp-h800dp-${if (dark) "night" else "notnight"}-xxhdpi")
                val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
                activity.setContent {
                    TuttiTheme(darkTheme = dark, dynamicColor = false) {
                        content(controller, target)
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

    private fun TuttiUiState.iconsOnly() = copy(prefs = prefs.copy(layout = prefs.layout.copy(dockLabels = DockLabels.ICON)))

    private object Fixture {
        private val bar = TheatreState(
            connected = true,
            confirmed = mapOf(
                TheatreFeature.POWER.key to "on",
                TheatreFeature.INPUT.key to "tv",
                TheatreFeature.VOLUME.key to "12",
                TheatreFeature.MUTE.key to "off",
                TheatreFeature.NIGHT.key to "off",
                TheatreFeature.VOICE.key to "upon",
            ),
        )

        val online = TuttiUiState(
            loaded = true,
            devices = Devices(TvDevice(host = "192.168.1.40"), BarDevice(host = "192.168.1.41")),
            dock = DockConfig(
                slots = DockConfig.DEFAULT_SLOTS + listOf(
                    DockSlot(DockAction.LaunchApp("com.google.android.youtube.tv", "YouTube", AppShortcut.SUBSCRIPTIONS.link)),
                    DockSlot(DockAction.LaunchApp("com.netflix.ninja", "Netflix")),
                ),
            ),
            links = Links(tv = Link.ONLINE, rest = Link.ONLINE, bar = Link.ONLINE, tvShown = TvShown(Link.ONLINE)),
            tv = TvState(power = PowerStatus.ACTIVE),
            remote = RemoteState(ready = true, powered = true),
            bar = bar,
            volume = 12,
            powered = true,
        )

        /** IP control set up, the TV reporting [output], or taking it without saying when null. */
        fun sound(output: String?): TuttiUiState {
            val audio = listOfNotNull("setSoundSettings", "getSoundSettings".takeIf { output != null }).map { MethodInfo(it, "1.1") }
            val onTv = output != "audioSystem"
            return online.copy(
                pskSet = true,
                tv = online.tv.copy(soundOutput = output, capabilities = Capabilities(mapOf(BraviaService.AUDIO to audio))),
                prefs = online.prefs.copy(tvSoundOutput = output ?: "speaker"),
                soundOnTv = onTv,
                sound = app.beansontoast.tutti.protocol.sound.SoundVerdict(app.beansontoast.tutti.protocol.sound.SoundOutput.of(output ?: "speaker"), sure = output != null),
                soundSure = output != null,
                tvLevel = TvLevel(24, 100, muted = false).takeIf { onTv },
            )
        }

        val tvAlone = online.copy(
            devices = Devices(TvDevice(host = "192.168.1.40")),
            links = Links(tv = Link.ONLINE, rest = Link.ONLINE, tvShown = TvShown(Link.ONLINE)),
            bar = TheatreState(),
            volume = null,
        )

        val unreachable = online.copy(
            links = Links(tv = Link.UNREACHABLE, rest = Link.UNREACHABLE, bar = Link.ONLINE, tvShown = TvShown(Link.UNREACHABLE)),
            tv = TvState(),
            remote = RemoteState(),
        )
    }
}
