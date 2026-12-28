package dev.tpp.debugger.engine.contract

import com.google.protobuf.ByteString
import com.google.protobuf.Descriptors.FieldDescriptor
import com.google.protobuf.Message
import java.math.BigDecimal

private const val LONGEST = 80

/** [value] of [field] as a person reads it. */
internal fun textOf(
    field: FieldDescriptor,
    known: Field,
    value: Any,
): String =
    when (value) {
        is List<*> -> value.joinToString(", ", "[", "]") { it.toString().trim() }.take(LONGEST)
        is Message -> known.withUnit(secondsOf(value).plain())
        is Boolean -> if (value) "Yes" else "No"
        is ByteString -> hex(value.toByteArray()).ifEmpty { "Empty" }
        is String -> "“$value”"
        is Number -> known.withUnit(numberText(field, known, value))
        else -> value.toString()
    }

private fun numberText(
    field: FieldDescriptor,
    known: Field,
    value: Number,
): String {
    if (value is Float || value is Double) return value.toString()
    val whole =
        when {
            !unsigned(field) -> BigDecimal(value.toLong())
            value is Int -> BigDecimal(value.toUInt().toLong())
            else -> BigDecimal(value.toLong().toULong().toString())
        }
    return whole.movePointLeft(known.decimals).toPlainString()
}

/** What [known] means, how [value] was sent when that differs from how it is shown, and what is allowed. */
internal fun noteOf(
    known: Field,
    value: Any,
): String {
    val sent = if (known.decimals > 0) "Sent as $value." else ""
    val rule = known.allowed().let { if (it.isEmpty()) "" else "$it." }
    return listOf(sent, known.meaning, rule).filter(String::isNotEmpty).joinToString(" ")
}
