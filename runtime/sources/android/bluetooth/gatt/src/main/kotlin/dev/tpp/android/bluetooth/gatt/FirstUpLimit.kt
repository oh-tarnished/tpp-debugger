package dev.tpp.android.bluetooth.gatt

/**
 * The limit on the way to the first Up (see [GattClient.giveUpAfter]). It is counted in the clock of the client, which
 * on Android runs while the phone sleeps, so a timer that did not run during the sleep cannot stretch it.
 */
internal class FirstUpLimit(
    private val clock: GattClock,
) {
    private var from = 0L
    private var ms = 0L

    /** The time at which the client gives up, or [NEVER]. */
    var at: Long = NEVER
        private set

    /** The limit [limitMs] counts from [start], a time of the clock of the client. */
    fun begin(
        start: Long,
        limitMs: Long,
    ) {
        from = start
        ms = limitMs
        at = start + limitMs
    }

    /** The client is up: there is no limit any more. */
    fun clear() {
        at = NEVER
    }

    /** The limit is set and the clock has reached it. */
    fun reached(): Boolean = at != NEVER && clock.nowMs() >= at

    /** The failure that ends the attempt now; [last] is the one that came before. */
    fun failure(last: GattFailure): GattFailure = GattFailure.NotUpInTime(ms, clock.nowMs() - from, last)
}
