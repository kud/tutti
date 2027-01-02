package app.beansontoast.tutti.ui.remote

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.beansontoast.tutti.R
import app.beansontoast.tutti.controller.DeviceVia
import app.beansontoast.tutti.controller.TargetState
import app.beansontoast.tutti.protocol.atv.V2Key
import app.beansontoast.tutti.protocol.devices.DeviceKind
import app.beansontoast.tutti.protocol.hid.RemoteLink

/** How a device's keys travel, in the sheet's three words: the TV's two LAN planes and the bar's are all "the network". */
internal fun DeviceVia.remoteLink(): RemoteLink = when (this) {
    DeviceVia.GOOGLE_TV, DeviceVia.SONY_IP, DeviceVia.NETWORK -> RemoteLink.LAN
    DeviceVia.BLUETOOTH -> RemoteLink.BLUETOOTH
    DeviceVia.NONE -> RemoteLink.NONE
}

/** The engine's present devices as the sheet's rows, the current target ticked. */
internal fun targetRows(state: TargetState, tvInput: String? = null, tvPowered: Boolean? = null, ipControl: Boolean = false): List<TargetRow> = buildList {
    for (d in state.present) {
        val isTv = d.kind == DeviceKind.TV
        val tvBtConnected = isTv && state.hidConnectedTo == d.id
        val tvUsingBluetooth = isTv && state.tvHasBluetooth && (state.tvBluetoothMode || (!state.tvLanUp && tvBtConnected))
        add(
            TargetRow(
                showOnTv = showOnTvOffered(d.kind == DeviceKind.COMPUTER, d.hdmiInput, tvInput, tvPowered, ipControl),
                id = d.id,
                name = d.name,
                kind = if (d.kind == DeviceKind.COMPUTER) TargetKind.COMPUTER else TargetKind.TV,
                link = when {
                    isTv && state.tvHasBluetooth -> if (state.tvLanUp) RemoteLink.LAN else RemoteLink.NONE
                    isTv && state.tvLanUp -> RemoteLink.LAN
                    else -> d.via.remoteLink()
                },
                current = if (isTv && state.tvHasBluetooth) d.id == state.target?.id && !tvUsingBluetooth else d.id == state.target?.id,
                connecting = !isTv && d.id == state.hidConnectingTo,
            ),
        )
        if (isTv && state.tvHasBluetooth) {
            add(
                TargetRow(
                    id = app.beansontoast.tutti.controller.TargetController.TV_BLUETOOTH_ROW_ID,
                    name = d.name,
                    kind = TargetKind.TV,
                    link = if (tvBtConnected) RemoteLink.BLUETOOTH else RemoteLink.NONE,
                    current = d.id == state.target?.id && tvUsingBluetooth,
                    connecting = state.hidConnectingTo == d.id,
                    bluetoothMode = true,
                ),
            )
        }
    }
}

/** What a remote key does on a computer, for TalkBack beside the unchanged glyph; null for keys with no computer meaning. */
internal fun computerMeaning(code: Int): Int? = when (code) {
    V2Key.BACK -> R.string.computer_meaning_back
    V2Key.DPAD_UP, V2Key.DPAD_DOWN, V2Key.DPAD_LEFT, V2Key.DPAD_RIGHT -> R.string.computer_meaning_arrow
    V2Key.DPAD_CENTER, V2Key.ENTER -> R.string.computer_meaning_ok
    V2Key.MEDIA_PLAY_PAUSE, V2Key.MEDIA_NEXT, V2Key.MEDIA_PREVIOUS, V2Key.MEDIA_REWIND, V2Key.MEDIA_FAST_FORWARD -> R.string.computer_meaning_media
    else -> null
}

@Composable
internal fun computerMeaningWords(): (Int) -> String? {
    val words = listOf(R.string.computer_meaning_back, R.string.computer_meaning_arrow, R.string.computer_meaning_ok, R.string.computer_meaning_media)
        .associateWith { stringResource(it) }
    return { code -> computerMeaning(code)?.let(words::get) }
}
