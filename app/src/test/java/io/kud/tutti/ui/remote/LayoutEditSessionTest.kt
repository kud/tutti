package io.kud.tutti.ui.remote

import io.kud.tutti.controller.TuttiController
import io.kud.tutti.di.preferencesStore
import io.kud.tutti.platform.data.DockAction
import io.kud.tutti.platform.data.DockSlot
import io.kud.tutti.platform.data.Hand
import io.kud.tutti.platform.data.TuttiStore
import io.kud.tutti.platform.discovery.TvDiscovery
import io.kud.tutti.platform.net.LocalNetworkPermission
import io.kud.tutti.platform.security.ClientIdentityStore
import io.kud.tutti.platform.security.SecretCipher
import io.kud.tutti.platform.security.SecureStore
import io.kud.tutti.protocol.cast.CastConnector
import io.kud.tutti.protocol.grpc.UnavailableSonyCloudPlane
import io.kud.tutti.protocol.net.TcpConnector
import io.kud.tutti.protocol.net.TlsConnector
import io.kud.tutti.ui.Screen
import io.kud.tutti.ui.ScreenKey
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Edit layout session semantics: Cancel rolls back every layout and dock change to the opening
 * snapshot, Done keeps them, and the navigation stack preserves whether the editor was opened
 * from the Remote or from Settings.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LayoutEditSessionTest {
    private fun newController(name: String): TuttiController {
        val context = RuntimeEnvironment.getApplication()
        val dir = File(context.filesDir, "layout-edit-$name-${System.nanoTime()}").apply { mkdirs() }
        val store = TuttiStore(preferencesStore { File(dir, "tutti.preferences_pb") }, context)
        val secure = SecureStore(preferencesStore { File(dir, "secure.preferences_pb") }, SecretCipher())
        val lan = LocalNetworkPermission(context)
        return TuttiController(
            context, store, secure, ClientIdentityStore(context, SecretCipher()),
            object : TlsConnector {
                override suspend fun connect(host: String, port: Int, identity: io.kud.tutti.protocol.net.ClientIdentity, expectedPin: io.kud.tutti.protocol.net.CertificatePin?) = throw IOException("test")
            },
            object : TcpConnector {
                override suspend fun connect(host: String, port: Int) = throw IOException("test")
            },
            UnavailableSonyCloudPlane(),
            object : CastConnector {
                override suspend fun connect(host: String, port: Int) = throw IOException("test")
            },
            TvDiscovery(context, lan),
            lan,
        )
    }

    @Test
    fun `cancel rolls back layout and dock edits to the opening snapshot`() = runBlocking {
        val controller = newController("cancel")
        val initial = controller.state.first { it.loaded }
        val initialLayout = initial.prefs.layout
        val initialDock = initial.dock

        controller.beginLayoutEdit()
        assertFalse(controller.hasLayoutEditChanges())

        controller.updateLayout { it.copy(hand = Hand.LEFT, scenes = !it.scenes) }
        controller.saveSlot(0, DockSlot(DockAction.OpenApps))
        val edited = controller.state.first {
            it.prefs.layout.hand == Hand.LEFT && it.prefs.layout.scenes != initialLayout.scenes && it.dock.slot(0).primary == DockAction.OpenApps
        }
        assertTrue(controller.hasLayoutEditChanges(edited))

        // Calling beginLayoutEdit again (e.g. after rotation) must keep the original snapshot.
        controller.beginLayoutEdit()
        assertTrue(controller.hasLayoutEditChanges(edited))

        controller.cancelLayoutEdit()
        val restored = controller.state.first {
            it.prefs.layout == initialLayout && it.dock == initialDock
        }
        assertEquals(initialLayout, restored.prefs.layout)
        assertEquals(initialDock, restored.dock)
        assertFalse(controller.hasLayoutEditChanges(restored))
    }

    @Test
    fun `commit keeps layout and dock edits and drops the snapshot`() = runBlocking {
        val controller = newController("commit")
        controller.state.first { it.loaded }

        controller.beginLayoutEdit()
        controller.updateLayout { it.copy(hand = Hand.LEFT) }
        val edited = controller.state.first { it.prefs.layout.hand == Hand.LEFT }
        assertTrue(controller.hasLayoutEditChanges(edited))

        controller.commitLayoutEdit()
        assertFalse(controller.hasLayoutEditChanges(edited))
        assertEquals(Hand.LEFT, controller.state.value.prefs.layout.hand)
    }

    @Test
    fun `back stack preserves whether layout editor was opened from remote or settings`() {
        val fromRemote = listOf(Screen.Remote, Screen.LayoutEditor)
        assertEquals(fromRemote, ScreenKey.stack(fromRemote.map(ScreenKey::of)))

        val fromSettings = listOf(Screen.Remote, Screen.Settings, Screen.LayoutEditor)
        assertEquals(fromSettings, ScreenKey.stack(fromSettings.map(ScreenKey::of)))
    }
}
