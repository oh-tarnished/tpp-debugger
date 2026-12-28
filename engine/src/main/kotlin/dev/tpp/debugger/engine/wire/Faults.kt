package dev.tpp.debugger.engine.wire

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

private const val ALL = 100

/** What gets in the way of a connection, on purpose. Everything is off at first. Safe to use from any thread. */
class Faults(
    private val random: Random = Random.Default,
) {
    private val cutNow = MutableStateFlow(false)
    private val twice = AtomicBoolean(false)

    /** How many of 100 units are lost, both ways. */
    @Volatile
    var losePercent: Int = 0

    /** How long every unit is held back, both ways, in milliseconds. */
    @Volatile
    var delayMs: Long = 0

    /** Whether nothing passes at all. Link sees the connection end, and come up again when this is false. */
    var cut: Boolean
        get() = cutNow.value
        set(value) {
            cutNow.value = value
        }

    /** The changes of [cut]. */
    internal val cuts: Flow<Boolean> = cutNow.drop(1)

    /** The next unit that is sent goes out twice. */
    fun sendNextTwice() {
        twice.set(true)
    }

    internal fun takeTwice(): Boolean = twice.getAndSet(false)

    internal fun loses(): Boolean = losePercent > 0 && random.nextInt(ALL) < losePercent
}
