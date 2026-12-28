package dev.tpp.updates.core

/**
 * The device's answer to an offer or an apply (messages.md section 2).
 *
 * @property number the value on the wire
 */
public enum class Decision(
    public val number: Int,
) {
    /** Never sent. */
    UNSPECIFIED(number = 0),

    /** The offer or apply was taken now. */
    ACCEPTED(number = 1),

    /** The same attempt and manifest were taken before. */
    ALREADY_ACCEPTED(number = 2),

    /** A policy refusal; the reason says which. */
    REFUSED(number = 3),

    /** A number that this version does not know; it is read as it is and never written. */
    UNRECOGNISED(number = -1),
    ;

    /** The numbers of Decision. */
    public companion object {
        /** The value of [number], or [UNRECOGNISED] when this version has none. */
        public fun of(number: Int): Decision = entries.firstOrNull { it.number == number } ?: UNRECOGNISED
    }
}
