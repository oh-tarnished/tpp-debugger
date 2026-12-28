package dev.tpp.debugger.engine.contract

import com.google.protobuf.ByteString
import com.google.protobuf.Descriptors.Descriptor
import com.google.protobuf.Descriptors.FieldDescriptor
import com.google.protobuf.DynamicMessage
import com.google.protobuf.Message
import java.math.BigDecimal

private const val VALIDATE_FIELD = 1159 // (buf.validate.field)
private const val FIELD_BEHAVIOR = 1052 // (google.api.field_behavior)
private const val REQUIRED = 2L
private const val NANOS = 9

/** The full name of the well-known type of a time span. */
internal const val DURATION: String = "google.protobuf.Duration"

/** Reads the rules of a field from its options, as they are in the descriptor set, with no generated code for them. */
internal class ProtoRules(
    files: ProtoFiles,
) {
    private val rulesType = files.messageOrNull("buf.validate.FieldRules")

    /** The rules of [field]; numbers are in the unit that a person reads, with [decimals] decimals. */
    fun of(
        field: FieldDescriptor,
        decimals: Int,
    ): Rules {
        val options = field.toProto().options.unknownFields
        val behaviour = options.getField(FIELD_BEHAVIOR)
        val packed = behaviour.lengthDelimitedList.flatMap { bytes -> bytes.toByteArray().map { it.toLong() } }
        val required = REQUIRED in behaviour.varintList || REQUIRED in packed
        val bytes = options.getField(VALIDATE_FIELD).lengthDelimitedList.lastOrNull()
        if (bytes == null || rulesType == null) return Rules(required)
        val all = partly(rulesType, bytes)
        val typed = all.allFields.values.filterIsInstance<Message>().firstOrNull() ?: return Rules(required)
        return Rules(
            required = required,
            min = typed.bound("gte", true, decimals) ?: typed.bound("gt", false, decimals),
            max = typed.bound("lte", true, decimals) ?: typed.bound("lt", false, decimals),
            minLength = typed.size("min_len") ?: typed.size("min_bytes") ?: typed.size("len"),
            maxLength = typed.size("max_len") ?: typed.size("max_bytes") ?: typed.size("len"),
        )
    }

    private fun Message.rule(name: String): Any? =
        descriptorForType.findFieldByName(name)?.takeIf { !it.isRepeated && hasField(it) }?.let { getField(it) }

    private fun Message.size(name: String): Int? = (rule(name) as? Number)?.toLong()?.let { if (it < 0) Int.MAX_VALUE else minOf(it, Int.MAX_VALUE.toLong()).toInt() }

    private fun Message.bound(
        name: String,
        allowed: Boolean,
        decimals: Int,
    ): Bound? =
        when (val value = rule(name)) {
            is Message -> if (value.descriptorForType.fullName == DURATION) Bound(secondsOf(value), allowed) else null
            is Float, is Double -> value.toString().toBigDecimalOrNull()?.let { Bound(it.movePointLeft(decimals), allowed) }
            is Number -> Bound(BigDecimal.valueOf(value.toLong()).movePointLeft(decimals), allowed)
            else -> null
        }
}

/** [bytes] as a [type], also when a required field is missing: the message is only shown. */
internal fun partly(
    type: Descriptor,
    bytes: ByteString,
): DynamicMessage = DynamicMessage.newBuilder(type).mergeFrom(bytes).buildPartial()

/** The seconds of a Duration message. */
internal fun secondsOf(duration: Message): BigDecimal {
    val type = duration.descriptorForType
    val seconds = duration.getField(type.findFieldByName("seconds")) as Long
    val nanos = duration.getField(type.findFieldByName("nanos")) as Int
    return BigDecimal.valueOf(seconds) + BigDecimal.valueOf(nanos.toLong(), NANOS)
}

/**
 * The unit in the name of a field, by the habit of the Google API rules (interval_ms, centi_celsius): how it is written,
 * and how many decimals the number on the wire has in it. A name that says nothing has no unit.
 */
internal fun unitIn(name: String): Pair<String, Int> {
    val words = name.lowercase().split('_')
    val unit = UNITS[words.last()] ?: return "" to 0
    val prefix = words.getOrNull(words.size - 2)
    return unit to (PREFIXES[prefix] ?: 0)
}

private val PREFIXES = mapOf("deci" to 1, "centi" to 2, "milli" to 3, "micro" to 6)

private val UNITS =
    mapOf(
        "celsius" to "°C",
        "ms" to "ms",
        "millis" to "ms",
        "seconds" to "s",
        "percent" to "%",
        "degrees" to "°",
        "volts" to "V",
        "amps" to "A",
        "watts" to "W",
        "meters" to "m",
        "hertz" to "Hz",
        "bytes" to "bytes",
    )
