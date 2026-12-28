package dev.tpp.updates

import dev.tpp.link.Link
import dev.tpp.updates.core.RecordSink
import dev.tpp.updates.core.Sha256
import dev.tpp.updates.core.SignatureVerifier
import dev.tpp.updates.core.UpdatesClock
import kotlinx.coroutines.CoroutineScope
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val DEFAULT_REPEATS = 5

/**
 * How long the host waits and how often it repeats.
 *
 * @property repeats how many times a call is repeated after a lost reply or a lost session
 * @property reconnectTimeout how long the host waits for the session to open again
 * @property pollInterval the wait between two reads of the status while the device drains or verifies
 * @property verifyTimeout how long the host waits for READY after the last byte
 * @property trialTimeout how long the host waits for TRIAL, and then for CONFIRMED, after an apply
 */
public data class UpdatesTimings(
    public val repeats: Int = DEFAULT_REPEATS,
    public val reconnectTimeout: Duration = 1.minutes,
    public val pollInterval: Duration = 1.seconds,
    public val verifyTimeout: Duration = 5.minutes,
    public val trialTimeout: Duration = 40.minutes,
)

/**
 * What the application gives the host.
 *
 * @property sha256 the digest of the image, checked against the manifest before an offer
 * @property deviceId the application's name for the device, in the records
 * @property verifier when given, the host checks the signature before it offers (the device checks it again)
 * @property clock UTC milliseconds for the records
 * @property sink takes the record of each attempt on every change
 * @property timings the waits and the repeats
 */
public class UpdatesOptions(
    public val sha256: Sha256,
    public val deviceId: String = "device",
    public val verifier: SignatureVerifier? = null,
    public val clock: UpdatesClock = UpdatesClock { System.currentTimeMillis() },
    public val sink: RecordSink = RecordSink { },
    public val timings: UpdatesTimings = UpdatesTimings(),
)

/** The factories of the host, as in the other members: `use` borrows a link, `connect` opens and owns one. */
public object Updates {
    /**
     * The host over [link], which it borrows: [UpdatesHost.close] never closes it. The link must have been made with
     * the
     * `link.LinkTable.config` of the generated code (or a table that holds these ids), and its session must offer
     * streaming.
     *
     * @param scope where the host collects the two topics of the device
     * @throws IllegalArgumentException when the link was not made with the table of this service
     */
    public fun use(
        link: Link,
        scope: CoroutineScope,
        options: UpdatesOptions,
    ): UpdatesHost = UpdatesHost(link, scope, options, owned = false)

    /** The host over the link that [open] returns, which it owns: [UpdatesHost.close] closes it. */
    public suspend fun connect(
        scope: CoroutineScope,
        options: UpdatesOptions,
        open: suspend () -> Link,
    ): UpdatesHost = UpdatesHost(open(), scope, options, owned = true)
}
