package dev.tpp.debugger.engine.tests

import dev.tpp.debugger.engine.contract.BadValue
import dev.tpp.debugger.engine.contract.Entry
import dev.tpp.debugger.engine.contract.Field
import dev.tpp.debugger.engine.contract.FieldType
import dev.tpp.debugger.engine.contract.plain
import dev.tpp.debugger.engine.contract.withUnit
import java.math.BigDecimal

private val TENTH = BigDecimal("0.1")

/** A longer text does not fit into a message of Link. */
private const val LONGEST_TEXT = 65_535

/** A value made from a rule, with the words for it. */
internal class Sample(
    val field: Field,
    val value: String,
    val words: String,
    val allowed: Boolean,
)

/** The values that a form of [entry] starts with: each is inside its rules. */
fun startValues(entry: Entry): Map<String, String> =
    entry.request.fields
        .filter { it.type != FieldType.UNSUPPORTED && it.start.isNotEmpty() }
        .associate { it.path to it.start }

/** The payload of [entry] with [values], or null when the type cannot hold one of them. */
internal fun payloadOrNull(
    entry: Entry,
    values: Map<String, String>,
): ByteArray? =
    try {
        entry.request.encode(values)
    } catch (impossible: BadValue) {
        null
    }

/** For each rule of [entry]: the last value that is allowed and the first one that is not. */
internal fun samplesOf(entry: Entry): List<Sample> =
    entry.request.fields
        .flatMap { field -> numbers(field) + texts(field) }
        .filter { payloadOrNull(entry, startValues(entry) + (it.field.path to it.value)) != null }

private fun numbers(field: Field): List<Sample> {
    if (field.type != FieldType.NUMBER && field.type != FieldType.DURATION) return emptyList()

    fun sample(
        value: BigDecimal,
        allowed: Boolean,
    ) = Sample(field, value.plain(), field.withUnit(value.plain()), allowed)
    val low = field.rules.min
    val high = field.rules.max
    val lowStep = if (low != null && field.type == FieldType.DURATION) low.value.abs() * TENTH else BigDecimal.ONE.movePointLeft(field.decimals)
    val highStep = if (field.type == FieldType.DURATION) BigDecimal.ONE else BigDecimal.ONE.movePointLeft(field.decimals)
    return listOfNotNull(
        low?.let { sample(if (it.allowed) it.value else it.value + lowStep, true) },
        high?.let { sample(if (it.allowed) it.value else it.value - highStep, true) },
        low?.let { sample(if (it.allowed) it.value - lowStep else it.value, false) },
        high?.let { sample(if (it.allowed) it.value + highStep else it.value, false) },
    )
}

private fun texts(field: Field): List<Sample> {
    val longest = field.rules.maxLength
    if (longest == null || longest >= LONGEST_TEXT || field.type != FieldType.TEXT) return emptyList()
    return listOf(longest to true, longest + 1 to false).map { (size, allowed) ->
        Sample(field, "a".repeat(size), "$size bytes", allowed)
    }
}
