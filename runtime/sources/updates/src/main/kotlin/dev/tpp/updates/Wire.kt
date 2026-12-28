package dev.tpp.updates

import com.google.protobuf.ByteString
import com.google.protobuf.Descriptors.FieldDescriptor
import com.google.protobuf.DynamicMessage
import dev.tpp.updates.core.Decision
import dev.tpp.updates.core.UpdateReason
import dev.tpp.updates.core.UpdateState
import dev.tpp.updates.core.Version
import kotlin.time.Duration

private const val NANOS = 1_000_000_000L

/**
 * A message of the proto by type name and field name, from Kotlin values; the fields that are not given stay at their
 * defaults.
 */
internal fun msg(
    type: String,
    vararg fields: Pair<String, Any?>,
): DynamicMessage {
    val descriptor = Schema.type(type)
    val builder = DynamicMessage.newBuilder(descriptor)
    for ((name, value) in fields) {
        if (value == null) continue
        val field = checkNotNull(descriptor.findFieldByName(name)) { "$type has no field $name" }
        builder.setField(field, convert(field, value))
    }
    return builder.build()
}

private fun convert(
    field: FieldDescriptor,
    value: Any,
): Any =
    when (value) {
        is ByteArray -> ByteString.copyFrom(value)
        is UpdateState -> field.enumType.findValueByNumber(value.number)
        is UpdateReason -> field.enumType.findValueByNumber(value.number)
        is Decision -> field.enumType.findValueByNumber(value.number)
        is Version -> versionMessage(value)
        is Duration -> durationMessage(value)
        else -> value
    }

private fun versionMessage(v: Version): DynamicMessage =
    msg("Version", "major" to v.major, "minor" to v.minor, "revision" to v.revision, "build" to v.build)

private fun durationMessage(d: Duration): DynamicMessage {
    val descriptor =
        com.google.protobuf.DurationProto
            .getDescriptor()
            .findMessageTypeByName("Duration")
    val whole = d.inWholeSeconds
    return DynamicMessage
        .newBuilder(descriptor)
        .setField(descriptor.findFieldByName("seconds"), whole)
        .setField(descriptor.findFieldByName("nanos"), (d.inWholeNanoseconds - whole * NANOS).toInt())
        .build()
}
