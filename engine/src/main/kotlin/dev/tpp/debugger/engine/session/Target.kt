package dev.tpp.debugger.engine.session

import dev.tpp.link.DownReason
import dev.tpp.link.Link
import dev.tpp.link.Transport
import dev.tpp.link.core.LinkConfig
import kotlinx.coroutines.CoroutineScope

/** What carries the messages. */
enum class Carrier(
    /** The word for a person. */
    val word: String,
) {
    /** Bluetooth Low Energy. */
    BLUETOOTH("Bluetooth"),

    /** Datagrams over a network. */
    UDP("UDP"),

    /** A serial line over a USB cable. */
    USB("USB"),
}

/**
 * Something that the app can connect to.
 *
 * @property id a stable name: the Bluetooth address, or the network address
 * @property name the name that a person reads
 * @property carrier what carries the messages
 * @property handle what the connector needs besides, for example a BluetoothDevice
 * @property localPort the port of the phone, 0 for any (UDP only)
 */
class Target(
    val id: String,
    val name: String,
    val carrier: Carrier,
    val handle: Any? = null,
    val localPort: Int = 0,
)

/** Opens a link to a target. There is one for each [Carrier]. */
fun interface Connector {
    /**
     * Connects to [target] and returns the link, made over the transport that [watch] gives back. Throws
     * [ConnectProblem] when it does not come up; nothing stays open then.
     */
    suspend fun connect(
        target: Target,
        config: LinkConfig,
        scope: CoroutineScope,
        watch: (Transport) -> Transport,
    ): Link

    /** What [reason], with which the transport ended, means for a person. */
    fun explain(reason: DownReason): ConnectProblem = ConnectProblem(reason.toString(), ProblemKind.OTHER)
}

/** What kind of help a failed connect needs. */
enum class ProblemKind {
    /** The phone keeps an old key that the device has forgotten. */
    OLD_PAIRING,

    /** The phone was pairing meanwhile. */
    PAIRING,

    /** A permission is missing. */
    PERMISSION,

    /** The address cannot be used. */
    ADDRESS,

    /** The cable was pulled, or the board restarted its USB. */
    CABLE,

    /** The key for the target cannot be used. */
    KEY,

    /** Anything else. */
    OTHER,
}

/** A connect that failed. The message is for a person; [status] is the number of the Bluetooth stack, or null. */
class ConnectProblem(
    message: String,
    val kind: ProblemKind,
    val status: Int? = null,
    cause: Throwable? = null,
) : Exception(message, cause)
