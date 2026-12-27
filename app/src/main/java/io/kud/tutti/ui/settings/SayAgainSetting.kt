package io.kud.tutti.ui.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.kud.tutti.R
import io.kud.tutti.protocol.cast.CastSayAgain
import io.kud.tutti.ui.common.SegmentedOption
import io.kud.tutti.ui.common.SegmentedTrack
import io.kud.tutti.ui.common.SettingsGroup
import io.kud.tutti.ui.common.SettingsRow

/**
 * How far Say again? goes back: one row of segments, 10, 15, 20 or 30 s (synced with the other
 * preferences). Self-contained so it can move with the Settings pages.
 */
@Composable
internal fun SayAgainSetting(seconds: Int, onChange: (Int) -> Unit) {
    val current = CastSayAgain.seconds(seconds)
    SettingsGroup(stringResource(R.string.say_again_settings_group)) {
        SettingsRow(
            title = stringResource(R.string.say_again_settings),
            detail = stringResource(R.string.say_again_settings_detail),
            icon = R.drawable.ic_replay,
            footer = {
                SegmentedTrack(Modifier.padding(top = 8.dp)) {
                    CastSayAgain.SECONDS.forEach { choice ->
                        val label = stringResource(R.string.say_again_seconds_label, choice)
                        SegmentedOption(
                            label = stringResource(R.string.say_again_seconds, choice),
                            selected = choice == current,
                            onClick = { onChange(choice) },
                            modifier = Modifier.semantics { contentDescription = label },
                        )
                    }
                }
            },
        )
    }
}
