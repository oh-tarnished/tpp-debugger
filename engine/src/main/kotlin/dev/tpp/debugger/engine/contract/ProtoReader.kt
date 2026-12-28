package dev.tpp.debugger.engine.contract

import com.google.protobuf.ByteString
import com.google.protobuf.Descriptors.Descriptor
import com.google.protobuf.Descriptors.FieldDescriptor
import com.google.protobuf.Descriptors.FieldDescriptor.JavaType
import com.google.protobuf.InvalidProtocolBufferException

private const val WIRE_BITS = 3
private const val WIRE_MASK = 7L
private const val GROUP = 7
private const val MORE = 0x80
private const val LONGEST_VARINT = 10
private const val VARINT = 0
private const val FIXED64 = 1
private const val LENGTH = 2
private const val FIXED32 = 5
private const val DEEPEST = 16
private const val MOST_ROWS = 2000

/** Reads a protobuf payload field by field and keeps the place of every field: the parser of protobuf does not tell it. */
internal class ProtoReader(
    private val shape: ProtoShape,
) {
    private class Broken(
        message: String,
    ) : Exception(message)

    private class Cursor(
        val bytes: ByteArray,
        var at: Int,
        val end: Int,
    )

    /** The fields of [bytes], read as a [type]. */
    fun read(
        type: Descriptor,
        bytes: ByteArray,
    ): Decoded {
        val out = ArrayList<DecodedField>()
        return try {
            message(type, Cursor(bytes, 0, bytes.size), "", out, 0)
            Decoded(out)
        } catch (broken: Broken) {
            Decoded(out, "Cannot be read as ${type.name}: ${broken.message}")
        } catch (broken: InvalidProtocolBufferException) {
            Decoded(out, "Cannot be read as ${type.name}: ${broken.message}")
        }
    }

    private fun message(
        type: Descriptor,
        cursor: Cursor,
        prefix: String,
        out: MutableList<DecodedField>,
        depth: Int,
    ) {
        if (depth > DEEPEST) throw Broken("too many messages inside each other")
        val seen = HashSet<Int>()
        while (cursor.at < cursor.end) {
            if (out.size > MOST_ROWS) throw Broken("it has more than $MOST_ROWS fields")
            val start = cursor.at
            val tag = varint(cursor)
            val number = (tag ushr WIRE_BITS).toInt()
            val field = type.findFieldByNumber(number)
            val body = body(cursor, (tag and WIRE_MASK).toInt())
            seen += number
            if (field == null) {
                out += DecodedField("${prefix}field $number", "${cursor.at - start} bytes", "The contract does not know this field.", start, cursor.at)
            } else {
                field(field, body, Place(start, cursor, prefix, depth), out)
            }
        }
        type.fields.filter { it.number !in seen }.forEach { out += missing(it, prefix, cursor.end) }
    }

    private class Place(
        val start: Int,
        val cursor: Cursor,
        val prefix: String,
        val depth: Int,
    )

    private fun field(
        field: FieldDescriptor,
        body: Int,
        place: Place,
        out: MutableList<DecodedField>,
    ) {
        val path = place.prefix + field.name
        val known = shape.describe(field, path)
        val end = place.cursor.at
        if (field.javaType == JavaType.MESSAGE && field.messageType.fullName != DURATION) {
            out += DecodedField(path, "${end - body} bytes", known.meaning.ifEmpty { "Holds the fields below." }, place.start, body, group = true)
            message(field.messageType, Cursor(place.cursor.bytes, body, end), "$path.", out, place.depth + 1)
        } else {
            val alone = partly(field.containingType, ByteString.copyFrom(place.cursor.bytes, place.start, end - place.start))
            val value = alone.getField(field)
            out += DecodedField(path, textOf(field, known, value), noteOf(known, value), place.start, end)
        }
    }

    private fun missing(
        field: FieldDescriptor,
        prefix: String,
        at: Int,
    ): DecodedField {
        val known = shape.describe(field, prefix + field.name)
        val plain = field.javaType != JavaType.MESSAGE && !field.isRepeated && !field.hasPresence()
        val value = if (plain) textOf(field, known, field.defaultValue) else "Not sent"
        val why = if (plain) "Not sent: this is the default value." else "It takes no bytes."
        return DecodedField(known.path, value, listOf(why, known.meaning).filter(String::isNotEmpty).joinToString(" "), at, at)
    }

    /** Moves over the value of a field and returns where its content starts. */
    private fun body(
        cursor: Cursor,
        wire: Int,
    ): Int {
        val before = cursor.at
        val size =
            when (wire) {
                VARINT -> {
                    varint(cursor)
                    return before
                }
                FIXED64 -> Long.SIZE_BYTES.toLong()
                FIXED32 -> Int.SIZE_BYTES.toLong()
                LENGTH -> varint(cursor)
                else -> throw Broken("wire type $wire at byte $before")
            }
        val content = cursor.at
        if (size < 0 || size > cursor.end - content) throw Broken("it ends too early, at byte ${cursor.end}")
        cursor.at = content + size.toInt()
        return content
    }

    private fun varint(cursor: Cursor): Long {
        var value = 0L
        for (i in 0 until LONGEST_VARINT) {
            if (cursor.at >= cursor.end) throw Broken("it ends too early, at byte ${cursor.end}")
            val byte = cursor.bytes[cursor.at++].toInt()
            value = value or ((byte and MORE - 1).toLong() shl GROUP * i)
            if (byte and MORE == 0) return value
        }
        throw Broken("a number is too long")
    }
}
