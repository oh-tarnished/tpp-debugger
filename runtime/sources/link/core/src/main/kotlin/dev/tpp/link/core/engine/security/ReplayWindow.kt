package dev.tpp.link.core.engine.security

private const val WINDOW = 64

/**
 * The replay window of spec 3.7 (RFC 4303 section 3.4.3, RFC 6479): the highest counter accepted, hi, and a 64-bit map
 * in which bit k says that counter hi - 1 - k was accepted. It changes only in [mark], which the caller runs after the
 * tag of the packet was verified.
 */
internal class ReplayWindow {
    private var seen = false
    private var hi = 0L
    private var map = 0L

    /** True when [counter] (0..FFFFFFFF) may be accepted: none yet, above hi, or inside the window and clear. */
    fun fresh(counter: Long): Boolean {
        val distance = hi - counter
        return when {
            !seen || counter > hi -> true
            distance <= 0 || distance > WINDOW -> false
            else -> ((map ushr (distance - 1).toInt()) and 1L) == 0L
        }
    }

    /** Marks [counter] as accepted: above hi the bits move up and the bit of the old hi is set; else its own bit. */
    fun mark(counter: Long) {
        when {
            !seen -> {
                seen = true
                hi = counter
                map = 0L
            }

            counter > hi -> {
                val shift = counter - hi
                map =
                    when {
                        shift > WINDOW -> 0L
                        shift == WINDOW.toLong() -> 1L shl (WINDOW - 1)
                        else -> (map shl shift.toInt()) or (1L shl (shift - 1).toInt())
                    }
                hi = counter
            }

            else -> {
                map = map or (1L shl (hi - counter - 1).toInt())
            }
        }
    }

    /** Forgets everything: a new session. */
    fun clear() {
        seen = false
        hi = 0L
        map = 0L
    }
}
