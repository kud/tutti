package app.beansontoast.tutti.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.beansontoast.tutti.R
import app.beansontoast.tutti.protocol.cast.CastSayAgain
import app.beansontoast.tutti.ui.common.LocalRowSurface
import app.beansontoast.tutti.ui.common.RowIcon
import app.beansontoast.tutti.ui.common.SegmentedOption
import app.beansontoast.tutti.ui.common.SegmentedTrack
import app.beansontoast.tutti.ui.common.SettingsGroup

/**
 * How far Say again? goes back: one full-width row of segments, 10, 15, 20 or 30 s (synced with
 * the other preferences). Self-contained so it can move with the Settings pages.
 */
@Composable
internal fun SayAgainSetting(seconds: Int, onChange: (Int) -> Unit) {
    val current = CastSayAgain.seconds(seconds)
    SettingsGroup(stringResource(R.string.say_again_settings_group)) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(LocalRowSurface.current)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RowIcon(R.drawable.ic_replay, Modifier)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.say_again_settings), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.say_again_settings_detail),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SegmentedTrack(Modifier.padding(top = 10.dp)) {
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
        }
    }
}
