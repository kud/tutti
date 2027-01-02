package app.beansontoast.tutti.ui.settings

import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.beansontoast.tutti.R
import app.beansontoast.tutti.auto.AutoPlayback
import app.beansontoast.tutti.controller.TuttiController
import app.beansontoast.tutti.controller.TuttiUiState
import app.beansontoast.tutti.controller.VolumeRules
import app.beansontoast.tutti.platform.data.AppPrefs
import app.beansontoast.tutti.protocol.apps.AppHistory
import app.beansontoast.tutti.protocol.auto.NightHours
import app.beansontoast.tutti.protocol.scenes.AppProfiles
import app.beansontoast.tutti.ui.common.OptionsRow
import app.beansontoast.tutti.ui.common.RevealRow
import app.beansontoast.tutti.ui.common.SettingsGroup
import app.beansontoast.tutti.ui.common.SettingsRow
import app.beansontoast.tutti.ui.common.SwitchRow
import app.beansontoast.tutti.ui.scenes.appName
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Settings › Automatic: pause during calls, sound that follows the hour, and per-app scene
 * profiles (with one-tap smart defaults). Every choice syncs with the rest of the preferences;
 * the phone permission is this phone's own.
 */
@Composable
internal fun AutomaticGroup(state: TuttiUiState, controller: TuttiController) {
    val prefs = state.prefs
    // Its own page (Settings › Automatic), whose title names it: no header of its own.
    SettingsGroup(null, Modifier.padding(top = 8.dp)) {
        CallPauseRow(prefs.pauseForCalls, controller::setPauseForCalls)
        NightHoursRows(prefs, controller)
    }
    AppScenesGroup(state, controller)
}

private const val NO_SCENE = ""

/**
 * "Scenes follow apps": surfaces the synced [app.beansontoast.tutti.protocol.scenes.AppProfile] rules in
 * Settings › Automatic so each installed streaming or music app can apply a scene's picture and
 * soundbar settings automatically without switching inputs.
 */
@Composable
private fun AppScenesGroup(state: TuttiUiState, controller: TuttiController) {
    val scenes = state.scenes.map { it.scene }
    if (scenes.isEmpty()) return
    val installed = state.visibleApps.map { it.packageName }.toSet()
    val curated = AppProfiles.CINEMA_APPS + AppProfiles.MUSIC_APPS + AppProfiles.SERIES_APPS
    val front = state.remote.currentApp?.takeIf { it !in AppHistory.PASS_THROUGH }
    val shownApps = (
        state.profiles.map { it.appPackage } +
            installed.filter { it in curated } +
            listOfNotNull(front)
        ).distinct()
    val suggestions = AppProfiles.suggested(installed, scenes, state.profiles)
    if (shownApps.isEmpty() && suggestions.isEmpty()) return

    val noneLabel = stringResource(R.string.auto_scenes_none)
    val sceneOptions = listOf(NO_SCENE to noneLabel) + scenes.map { it.id to it.name }
    val profileByApp = state.profiles.associate { it.appPackage to it.sceneId }

    SettingsGroup(stringResource(R.string.auto_scenes_group)) {
        SettingsRow(
            title = stringResource(R.string.auto_scenes_hint),
            icon = R.drawable.ic_scene,
        )
        if (suggestions.isNotEmpty()) {
            SettingsRow(
                title = stringResource(R.string.auto_scenes_suggest),
                detail = stringResource(R.string.auto_scenes_suggest_detail),
                icon = R.drawable.ic_bolt,
                onClick = controller::applySuggestedProfiles,
            )
        }
        shownApps.forEach { pkg ->
            val current = profileByApp[pkg] ?: NO_SCENE
            val label = state.apps.firstOrNull { it.packageName == pkg }?.name ?: appName(pkg)
            OptionsRow(
                label = label,
                selected = current,
                valueLabel = sceneOptions.firstOrNull { it.first == current }?.second ?: noneLabel,
                options = sceneOptions,
                onSelect = { chosen ->
                    controller.setProfile(pkg, chosen.takeIf { it.isNotEmpty() })
                },
            )
        }
    }
}

@Composable
private fun CallPauseRow(enabled: Boolean, onChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(AutoPlayback.callPermission(context)) }
    var refused by remember { mutableStateOf(false) }
    var explaining by remember { mutableStateOf(false) }
    // A grant made in Android's settings while tutti was away shows on return.
    LifecycleResumeEffect(context) {
        granted = AutoPlayback.callPermission(context)
        if (granted) refused = false
        onPauseOrDispose { }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        refused = !ok
        if (ok) onChange(true)
    }
    SwitchRow(
        label = stringResource(R.string.auto_calls),
        supporting = stringResource(R.string.auto_calls_summary),
        checked = enabled,
        onCheckedChange = { on ->
            when {
                !on -> onChange(false)
                granted -> onChange(true)
                else -> explaining = true
            }
        },
        icon = R.drawable.ic_call,
        notice = when {
            refused -> stringResource(R.string.auto_calls_refused)
            enabled && !granted -> stringResource(R.string.auto_calls_missing)
            else -> null
        },
        footer = when {
            refused -> {
                { TextButton(onClick = { openAppSettings(context) }) { Text(stringResource(R.string.auto_open_settings)) } }
            }
            enabled && !granted -> {
                { TextButton(onClick = { explaining = true }) { Text(stringResource(R.string.auto_allow)) } }
            }
            else -> null
        },
    )
    if (explaining) {
        AlertDialog(
            onDismissRequest = { explaining = false },
            title = { Text(stringResource(R.string.auto_calls_why_title)) },
            text = { Text(stringResource(R.string.auto_calls_why)) },
            confirmButton = {
                TextButton(onClick = {
                    explaining = false
                    ask.launch(Manifest.permission.READ_PHONE_STATE)
                }) { Text(stringResource(R.string.auto_calls_continue)) }
            },
            dismissButton = { TextButton(onClick = { explaining = false }) { Text(stringResource(R.string.auto_not_now)) } },
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.NightHoursRows(prefs: AppPrefs, controller: TuttiController) {
    val context = LocalContext.current
    val window = prefs.nightHours
    val formatter = remember { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT) }
    val from = minuteText(window.start, formatter)
    val until = minuteText(window.end, formatter)
    val dayLine = VolumeRules.threshold(prefs.volumeGuardLevel)
    SwitchRow(
        label = stringResource(R.string.auto_night),
        supporting = when {
            !window.enabled -> stringResource(R.string.auto_night_off_summary)
            prefs.volumeGuard -> stringResource(R.string.auto_night_summary, from, until, NightHours.guardLine(dayLine), dayLine)
            else -> stringResource(R.string.auto_night_summary_no_guard, from, until)
        },
        checked = window.enabled,
        onCheckedChange = { on -> controller.setNightHours { it.copy(enabled = on) } },
        icon = R.drawable.ic_bedtime,
        notice = if (window.enabled && window.start == window.end) stringResource(R.string.auto_night_same) else null,
    )
    RevealRow(visible = window.enabled) {
        androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(1.dp)) {
            SettingsRow(
                title = stringResource(R.string.auto_night_from),
                detail = from,
                icon = R.drawable.ic_timer,
                onClick = { pickTime(context, window.start) { m -> controller.setNightHours { it.copy(start = m) } } },
            )
            SettingsRow(
                title = stringResource(R.string.auto_night_until),
                detail = until,
                icon = R.drawable.ic_timer,
                onClick = { pickTime(context, window.end) { m -> controller.setNightHours { it.copy(end = m) } } },
            )
        }
    }
}

private fun minuteText(minute: Int, formatter: DateTimeFormatter): String =
    LocalTime.of(minute / 60 % 24, minute % 60).format(formatter)

private fun pickTime(context: Context, minute: Int, onPicked: (Int) -> Unit) {
    TimePickerDialog(
        context,
        { _, hour, min -> onPicked(hour * 60 + min) },
        minute / 60 % 24,
        minute % 60,
        android.text.format.DateFormat.is24HourFormat(context),
    ).show()
}

private fun openAppSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
