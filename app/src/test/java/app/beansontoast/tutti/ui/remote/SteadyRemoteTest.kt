package app.beansontoast.tutti.ui.remote

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import app.beansontoast.tutti.controller.Link
import app.beansontoast.tutti.controller.SceneStatus
import app.beansontoast.tutti.controller.TvShown
import app.beansontoast.tutti.protocol.hid.RemoteLink
import app.beansontoast.tutti.showcase.Fixture
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Nothing on the top of the remote moves with the data (Erwann, 2026-12-28: « Le layout bouge
 * toujours un peu en fonction des data […] surtout le bouton en haut à gauche »): the chip keeps its
 * size and its name keeps its place whatever the second line says or the keys control, and a scene
 * coming on leaves the pills beside it where they were.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h923dp")
class SteadyRemoteTest {
    @get:Rule val rule = createComposeRule()

    /** The app's icon decodes off the main thread: see [Fixture.warm]. */
    @Before fun warm() = Fixture.warm()

    private fun row(name: String, kind: TargetKind, link: RemoteLink) = TargetRow(name, name, kind, link, current = true)

    /** Draws [content] once per case and returns what [measure] reads for each. */
    private fun <T> each(cases: Int, content: @Composable (Int) -> Unit, measure: () -> T): List<T> {
        var index by mutableIntStateOf(0)
        rule.setContent { MaterialTheme { content(index) } }
        return (0 until cases).map { i ->
            index = i
            rule.waitForIdle()
            measure()
        }
    }

    private fun <T> assertSteady(seen: List<T>) = seen.forEachIndexed { i, it -> assertEquals("case $i", seen.first(), it) }

    @Test
    fun theNameStaysPutWhateverTheSecondLineSays() {
        val home = Fixture.home
        val connecting = home.copy(links = home.links.copy(tv = Link.CONNECTING, tvShown = TvShown(Link.CONNECTING)))
        val cases = listOf(home to true, home to false, connecting to true)
        val seen: List<DpRect> = each(
            cases.size,
            { i -> SystemChip(cases[i].first, onClick = {}, modifier = Modifier.width(260.dp), showNow = cases[i].second) },
        ) { rule.onNodeWithText("Living room", substring = true, useUnmergedTree = true).getBoundsInRoot() }
        assertSteady(seen.map { it.top })
    }

    @Test
    fun theChipKeepsItsWidthWhateverTheKeysControl() {
        val targets = listOf(
            row("BRAVIA 8", TargetKind.TV, RemoteLink.LAN),
            row("BRAVIA 8", TargetKind.TV, RemoteLink.BLUETOOTH),
            row("Mac", TargetKind.COMPUTER, RemoteLink.BLUETOOTH),
            row("The long name of a laptop", TargetKind.COMPUTER, RemoteLink.NONE),
        )
        val seen = each(
            targets.size,
            { i ->
                Row(Modifier.width(260.dp)) {
                    val target = targets[i]
                    SystemChip(Fixture.home, onClick = {}, modifier = Modifier.weight(1f).testTag("chip"), keysGo = targetWords(target, target.link))
                    TargetChip(target, onOpen = {}, modifier = Modifier.testTag("target"))
                }
            },
        ) { rule.onNodeWithTag("chip").getBoundsInRoot() to rule.onNodeWithTag("target").getBoundsInRoot() }
        assertSteady(seen)
    }

    @Test
    fun aSceneComingOnKeepsItsPillsWidth() {
        val scene = Fixture.home.scenes.first()
        val statuses = listOf(SceneStatus.IDLE, SceneStatus.ACTIVE)
        val seen = each(
            statuses.size,
            { i -> ScenePill(scene.copy(status = statuses[i]), onClick = {}, onLongClick = {}, modifier = Modifier.testTag("pill")) },
        ) { rule.onNodeWithTag("pill").getBoundsInRoot() }
        assertSteady(seen)
    }
}
