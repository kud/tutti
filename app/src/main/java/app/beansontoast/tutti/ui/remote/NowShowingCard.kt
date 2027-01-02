package app.beansontoast.tutti.ui.remote

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.beansontoast.tutti.R
import app.beansontoast.tutti.protocol.apps.ForegroundName
import app.beansontoast.tutti.protocol.theatre.TheatreFeature
import app.beansontoast.tutti.ui.common.AppIcon
import app.beansontoast.tutti.ui.common.brandColour
import app.beansontoast.tutti.ui.common.barValueLabel
import app.beansontoast.tutti.ui.motion.Motion

/**
 * What the TV is showing, in the room between the scene pills and the pad (option A,
 * chosen by Erwann, 2026-10-24): an icon, the name large and a small detail line. [fit] comes from
 * [placePad]: full (104 to 140 dp, the icon and name growing with it), one 56 dp line, or hidden.
 * Every state is told by its icon and its words, never colour alone, and it is never empty: an
 * app, a channel or an input, the bar on its own, standby, the home screen, or the TV out of
 * reach. While the TV shows something a tap opens the playback sheet ([onOpen]) and, on an app, a
 * long press its actions ([onActions]); a quiet chevron at the end says the card opens (Erwann,
 * 2026-10-25). The bar on its own carries one button, "Turn on the TV" ([onWakeTv]). State changes fade through by opacity only, which is also the
 * reduced-motion form.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun NowShowingCard(
    showing: CardShowing,
    fit: CardFit,
    tvName: String,
    appIcons: Map<String, String>,
    modifier: Modifier = Modifier,
    onWakeTv: () -> Unit = {},
    waking: Boolean = false,
    /** What "Resume" goes back to, by name, while the TV is off; null without a kept point. */
    resumeName: String? = null,
    onResume: () -> Unit = {},
    onOpen: (() -> Unit)? = null,
    /** The tap points the remote at this computer ([CardTap.CONTROL_COMPUTER]): « Contrôler <nom> » instead of playback. */
    controls: String? = null,
    onActions: (() -> Unit)? = null,
    /** A running switch-off timer, in words ("Off at 23:40 · 12 min left"), added to the card's detail line. */
    timer: String? = null,
    /** What Cast reports playing: the full card's title line, track and time, and on either card the content's artwork in place of the icon. */
    cast: app.beansontoast.tutti.protocol.cast.CastNowPlaying? = null,
) {
    if (fit.size == CardSize.HIDDEN) return
    val shape = RoundedCornerShape(CARD_CORNER)
    val openLabel = if (controls != null) stringResource(R.string.card_control_computer, controls) else stringResource(R.string.card_playback_open)
    val actionsLabel = stringResource(R.string.card_app_actions_open)
    Box(
        modifier
            .fillMaxWidth()
            .height(fit.height.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow, shape)
            .then(
                if (onOpen != null) {
                    Modifier.combinedClickable(
                        role = Role.Button,
                        onClickLabel = openLabel,
                        onLongClickLabel = onActions?.let { actionsLabel },
                        onLongClick = onActions,
                        onClick = onOpen,
                    )
                } else {
                    Modifier
                },
            )
            .semantics(mergeDescendants = true) {},
    ) {
        // Fade through, not a cross-fade: the old words are gone before the new ones arrive, so two
        // titles never sit on top of each other mid-change ("Reconnecting…" under "TV out of reach").
        AnimatedContent(
            targetState = showing,
            transitionSpec = {
                fadeIn(tween(Motion.MEDIUM, delayMillis = Motion.FADE_OUT)) togetherWith fadeOut(tween(Motion.FADE_OUT))
            },
            label = "now-showing",
            modifier = Modifier.fillMaxSize(),
        ) { now ->
            val words = cardWords(now, tvName).let { words ->
                if (timer == null) words else words.copy(detail = listOfNotNull(words.detail, timer).joinToString(" · "))
            }
            // The bar on its own offers the one thing it can't do by itself: waking the TV.
            val wake: (@Composable () -> Unit)? = when {
                now is CardShowing.OnTheBar -> {
                    { WakeTvButton(onWakeTv, waking, compact = fit.size != CardSize.FULL) }
                }
                resumeName != null && cardOffersResume(now) -> {
                    { ResumeButton(onResume, resumeName, waking, compact = fit.size != CardSize.FULL) }
                }
                onOpen != null && cardOpensPlayback(now) -> {
                    { OpensChevron() }
                }
                else -> null
            }
            if (fit.size == CardSize.FULL) {
                Full(now, words, fit.height, appIcons, wake, cast?.takeIf { castFits(now) }, timer)
            } else {
                Line(now, words, appIcons, wake, cast?.takeIf { castFits(now) })
            }
        }
    }
}

internal data class CardWords(val title: String, val detail: String?)

@Composable
internal fun cardWords(showing: CardShowing, tvName: String): CardWords = when (showing) {
    is CardShowing.Showing -> when (val now = showing.now) {
        is NowShowing.App -> CardWords(now.name, tvName)
        is NowShowing.Input -> CardWords(now.title, stringResource(R.string.card_input))
        is NowShowing.Channel -> {
            val head = listOfNotNull(now.number, now.name).joinToString(" · ").ifEmpty { null }
            CardWords(head ?: stringResource(R.string.system_tv_channel), now.programme ?: if (head != null) stringResource(R.string.system_tv_channel) else tvName)
        }
    }
    // The source large; under it what the TV is doing: asleep, or today's out-of-reach words.
    is CardShowing.OnTheBar -> CardWords(
        barValueLabel(TheatreFeature.INPUT, showing.bar.input),
        stringResource(if (showing.bar.tvAsleep) R.string.card_standby else R.string.card_offline),
    )
    is CardShowing.Standby -> CardWords(stringResource(R.string.card_standby), if (showing.barOn) stringResource(R.string.card_bar_stays_on) else null)
    CardShowing.Home -> CardWords(stringResource(R.string.card_home), stringResource(R.string.card_home_detail))
    CardShowing.Reconnecting -> CardWords(stringResource(R.string.card_reconnecting), stringResource(R.string.card_reconnecting_detail))
    CardShowing.Offline -> CardWords(stringResource(R.string.card_offline), stringResource(R.string.card_offline_detail))
}

@DrawableRes
private fun CardShowing.icon(): Int = when (this) {
    is CardShowing.Showing -> when (now) {
        is NowShowing.App -> R.drawable.ic_apps
        is NowShowing.Input -> R.drawable.ic_input
        is NowShowing.Channel -> R.drawable.ic_tv
    }
    is CardShowing.OnTheBar -> barSourceIcon(bar.input)
    is CardShowing.Standby -> R.drawable.ic_power
    CardShowing.Home -> R.drawable.ic_home
    // Quiet: the turning arrow, not the warning triangle, which is kept for out of reach.
    CardShowing.Reconnecting -> R.drawable.ic_refresh
    CardShowing.Offline -> R.drawable.ic_warning
}

/** The bar's own source as a glyph: Spotify's own mark, the Bluetooth and AirPlay symbols. */
@DrawableRes
internal fun barSourceIcon(input: String): Int = when (input) {
    "spotify" -> R.drawable.brand_spotify
    "bluetooth" -> R.drawable.ic_bluetooth
    "airplay2" -> R.drawable.ic_airplay
    else -> R.drawable.ic_speaker
}

/** The app's own icon when there is one, else the state's glyph on a tile of the same size. */
@Composable
internal fun CardIcon(showing: CardShowing, size: Dp, appIcons: Map<String, String>) {
    val app = (showing as? CardShowing.Showing)?.now as? NowShowing.App
    if (app != null) {
        AppIcon(name = app.name, iconPath = appIcons[app.packageName], packageName = app.packageName, size = size, corner = size / 4)
        return
    }
    Box(
        Modifier.size(size).background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(size / 4)),
        contentAlignment = Alignment.Center,
    ) {
        val glyph = showing.icon()
        Icon(
            painterResource(glyph),
            contentDescription = null,
            // A brand logo (the bar's Spotify) keeps its own colour; state glyphs stay quiet.
            tint = brandColour(glyph)?.let { Color(it) } ?: MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(size * 0.5f),
        )
    }
}

@Composable
private fun Full(
    showing: CardShowing,
    words: CardWords,
    height: Float,
    appIcons: Map<String, String>,
    action: (@Composable () -> Unit)?,
    cast: app.beansontoast.tutti.protocol.cast.CastNowPlaying?,
    timer: String?,
) {
    // 104 dp gives a 56 dp icon and a large title; the room above that grows both, up to 140 dp.
    val grow = ((height - CARD_FULL) / (CARD_MAX - CARD_FULL)).coerceIn(0f, 1f)
    val icon = (56f + 16f * grow).dp
    val title = if (grow >= 0.5f) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge
    Row(
        Modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CastLead(showing, icon, appIcons, cast)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(if (showing is CardShowing.OnTheBar) R.string.card_on_the_bar else R.string.card_on_the_tv).uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                if (cast != null && timer != null) {
                    Text(
                        " · $timer",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(words.title, style = title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (cast != null) {
                // The Cast title takes the detail line's place, the channel always under it
                // (Erwann, 2026-10-27); at 104 dp the title gives up its second line for it.
                CastLine(cast, roomy = grow >= 0.5f)
            } else words.detail?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (action != null) {
            Spacer(Modifier.width(12.dp))
            action()
        }
    }
}

@Composable
private fun Line(
    showing: CardShowing,
    words: CardWords,
    appIcons: Map<String, String>,
    action: (@Composable () -> Unit)?,
    cast: app.beansontoast.tutti.protocol.cast.CastNowPlaying?,
) {
    Row(
        Modifier.fillMaxSize().padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The line names the app, not the item, so the picture says what plays (Erwann, 2026-11-11:
        // « plutôt que l'icône… afficher l'image… que je suis en train de regarder »).
        CastLead(showing, 32.dp, appIcons, cast, description = cast?.title)
        Spacer(Modifier.width(12.dp))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(
                words.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            words.detail?.let {
                Text(
                    " · $it",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (action != null) {
            Spacer(Modifier.width(8.dp))
            action()
        }
    }
}

/**
 * "Turn on the TV": wakes the TV alone and leaves the bar as it is (Erwann, 2026-10-24). The power
 * glyph and the words together; on the 56 dp line the words shorten to "Turn on", the TV implied
 * by "TV on standby" beside it, and TalkBack still hears the full label. Disabled while a wake is
 * under way, which the Power key's ring already shows.
 */
@Composable
private fun WakeTvButton(onClick: () -> Unit, waking: Boolean, compact: Boolean) {
    val full = stringResource(R.string.card_wake_tv)
    FilledTonalButton(
        onClick = onClick,
        enabled = !waking,
        contentPadding = PaddingValues(horizontal = if (compact) 12.dp else 16.dp),
        modifier = Modifier.heightIn(min = 40.dp).semantics { contentDescription = full },
    ) {
        Icon(painterResource(R.drawable.ic_power), contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (compact) stringResource(R.string.card_wake_tv_short) else full, maxLines = 1)
    }
}

/** Off or silent, the card can offer the way back; the point itself exists only once the TV was seen going off. */
internal fun cardOffersResume(showing: CardShowing): Boolean = showing is CardShowing.Standby || showing == CardShowing.Offline

/**
 * What a kept point is called: the app by the name the TV or the catalogue gives it, the input by
 * its label. Null (no button) for an app or an input nothing can name.
 */
internal fun resumeName(point: app.beansontoast.tutti.protocol.resume.ResumePoint?, state: app.beansontoast.tutti.controller.TuttiUiState, channel: String): String? {
    if (point == null) return null
    val source = point.source ?: return point.packageName?.let { ForegroundName.of(it, state.apps) }
    if (source.startsWith("tv")) return channel
    return state.tv.inputs.firstOrNull { it.uri == source }?.label?.trim()?.ifEmpty { null } ?: inputNameFromUri(source)
}

/** "HDMI 2" from `extInput:hdmi?port=2`, for a TV asleep that lists no inputs. */
internal fun inputNameFromUri(uri: String): String? =
    Regex("^extInput:hdmi\\?port=(\\d+)").find(uri)?.let { "HDMI ${it.groupValues[1]}" }

/** "Resume · YouTube": turns the TV on and goes back to where it was. On the 56 dp line the name alone would crowd the words, so it says "Resume". */
@Composable
private fun ResumeButton(onClick: () -> Unit, name: String, waking: Boolean, compact: Boolean) {
    val full = stringResource(R.string.card_resume_named, name)
    FilledTonalButton(
        onClick = onClick,
        enabled = !waking,
        contentPadding = PaddingValues(horizontal = if (compact) 12.dp else 16.dp),
        modifier = Modifier.heightIn(min = 40.dp).widthIn(max = 176.dp).semantics { contentDescription = full },
    ) {
        Icon(painterResource(R.drawable.ic_play), contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (compact) stringResource(R.string.card_resume) else full, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * The card opens: a 20 dp chevron pointing up, where the sheet will rise from, in
 * onSurfaceVariant. Quiet on purpose: the card stays a readout first; TalkBack hears the action.
 */
@Composable
private fun OpensChevron() {
    Icon(
        painterResource(R.drawable.ic_chevron_right),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(20.dp).rotate(-90f),
    )
}

private val CARD_CORNER = 24.dp

/**
 * The content artwork a now-showing tile leads with, or null for the app's icon or banner, then
 * the state's glyph ([CardIcon]). Only while Cast speaks for the screen ([castFits]): never over the
 * bar alone, standby or a lost link, where a held Cast item would picture the wrong thing.
 */
internal fun leadArtwork(showing: CardShowing, cast: app.beansontoast.tutti.protocol.cast.CastNowPlaying?): String? =
    app.beansontoast.tutti.protocol.cast.CastArtwork.of(cast?.takeIf { castFits(showing) })

/** Cast speaks for the TV's own screen only: an app, a channel or the home screen, never the bar alone, standby or a lost link. */
internal fun castFits(showing: CardShowing): Boolean = showing is CardShowing.Showing || showing == CardShowing.Home
