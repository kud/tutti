package app.beansontoast.tutti.ui.about

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import app.beansontoast.tutti.R
import app.beansontoast.tutti.controller.Link
import app.beansontoast.tutti.controller.Links
import app.beansontoast.tutti.controller.TargetController
import app.beansontoast.tutti.controller.TuttiController
import app.beansontoast.tutti.controller.TuttiUiState
import app.beansontoast.tutti.controller.TvShown
import app.beansontoast.tutti.controller.TvState
import app.beansontoast.tutti.di.preferencesStore
import app.beansontoast.tutti.platform.bluetooth.HidLink
import app.beansontoast.tutti.platform.data.BarDevice
import app.beansontoast.tutti.platform.data.Devices
import app.beansontoast.tutti.platform.data.TuttiStore
import app.beansontoast.tutti.platform.data.TvDevice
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
import app.beansontoast.tutti.ui.common.LocalMessages
import app.beansontoast.tutti.ui.common.MessageHost
import app.beansontoast.tutti.ui.common.Messages
import app.beansontoast.tutti.ui.remote.RemoteScreen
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
 * What's new as it is drawn: the page (the github build's notes) and the once-after-an-update
 * message over the remote, from invented fixtures. Skipped unless `TUTTI_RENDERS` names a folder:
 *
 *     TUTTI_RENDERS=<dir> ./gradlew :app:testGithubDebugUnitTest --tests '*WhatsNewRenders*'
 *
 * Writes `<dir>/<locale>/whats-new-<shot>-<light|dark>.png` at 1080x2400.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi")
class WhatsNewRenders {
    private val out: File? = System.getenv("TUTTI_RENDERS")?.takeIf { it.isNotBlank() }?.let(::File)

    @Test fun page() = shoot("whats-new-page") { _, _ -> WhatsNewScreen(onBack = {}, release = ReleaseNotes.latest) }

    @Test fun pageScrolled() = shoot("whats-new-page-end") { _, _ ->
        // The same page with only its last group, to show the foot of a long list.
        WhatsNewScreen(onBack = {}, release = ReleaseNotes.latest.copy(new = emptyList()))
    }

    @Test fun message() = shoot("whats-new-message") { controller, target ->
        val messages = remember { Messages() }
        val context = LocalResources.current
        CompositionLocalProvider(LocalMessages provides messages) {
            Box(Modifier.fillMaxSize()) {
                RemoteScreen(Fixture.home, controller, target, onOpenScenes = {}, onOpenSettings = {}, onEditScene = {})
                MessageHost()
            }
        }
        LaunchedEffect(Unit) {
            messages.show(
                context.getString(R.string.whats_new_message, ReleaseNotes.latest.version.toString()),
                actionLabel = context.getString(R.string.whats_new_action),
                onAction = {},
                long = true,
            )
        }
    }

    private fun shoot(name: String, screen: @Composable (TuttiController, TargetController) -> Unit) {
        val dir = out
        assumeTrue("TUTTI_RENDERS not set", dir != null)
        val (controller, target) = graph()
        for (locale in listOf("en", "fr")) {
            for (dark in listOf(false, true)) {
                RuntimeEnvironment.setQualifiers("$locale-w360dp-h800dp-${if (dark) "night" else "notnight"}-xxhdpi")
                val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
                activity.setContent { TuttiTheme(darkTheme = dark, dynamicColor = false) { screen(controller, target) } }
                // A second and a half: the message has come in and not yet gone.
                repeat(12) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(125)) }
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
        val dir = File(context.filesDir, "whats-new-renders").apply { mkdirs() }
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

    /** Invented: private-range addresses, the devices' default names. */
    private object Fixture {
        val home = TuttiUiState(
            loaded = true,
            devices = Devices(TvDevice(host = "192.168.1.40"), BarDevice(host = "192.168.1.41")),
            links = Links(tv = Link.ONLINE, rest = Link.ONLINE, bar = Link.ONLINE, tvShown = TvShown(Link.ONLINE)),
            tv = TvState(power = PowerStatus.ACTIVE),
            remote = RemoteState(ready = true, powered = true),
            bar = TheatreState(
                connected = true,
                confirmed = mapOf(
                    TheatreFeature.POWER.key to "on",
                    TheatreFeature.INPUT.key to "tv",
                    TheatreFeature.VOLUME.key to "12",
                    TheatreFeature.MUTE.key to "off",
                ),
            ),
            volume = 12,
            powered = true,
        )
    }
}
