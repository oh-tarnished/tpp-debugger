package dev.tpp.debugger.engine.contract

import java.math.BigDecimal
import java.math.BigInteger

private const val WORD = 4
private const val BITS = 8

/**
 * A message of one number in four bytes, lowest byte first: the payloads of the raw thermometer, which are not protobuf.
 *
 * @property name the name of the type
 * @param field the one field
 * @param signed whether the number has a sign
 */
class RawShape(
    override val name: String,
    field: Field,
    private val signed: Boolean,
) : Shape {
    private val low = if (signed) BigInteger.ONE.shiftLeft(WORD * BITS - 1).negate() else BigInteger.ZERO
    private val high = BigInteger.ONE.shiftLeft(if (signed) WORD * BITS - 1 else WORD * BITS) - BigInteger.ONE
    private val field = field.copy(span = BigDecimal(low, field.decimals)..BigDecimal(high, field.decimals))

    override val fields: List<Field> = listOf(this.field)

    override fun decode(bytes: ByteArray): Decoded {
        if (bytes.size != WORD) return Decoded(emptyList(), "${bytes.size} bytes, but a $name has $WORD")
        var number = BigInteger(1, bytes.reversedArray())
        if (signed && number.testBit(WORD * BITS - 1)) number -= BigInteger.ONE.shiftLeft(WORD * BITS)
        val value = field.withUnit(BigDecimal(number, field.decimals).toPlainString())
        val sent = if (field.decimals == 0) "" else "Sent as $number. "
        val rule = field.allowed().let { if (it.isEmpty()) "" else " $it." }
        return Decoded(listOf(DecodedField(field.path, value, sent + field.meaning + rule, 0, WORD)))
    }

    override fun encode(values: Map<String, String>): ByteArray {
        val text = values[field.path] ?: return ByteArray(0)
        val number = wireNumber(field, text)
        return ByteArray(WORD) { number.shiftRight(it * BITS).toByte() }
    }
}

/** The number on the wire of [text]; [BadValue] when it is no number, has too many decimals or does not fit the type. */
internal fun wireNumber(
    field: Field,
    text: String,
): BigInteger {
    val number = numberIn(text) ?: throw BadValue("${field.name}: '$text' is not a number")
    if (field.span?.contains(number) == false) throw BadValue("${field.name}: $text does not fit this type")
    val scaled = number.movePointRight(field.decimals).stripTrailingZeros()
    if (scaled.scale() > 0) throw BadValue("${field.name}: $text has more than ${field.decimals} decimals")
    return scaled.toBigIntegerExact()
}
