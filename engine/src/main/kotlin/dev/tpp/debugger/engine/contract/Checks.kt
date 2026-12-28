package dev.tpp.debugger.engine.contract

import java.math.BigDecimal

/** The number in [text], or null when it is not one. A comma counts as a decimal point. */
fun numberIn(text: String): BigDecimal? = text.trim().replace(',', '.').toBigDecimalOrNull()

/** The number as a person writes it: no exponent, no needless zeros. */
fun BigDecimal.plain(): String = (if (signum() == 0) BigDecimal.ZERO else stripTrailingZeros()).toPlainString()

/** [text] with the unit of the field after it. */
fun Field.withUnit(text: String): String = if (unit.isEmpty()) text else "$text $unit"

/** What the rules allow, in words, or an empty text when they say nothing. */
fun Field.allowed(): String {
    val min = rules.min
    val max = rules.max
    val range =
        when {
            min != null && max != null && min.allowed && max.allowed -> "From ${min.value.plain()} to ${withUnit(max.value.plain())}"
            else -> listOfNotNull(min?.let { low(it) }, max?.let { high(it) }).joinToString(", ").replaceFirstChar(Char::uppercase)
        }
    val length =
        when {
            rules.minLength != null && rules.maxLength != null -> "Between ${rules.minLength} and ${rules.maxLength} bytes"
            rules.maxLength != null -> "At most ${rules.maxLength} bytes"
            rules.minLength != null -> "At least ${rules.minLength} bytes"
            else -> ""
        }
    return listOf(range, length, if (rules.required) "Required" else "").filter(String::isNotEmpty).joinToString(". ")
}

private fun Field.low(bound: Bound) = (if (bound.allowed) "at least " else "more than ") + withUnit(bound.value.plain())

private fun Field.high(bound: Bound) = (if (bound.allowed) "at most " else "less than ") + withUnit(bound.value.plain())

/** Why [text] breaks the rules of this field, or null when it keeps them. */
fun Field.check(text: String): String? {
    if (text.isBlank()) return if (rules.required) "This field is required" else null
    return when (type) {
        FieldType.NUMBER, FieldType.DURATION -> checkNumber(text)
        FieldType.TEXT, FieldType.BYTES -> checkLength(text)
        else -> null
    }
}

private fun Field.checkNumber(text: String): String? {
    val number = numberIn(text) ?: return "This is not a number"
    val low = rules.min?.let { if (it.allowed) number < it.value else number <= it.value } ?: false
    val high = rules.max?.let { if (it.allowed) number > it.value else number >= it.value } ?: false
    return if (low || high) "Outside the rule: ${allowed().substringBefore(". ").replaceFirstChar(Char::lowercase)}" else null
}

private fun Field.checkLength(text: String): String? {
    val size = if (type == FieldType.BYTES) text.count { it.isLetterOrDigit() } / 2 else text.encodeToByteArray().size
    val short = rules.minLength?.let { size < it } ?: false
    val long = rules.maxLength?.let { size > it } ?: false
    return if (short || long) "$size bytes: ${allowed().substringBefore(". ").replaceFirstChar(Char::lowercase)}" else null
}
