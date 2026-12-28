package dev.tpp.android.bluetooth.gatt

import kotlin.random.Random

private const val MAX_SHIFT = 20

/**
 * The wait before attempt n+1: base * 2^n up to the cap, then jitter in the upper half (equal jitter) from a seeded
 * source, so the result is at least half of the doubled wait and never above the cap. [reset] after an attempt that
 * reached UP.
 */
internal class Backoff(
    private val config: GattConfig,
) {
    private val random = Random(config.seed)
    private var attempts = 0

    /** The wait in milliseconds before the next attempt. */
    fun next(): Long {
        val doubled = config.backoffBaseMs shl minOf(attempts, MAX_SHIFT)
        attempts++
        val wait = if (doubled <= 0 || doubled > config.backoffCapMs) config.backoffCapMs else doubled
        val half = wait / 2
        return half + random.nextLong(wait - half + 1)
    }

    /** The next wait starts again at the base. */
    fun reset() {
        attempts = 0
    }
}
