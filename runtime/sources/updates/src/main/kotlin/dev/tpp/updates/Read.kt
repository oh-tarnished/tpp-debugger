package dev.tpp.updates

import com.google.protobuf.ByteString
import com.google.protobuf.Descriptors.EnumValueDescriptor
import com.google.protobuf.Descriptors.FieldDescriptor
import com.google.protobuf.DynamicMessage
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds

private fun DynamicMessage.field(name: String): FieldDescriptor =
    checkNotNull(descriptorForType.findFieldByName(name)) { "${descriptorForType.name} has no field $name" }

/** The int32 or sfixed32 field [name]. */
internal fun DynamicMessage.int(name: String): Int = getField(field(name)) as Int

/** The int64 field [name]. */
internal fun DynamicMessage.long(name: String): Long = getField(field(name)) as Long

/** The bool field [name]. */
internal fun DynamicMessage.bool(name: String): Boolean = getField(field(name)) as Boolean

/** The bytes field [name]. */
internal fun DynamicMessage.bytes(name: String): ByteArray = (getField(field(name)) as ByteString).toByteArray()

/** The number of the enum field [name]; a value that the descriptor does not know is its number as it came. */
internal fun DynamicMessage.number(name: String): Int =
    getField(field(name)).let { if (it is EnumValueDescriptor) it.number else it as Int }

/** The message field [name], or null when it is absent. */
internal fun DynamicMessage.sub(name: String): DynamicMessage? =
    field(name).let { if (hasField(it)) getField(it) as DynamicMessage else null }

/** The Duration field [name]; zero when it is absent. */
internal fun DynamicMessage.duration(name: String): Duration =
    sub(name)?.let { it.long("seconds").seconds + it.int("nanos").toLong().nanoseconds } ?: Duration.ZERO
