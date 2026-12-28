package dev.tpp.debugger.engine.contract

import java.math.BigDecimal

/** How a value is entered and shown. */
enum class FieldType {
    /** A whole number, or a decimal one when the field has a scale. */
    NUMBER,

    /** True or false. */
    SWITCH,

    /** Text. */
    TEXT,

    /** Bytes, written as hexadecimal pairs. */
    BYTES,

    /** One name of a list. */
    CHOICE,

    /** A time span in seconds. */
    DURATION,

    /** A shape that the form cannot fill in yet (a list, a map). */
    UNSUPPORTED,
}

/**
 * A limit of a number.
 *
 * @property value the limit, in the unit that a person reads
 * @property allowed whether the limit itself is allowed
 */
data class Bound(
    val value: BigDecimal,
    val allowed: Boolean = true,
)

/**
 * The rules of a field.
 *
 * @property required whether it must be there
 * @property min the lowest number, or null
 * @property max the highest number, or null
 * @property minLength the shortest text or byte string, or null
 * @property maxLength the longest text or byte string, or null
 */
data class Rules(
    val required: Boolean = false,
    val min: Bound? = null,
    val max: Bound? = null,
    val minLength: Int? = null,
    val maxLength: Int? = null,
)

/**
 * One field that a person can read or fill in.
 *
 * @property path its place in the message, for example reading.centi_celsius
 * @property type how it is entered
 * @property unit the unit that a person reads, or an empty text
 * @property decimals how many decimals the number on the wire has in that unit (2150 is 21.50 with 2)
 * @property meaning what it means, or an empty text
 * @property rules its rules
 * @property start the value that a form starts with
 * @property choices the names of a CHOICE
 * @property span the lowest and the highest number that the type itself can hold, in the unit that a person reads
 */
data class Field(
    val path: String,
    val type: FieldType,
    val unit: String = "",
    val decimals: Int = 0,
    val meaning: String = "",
    val rules: Rules = Rules(),
    val start: String = "",
    val choices: List<String> = emptyList(),
    val span: ClosedRange<BigDecimal>? = null,
) {
    /** The last part of [path]. */
    val name: String get() = path.substringAfterLast('.')
}

/**
 * One piece of a payload, with the bytes that hold it.
 *
 * @property name its path in the message
 * @property value the value as text, with its unit
 * @property note what it means and what is allowed
 * @property start the first byte
 * @property end the byte after the last one; equal to [start] when it takes no bytes
 * @property group whether it only holds other fields
 */
data class DecodedField(
    val name: String,
    val value: String,
    val note: String,
    val start: Int,
    val end: Int,
    val group: Boolean = false,
)

/**
 * A payload that was read.
 *
 * @property fields its pieces, in the order of the bytes
 * @property problem why it could not be read to the end, or null
 */
data class Decoded(
    val fields: List<DecodedField>,
    val problem: String? = null,
) {
    /** The payload in a few words: its first value. */
    val says: String
        get() = problem ?: fields.firstOrNull { !it.group && it.end > it.start }?.value ?: fields.firstOrNull { !it.group }?.value ?: "Empty"
}

/** A value of a form cannot become a payload. The message says why, for a person. */
class BadValue(
    message: String,
) : Exception(message)

/** One message type: what a form needs, and both directions of its bytes. */
interface Shape {
    /** The name of the type. */
    val name: String

    /** The fields that a form shows, in order. */
    val fields: List<Field>

    /** Reads [bytes]. It never throws: a payload that cannot be read says so in [Decoded.problem]. */
    fun decode(bytes: ByteArray): Decoded

    /**
     * The payload of [values], by path. A field without a value is left out, whatever its rules say, so that a test can
     * send what the rules forbid. Throws [BadValue] for a text that the type cannot hold.
     */
    fun encode(values: Map<String, String>): ByteArray
}
