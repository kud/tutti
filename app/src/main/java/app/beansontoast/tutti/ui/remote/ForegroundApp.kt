package app.beansontoast.tutti.ui.remote

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import app.beansontoast.tutti.controller.Link
import app.beansontoast.tutti.controller.TuttiUiState
import app.beansontoast.tutti.protocol.apps.ForegroundName
import app.beansontoast.tutti.protocol.apps.KnownApp
import app.beansontoast.tutti.protocol.bravia.ExternalInput
import app.beansontoast.tutti.protocol.bravia.PlayingContent
import app.beansontoast.tutti.protocol.bravia.PowerStatus
import app.beansontoast.tutti.protocol.theatre.TheatreFeature

/**
 * The app on the TV's screen, by name, for the system chip; null when there is nothing worth
 * saying. The remote v2 reports a package (`app_info.app_package`); one the TV listed or the
 * curated catalogue knows becomes a name ([ForegroundName]), so the home screen or an unknown app
 * shows nothing rather than a raw package id. The last package outlives the screen, so a TV out
 * of reach or in standby shows nothing too.
 */
fun foregroundAppName(currentApp: String?, tvLink: Link, tvPower: PowerStatus, apps: List<KnownApp> = emptyList()): String? {
    if (tvLink != Link.ONLINE || tvPower == PowerStatus.STANDBY) return null
    return ForegroundName.of(currentApp, apps)
}

fun foregroundAppName(state: TuttiUiState): String? =
    if (state.devices.tv == null) null else foregroundAppName(state.remote.currentApp, state.links.tvShown.link, state.tv.power, state.apps)

/** What the system chip's second line says is on the TV. */
sealed interface NowShowing {
    /**
     * The TV's tuner. [text] is "2 · Channel — Programme", from whichever of the three the TV
     * sent; null when it sent none of them (the chip then says a plain "TV channel").
     */
    data class Channel(val number: String?, val name: String?, val programme: String?) : NowShowing {
        val text: String?
            get() {
                val head = listOfNotNull(number, name).joinToString(" · ").ifEmpty { null }
                return listOfNotNull(head, programme).joinToString(" — ").ifEmpty { null }
            }
    }

    /** An HDMI (or other external) input, by the label the user gave it, else the TV's own title. */
    data class Input(val title: String) : NowShowing

    /** An app the catalogue knows, by name; [packageName] finds its icon. */
    data class App(val name: String, val packageName: String) : NowShowing
}

/**
 * Tuner first, then an external input, both from getPlayingContentInfo (REST, PSK only); else the
 * app from the remote v2's package, named by the TV's own list then the catalogue
 * ([ForegroundName]), as the media notification names it. The REST answer counts only while that link is up and the TV
 * is not in standby, so a stale channel never outlives the connection.
 */
fun nowShowing(
    playing: PlayingContent?,
    inputs: List<ExternalInput>,
    restLink: Link,
    currentApp: String?,
    tvLink: Link,
    tvPower: PowerStatus,
    apps: List<KnownApp> = emptyList(),
): NowShowing? {
    val live = playing?.takeIf { restLink == Link.ONLINE && tvPower != PowerStatus.STANDBY }
    if (live != null && live.isTuner) {
        return NowShowing.Channel(
            number = live.dispNum?.clean()?.let { n -> n.trimStart('0').ifEmpty { n } },
            name = live.title?.clean(),
            programme = live.programTitle?.clean(),
        )
    }
    if (live != null && live.isExternalInput) {
        val label = inputs.firstOrNull { it.uri == live.uri }?.label?.clean()
        (label ?: live.title?.clean())?.let { return NowShowing.Input(it) }
    }
    if (tvLink != Link.ONLINE || tvPower == PowerStatus.STANDBY) return null
    val pkg = currentApp ?: return null
    return ForegroundName.of(pkg, apps)?.let { NowShowing.App(it, pkg) }
}

fun nowShowing(state: TuttiUiState): NowShowing? =
    if (state.devices.tv == null) {
        null
    } else {
        launchingApp(state.launches.optimistic, state.apps, state.links.tvShown.link, state.tv.power)
            ?: nowShowing(state.tv.playing, state.tv.inputs, state.links.rest, state.remote.currentApp, state.links.tvShown.link, state.tv.power, state.apps)
    }

/**
 * The app just tapped, shown before the TV reports it (optimistic launch, `LaunchQueue`): it
 * outranks a channel or input REST still reports, since it is what was asked for. By the name the
 * TV listed, else the catalogue's; nothing while the TV's link isn't shown up or it sleeps.
 */
fun launchingApp(packageName: String?, apps: List<KnownApp>, tvLink: Link, tvPower: PowerStatus): NowShowing.App? {
    if (packageName == null || tvLink != Link.ONLINE || tvPower == PowerStatus.STANDBY) return null
    val name = ForegroundName.of(packageName, apps) ?: return null
    return NowShowing.App(name, packageName)
}

private fun String.clean(): String? = trim().ifEmpty { null }

/** What the now-showing card says: always something, so it never stands empty. */
sealed interface CardShowing {
    /** A channel, an input or a known app, from [nowShowing]. */
    data class Showing(val now: NowShowing) : CardShowing

    /**
     * The bar playing one of its own sources with the TV asleep or out of reach ([BarAlone]):
     * "On the bar", the source large, "TV on standby" or the out-of-reach words under it.
     */
    data class OnTheBar(val bar: BarAlone) : CardShowing

    /** The TV asleep; [barOn] when the bar still plays ("the bar stays on"). */
    data class Standby(val barOn: Boolean) : CardShowing

    /** The TV awake with no app to name: the home screen, or an app neither the TV's list nor the catalogue knows. */
    data object Home : CardShowing

    /** A link that was up is being won back ([app.beansontoast.tutti.controller.TvLinkRule]). */
    data object Reconnecting : CardShowing

    /** The TV's link is down or still connecting. */
    data object Offline : CardShowing
}

/**
 * Standby first (the power answer outlives the app's package), then Reconnecting or Offline while
 * the TV's link isn't up, then what [nowShowing] finds, else Home. [tvLink] is the shown link
 * (`Links.tvShown`), so a drop reads as one at once. The link wins over a channel or input that
 * REST still reports: the keys are what the card vouches for (2026-10-24). Null without a
 * TV configured: then there is nothing to show and the card stands aside.
 */
fun cardShowing(
    hasTv: Boolean,
    now: NowShowing?,
    tvLink: Link,
    tvPower: PowerStatus,
    barOn: Boolean,
    reconnecting: Boolean = false,
    barAlone: BarAlone? = null,
): CardShowing? = when {
    !hasTv -> null
    // The bar on its own outranks standby and out of reach: it says what is actually playing.
    barAlone != null -> CardShowing.OnTheBar(barAlone)
    tvPower == PowerStatus.STANDBY -> CardShowing.Standby(barOn)
    reconnecting -> CardShowing.Reconnecting
    tvLink != Link.ONLINE -> CardShowing.Offline
    now != null -> CardShowing.Showing(now)
    else -> CardShowing.Home
}

fun cardShowing(state: TuttiUiState): CardShowing? = cardShowing(
    hasTv = state.devices.tv != null,
    now = nowShowing(state),
    tvLink = state.links.tvShown.link,
    tvPower = state.tv.power,
    barOn = state.links.bar == Link.ONLINE && state.bar.isOn(TheatreFeature.POWER) != false,
    reconnecting = state.links.tvShown.reconnecting,
    barAlone = barAlone(state),
)

/**
 * The card during a resume ([app.beansontoast.tutti.controller.TvShown.resuming]): the last card shown
 * before it, kept while the link comes back, never a skeleton (Iris, 2026-11-07: a skeleton says
 * "we know nothing", which isn't true after a short absence, and makes the layout flash twice).
 * The link alone says "Connecting…"; once the resume ends, up or given up, [live] takes over.
 */
fun heldCard(live: CardShowing?, resuming: Boolean, last: CardShowing?): CardShowing? =
    if (resuming && last != null) last else live

/** [cardShowing], held through a resume ([heldCard]). */
@Composable
fun heldCardShowing(state: TuttiUiState): CardShowing? {
    val live = cardShowing(state)
    val resuming = state.links.tvShown.resuming
    val last = remember { arrayOfNulls<CardShowing>(1) }
    if (!resuming) last[0] = live
    return heldCard(live, resuming, last[0])
}
