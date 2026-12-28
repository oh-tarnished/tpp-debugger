package dev.tpp.debugger.engine.contract

import com.google.protobuf.ByteString
import com.google.protobuf.Descriptors.Descriptor
import com.google.protobuf.Descriptors.FieldDescriptor
import com.google.protobuf.Descriptors.FieldDescriptor.JavaType
import com.google.protobuf.DynamicMessage
import com.google.protobuf.Message

private const val NANOS = 9
private const val HEX = 16

/** Writes a protobuf message from the texts of a form. */
internal class ProtoWriter(
    private val fields: Map<String, Field>,
) {
    /** The bytes of a message of [type] with [values] by path; a path without a value is left out. */
    fun write(
        type: Descriptor,
        values: Map<String, String>,
    ): ByteArray = build(type, values, "").toByteArray()

    private fun build(
        type: Descriptor,
        values: Map<String, String>,
        prefix: String,
    ): Message {
        val message = DynamicMessage.newBuilder(type)
        for (field in type.fields) {
            val path = prefix + field.name
            val text = values[path]
            val known = fields[path]
            when {
                text != null && known != null -> message.setField(field, valueOf(field, known, text))
                values.keys.any { it.startsWith("$path.") } -> message.setField(field, build(field.messageType, values, "$path."))
            }
        }
        return message.buildPartial()
    }

    private fun valueOf(
        field: FieldDescriptor,
        known: Field,
        text: String,
    ): Any =
        when (known.type) {
            FieldType.DURATION -> duration(field.messageType, known, text)
            FieldType.SWITCH -> text.toBooleanStrictOrNull() ?: throw BadValue("${known.name} is true or false")
            FieldType.TEXT -> text
            FieldType.BYTES -> ByteString.copyFrom(bytesIn(text) ?: throw BadValue("${known.name}: write bytes as 0A 1F"))
            FieldType.CHOICE -> field.enumType.findValueByName(text) ?: throw BadValue("${known.name} has no value $text")
            FieldType.NUMBER -> number(field, known, text)
            FieldType.UNSUPPORTED -> throw BadValue("${known.name} cannot be filled in yet")
        }

    private fun number(
        field: FieldDescriptor,
        known: Field,
        text: String,
    ): Any =
        when (field.javaType) {
            JavaType.INT -> wireNumber(known, text).toInt()
            JavaType.LONG -> wireNumber(known, text).toLong()
            else -> {
                val value = numberIn(text)?.movePointRight(known.decimals) ?: throw BadValue("${known.name}: '$text' is not a number")
                if (field.javaType == JavaType.FLOAT) value.toFloat() else value.toDouble()
            }
        }

    private fun duration(
        type: Descriptor,
        known: Field,
        text: String,
    ): Message {
        val value = numberIn(text) ?: throw BadValue("${known.name}: '$text' is not a number of seconds")
        val nanos = value.movePointRight(NANOS).stripTrailingZeros()
        if (nanos.scale() > 0) throw BadValue("${known.name}: $text is finer than a nanosecond")
        val parts = nanos.toBigIntegerExact().divideAndRemainder(1_000_000_000L.toBigInteger())
        if (parts[0].bitLength() > Long.SIZE_BITS - 1) throw BadValue("${known.name}: $text does not fit this type")
        return DynamicMessage
            .newBuilder(type)
            .setField(type.findFieldByName("seconds"), parts[0].toLong())
            .setField(type.findFieldByName("nanos"), parts[1].toInt())
            .build()
    }
}

/** The bytes in [text], written as hexadecimal pairs with or without spaces, or null when it is something else. */
fun bytesIn(text: String): ByteArray? {
    val digits = text.filterNot(Char::isWhitespace)
    if (digits.length % 2 != 0 || digits.any { it.digitToIntOrNull(HEX) == null }) return null
    return ByteArray(digits.length / 2) { digits.substring(it * 2, it * 2 + 2).toInt(HEX).toByte() }
}

/** The bytes as hexadecimal pairs. */
fun hex(bytes: ByteArray): String = bytes.joinToString(" ") { "%02X".format(it) }
