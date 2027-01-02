package app.beansontoast.tutti.ui.remote

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import app.beansontoast.tutti.controller.Link
import app.beansontoast.tutti.controller.TuttiUiState
import app.beansontoast.tutti.controller.TvShown
import app.beansontoast.tutti.showcase.Fixture
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The chip never changes height with the connection (Erwann, 2026-12-28): connecting, online with
 * nothing to add, online with what is on screen and one device down all take the same room, so the
 * remote under it never moves.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SystemChipHeightTest {
    @get:Rule val rule = createComposeRule()

    /** The app's icon decodes off the main thread: see [Fixture.warm]. */
    @Before fun warm() = Fixture.warm()

    @Test
    fun everyStateTakesTheSameHeight() {
        val home = Fixture.home
        val states: List<Pair<TuttiUiState, Boolean>> = listOf(
            home to true,
            home to false,
            home.copy(links = home.links.copy(tv = Link.CONNECTING, tvShown = TvShown(Link.CONNECTING))) to true,
            home.copy(links = home.links.copy(bar = Link.UNREACHABLE)) to true,
            home.copy(
                links = home.links.copy(
                    tv = Link.UNREACHABLE,
                    rest = Link.UNREACHABLE,
                    bar = Link.UNREACHABLE,
                    tvShown = TvShown(Link.UNREACHABLE),
                ),
            ) to true,
        )
        var index by mutableIndex()
        rule.setContent {
            MaterialTheme {
                val (state, showNow) = states[index]
                SystemChip(state, onClick = {}, modifier = Modifier.testTag("chip"), showNow = showNow)
            }
        }
        val heights = states.indices.map { i ->
            index = i
            rule.waitForIdle()
            rule.onNodeWithTag("chip").getBoundsInRoot().let { it.bottom - it.top }
        }
        heights.forEachIndexed { i, h -> assertEquals("state $i", heights.first(), h) }
    }

    private fun mutableIndex() = androidx.compose.runtime.mutableIntStateOf(0)
}
