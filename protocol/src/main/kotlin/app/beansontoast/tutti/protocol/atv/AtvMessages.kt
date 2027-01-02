package app.beansontoast.tutti.protocol.atv

import app.beansontoast.tutti.protocol.atv.proto.pairing.PairingConfiguration
import app.beansontoast.tutti.protocol.atv.proto.pairing.PairingEncoding
import app.beansontoast.tutti.protocol.atv.proto.pairing.PairingMessage
import app.beansontoast.tutti.protocol.atv.proto.pairing.PairingOption
import app.beansontoast.tutti.protocol.atv.proto.pairing.PairingRequest
import app.beansontoast.tutti.protocol.atv.proto.pairing.PairingSecret
import app.beansontoast.tutti.protocol.atv.proto.pairing.RoleType
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteAppLinkLaunchRequest
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteConfigure
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteDeviceInfo
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteDirection
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteEditInfo
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteImeBatchEdit
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteImeObject
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteKeyCode
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteKeyInject
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteMessage
import app.beansontoast.tutti.protocol.atv.proto.remote.RemotePingResponse
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteSetActive
import okio.ByteString.Companion.toByteString

/** What the TV is told about this client during remote configuration. */
data class ClientDeviceInfo(
    val model: String = "tutti",
    val vendor: String = "Beans on Toast",
    val packageName: String = "app.beansontoast.tutti",
    val appVersion: String = "1",
)

enum class KeyDirection(internal val wire: RemoteDirection) {
    SHORT(RemoteDirection.SHORT),
    START_LONG(RemoteDirection.START_LONG),
    END_LONG(RemoteDirection.END_LONG),
}

/** Builders for every message we send. The only place, with the reducers, that touches generated types. */
object PairingMessages {
    const val PROTOCOL_VERSION = 2

    private val hex6 = PairingEncoding(type = PairingEncoding.EncodingType.ENCODING_TYPE_HEXADECIMAL, symbol_length = 6)

    fun request(serviceName: String, clientName: String) = PairingMessage(
        protocol_version = PROTOCOL_VERSION,
        status = PairingMessage.Status.STATUS_OK,
        pairing_request = PairingRequest(service_name = serviceName, client_name = clientName),
    )

    fun option() = PairingMessage(
        protocol_version = PROTOCOL_VERSION,
        status = PairingMessage.Status.STATUS_OK,
        pairing_option = PairingOption(input_encodings = listOf(hex6), preferred_role = RoleType.ROLE_TYPE_INPUT),
    )

    fun configuration() = PairingMessage(
        protocol_version = PROTOCOL_VERSION,
        status = PairingMessage.Status.STATUS_OK,
        pairing_configuration = PairingConfiguration(encoding = hex6, client_role = RoleType.ROLE_TYPE_INPUT),
    )

    fun secret(secret: ByteArray) = PairingMessage(
        protocol_version = PROTOCOL_VERSION,
        status = PairingMessage.Status.STATUS_OK,
        pairing_secret = PairingSecret(secret = secret.toByteString()),
    )
}

object RemoteMessages {
    /**
     * tutti's features, as androidtvremote2 declares them: PING 1, KEY 2, IME 4, VOICE 8,
     * POWER 32, VOLUME 64, APP_LINK 512. Until 2026-12-18 tutti sent 622 (no PING).
     */
    const val FEATURES = 623

    /**
     * What tutti declares to a TV offering [tv] (its configure's `code1`): ours ANDed with the
     * TV's, as androidtvremote2 does. A TV that reports nothing (0 or no configure yet) gets ours
     * whole, so an empty configure can't switch everything off.
     */
    fun features(tv: Int?): Int = if (tv == null || tv == 0) FEATURES else FEATURES and tv

    fun configure(info: ClientDeviceInfo, features: Int = FEATURES) = RemoteMessage(
        remote_configure = RemoteConfigure(
            code1 = features,
            device_info = RemoteDeviceInfo(
                model = info.model,
                vendor = info.vendor,
                unknown1 = 1,
                unknown2 = "1",
                package_name = info.packageName,
                app_version = info.appVersion,
            ),
        ),
    )

    fun setActive(features: Int = FEATURES) = RemoteMessage(remote_set_active = RemoteSetActive(active = features))

    fun pingResponse(value: Int) = RemoteMessage(remote_ping_response = RemotePingResponse(val1 = value))

    /** Null when [keyCode] is not a v2 key code. */
    fun key(keyCode: Int, direction: KeyDirection = KeyDirection.SHORT): RemoteMessage? {
        val code = RemoteKeyCode.fromValue(keyCode) ?: return null
        if (code == RemoteKeyCode.KEYCODE_UNKNOWN) return null
        return RemoteMessage(remote_key_inject = RemoteKeyInject(key_code = code, direction = direction.wire))
    }

    /**
     * A batch edit carrying [text], with the TV's counters. The caret is left after the text
     * (`start = end = length`), as androidtvremote2 (Home Assistant's library, which types on
     * Sony's Google TVs) sends it today: "the text is inserted at the cursor, which is left
     * after it". tutti used to send `length - 1`, from an older reading of that library, which
     * left the caret before the last character, where the next edit of an inserting field landed.
     * [caret] is a position in the whole field: an insert of a tail passes the field's new length.
     */
    fun text(text: String, imeCounter: Int, fieldCounter: Int, caret: Int = cursorFor(text)): RemoteMessage =
        replaceRange(start = caret, end = caret, text = text, imeCounter = imeCounter, fieldCounter = fieldCounter)

    /**
     * Replaces character range `[start, end)` of the focused field with [text].
     * When `start == end`, inserting TVs insert [text] at the caret; when `start < end` and [text]
     * is empty, TVs that honour range edits clear `[start, end)` in one frame (while pure-insert
     * TVs treat an empty insert as a harmless no-op).
     */
    fun replaceRange(start: Int, end: Int, text: String, imeCounter: Int, fieldCounter: Int): RemoteMessage {
        return RemoteMessage(
            remote_ime_batch_edit = RemoteImeBatchEdit(
                ime_counter = imeCounter,
                field_counter = fieldCounter,
                edit_info = listOf(
                    RemoteEditInfo(
                        insert = 1,
                        text_field_status = RemoteImeObject(start = start, end = end, value_ = text),
                    ),
                ),
            ),
        )
    }

    /** The batch edit's caret for [text]: after its last character. */
    fun cursorFor(text: String): Int = text.length

    fun appLink(link: String) = RemoteMessage(remote_app_link_launch_request = RemoteAppLinkLaunchRequest(app_link = link))
}
