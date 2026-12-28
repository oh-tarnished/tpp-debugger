package dev.tpp.debugger.engine.contract

import com.google.protobuf.Descriptors.Descriptor
import com.google.protobuf.Descriptors.FieldDescriptor
import com.google.protobuf.Descriptors.FieldDescriptor.JavaType
import java.math.BigDecimal
import java.math.BigInteger

private const val DEEPEST = 4
private const val MOST_FIELDS = 400
private const val INT_BITS = 32
private const val LONG_BITS = 64

/** One protobuf message, from its descriptor: the form fields, and both directions of the bytes. */
internal class ProtoShape(
    private val type: Descriptor,
    private val files: ProtoFiles,
    private val rules: ProtoRules,
    private val starts: Map<String, String> = emptyMap(),
) : Shape {
    private var visited = 0
    override val name: String = type.name
    override val fields: List<Field> = leaves(type, "", 0)
    private val byPath = fields.associateBy { it.path }

    override fun decode(bytes: ByteArray): Decoded = ProtoReader(this).read(type, bytes)

    override fun encode(values: Map<String, String>): ByteArray = ProtoWriter(byPath).write(type, values)

    /** The field at [path], described; a group of fields has its comment only. */
    fun describe(
        field: FieldDescriptor,
        path: String,
    ): Field = byPath[path] ?: Field(path, FieldType.UNSUPPORTED, meaning = files.commentOf(field))

    private fun leaves(
        type: Descriptor,
        prefix: String,
        depth: Int,
    ): List<Field> =
        type.fields.flatMap { field ->
            // Messages inside messages multiply, so a small file could ask for millions of fields.
            if (++visited > MOST_FIELDS) refuse("$name has more than $MOST_FIELDS fields, with the messages inside it. That is more than the app can show.")
            val path = prefix + field.name
            val opens = field.javaType == JavaType.MESSAGE && !field.isRepeated && field.messageType.fullName != DURATION
            if (opens && depth < DEEPEST) leaves(field.messageType, "$path.", depth + 1) else listOf(leaf(field, path))
        }

    private fun leaf(
        field: FieldDescriptor,
        path: String,
    ): Field {
        val kind = typeOf(field)
        val (unit, decimals) = if (kind == FieldType.NUMBER) unitIn(field.name) else ("s".takeIf { kind == FieldType.DURATION }.orEmpty() to 0)
        val limits = rules.of(field, decimals)
        return Field(
            path = path,
            type = kind,
            unit = unit,
            decimals = decimals,
            meaning = files.commentOf(field),
            rules = limits,
            start = starts[path] ?: colorStart(field) ?: if (field.realContainingOneof == null) startOf(kind, limits) else "",
            choices = if (kind == FieldType.CHOICE) field.enumType.values.map { it.name } else emptyList(),
            span = spanOf(field, decimals),
        )
    }

    private fun startOf(
        kind: FieldType,
        limits: Rules,
    ): String =
        when (kind) {
            FieldType.NUMBER, FieldType.DURATION -> {
                val low = limits.min?.value
                val high = limits.max?.value
                var start = BigDecimal.ONE
                if (low != null && start < low) start = low
                if (high != null && start > high) start = high
                start.plain()
            }
            FieldType.SWITCH -> "false"
            else -> ""
        }
}

internal fun typeOf(field: FieldDescriptor): FieldType =
    when {
        field.isRepeated -> FieldType.UNSUPPORTED
        field.javaType == JavaType.MESSAGE -> if (field.messageType.fullName == DURATION) FieldType.DURATION else FieldType.UNSUPPORTED
        field.javaType == JavaType.BOOLEAN -> FieldType.SWITCH
        field.javaType == JavaType.STRING -> FieldType.TEXT
        field.javaType == JavaType.BYTE_STRING -> FieldType.BYTES
        field.javaType == JavaType.ENUM -> FieldType.CHOICE
        else -> FieldType.NUMBER
    }

/** Whether [field] is an unsigned integer. */
internal fun unsigned(field: FieldDescriptor): Boolean =
    field.type in
        setOf(
            FieldDescriptor.Type.UINT32,
            FieldDescriptor.Type.UINT64,
            FieldDescriptor.Type.FIXED32,
            FieldDescriptor.Type.FIXED64,
        )

private fun spanOf(
    field: FieldDescriptor,
    decimals: Int,
): ClosedRange<BigDecimal>? {
    val bits =
        when (field.javaType) {
            JavaType.INT -> INT_BITS
            JavaType.LONG -> LONG_BITS
            else -> return null
        }
    val one = BigInteger.ONE
    val low = if (unsigned(field)) BigInteger.ZERO else one.shiftLeft(bits - 1).negate()
    val high = one.shiftLeft(if (unsigned(field)) bits else bits - 1) - one
    return BigDecimal(low, decimals)..BigDecimal(high, decimals)
}
