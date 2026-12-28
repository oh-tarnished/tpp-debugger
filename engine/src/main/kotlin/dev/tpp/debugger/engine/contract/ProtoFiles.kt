package dev.tpp.debugger.engine.contract

import com.google.protobuf.DescriptorProtos.FileDescriptorProto
import com.google.protobuf.DescriptorProtos.FileDescriptorSet
import com.google.protobuf.Descriptors.Descriptor
import com.google.protobuf.Descriptors.DescriptorValidationException
import com.google.protobuf.Descriptors.FieldDescriptor
import com.google.protobuf.Descriptors.FileDescriptor
import com.google.protobuf.Descriptors.MethodDescriptor
import com.google.protobuf.InvalidProtocolBufferException

private const val MESSAGE_TYPE = 4
private const val NESTED_TYPE = 3
private const val FIELD = 2
private const val MOST_FILES = 500
private const val LONGEST_COMMENT = 600
private const val LONGEST_REASON = 160
private val SPACES = Regex("\\s+")

/** The files of a descriptor set, linked, with the comments of their fields. */
internal class ProtoFiles(
    bytes: ByteArray,
) {
    private val protos: List<FileDescriptorProto> = parse(bytes)
    private val files = LinkedHashMap<String, FileDescriptor>()
    private val comments = HashMap<Pair<String, List<Int>>, String>()

    init {
        // A compiler writes every file after the files that it imports.
        for (proto in protos) {
            val imports = proto.dependencyList.map { files[it] ?: refuse(missing(proto.name, it)) }
            files[proto.name] = link(proto, imports)
            for (place in proto.sourceCodeInfo.locationList) {
                val text = tidy(place.leadingComments.replace(SPACES, " "), LONGEST_COMMENT)
                if (text.isNotEmpty()) comments[proto.name to place.pathList] = text
            }
        }
        checkDuration()
    }

    private fun checkDuration() {
        val type = messageOrNull(DURATION) ?: return
        val parts = listOf("seconds" to FieldDescriptor.Type.INT64, "nanos" to FieldDescriptor.Type.INT32)
        val fits = parts.all { (name, kind) -> type.findFieldByName(name)?.let { it.type == kind && !it.isRepeated } == true }
        if (!fits) refuse("The descriptor set has a $DURATION that is not the one of Google.")
    }

    private fun missing(
        file: String,
        import: String,
    ) = "${tidy(file, LONGEST_REASON)} imports ${tidy(import, LONGEST_REASON)}, which is not in the descriptor set. Make it with --include_imports."

    private fun parse(bytes: ByteArray): List<FileDescriptorProto> {
        val set =
            try {
                FileDescriptorSet.parseFrom(bytes).fileList
            } catch (_: InvalidProtocolBufferException) {
                refuse("The descriptor set cannot be read: it is another kind of file, or it was cut. Make it with protoc --descriptor_set_out.")
            }
        if (set.isEmpty()) refuse("The descriptor set has no .proto in it.")
        if (set.size > MOST_FILES) refuse("The descriptor set has ${set.size} files. The app reads at most $MOST_FILES.")
        return set
    }

    private fun link(
        proto: FileDescriptorProto,
        imports: List<FileDescriptor>,
    ): FileDescriptor =
        try {
            FileDescriptor.buildFrom(proto, imports.toTypedArray())
        } catch (broken: DescriptorValidationException) {
            refuse("The descriptor set does not fit together: ${tidy(broken.message.orEmpty(), LONGEST_REASON)}")
        }

    /** The message with this full name; a [ContractProblem] names it when it is missing. */
    fun message(fullName: String): Descriptor = messageOrNull(fullName) ?: refuse("$fullName is not in the descriptor set.")

    /** The method [name] of [service], or null. */
    fun methodOrNull(
        service: String,
        name: String,
    ): MethodDescriptor? = files.values.firstNotNullOfOrNull { file -> file.services.firstOrNull { it.fullName == service } }?.findMethodByName(name)

    /** The message with this full name, or null. */
    fun messageOrNull(fullName: String): Descriptor? =
        files.values
            .filter { it.`package`.isEmpty() || fullName.startsWith(it.`package` + ".") }
            .firstNotNullOfOrNull { file ->
                val parts = fullName.removePrefix(file.`package` + ".").split('.')
                parts.drop(1).fold(file.findMessageTypeByName(parts.first())) { type, part -> type?.findNestedTypeByName(part) }
            }

    /** The comment above [field] in its .proto, or an empty text. */
    fun commentOf(field: FieldDescriptor): String =
        comments[field.file.name to pathOf(field.containingType) + listOf(FIELD, field.index)].orEmpty()

    private fun pathOf(type: Descriptor): List<Int> =
        type.containingType?.let { pathOf(it) + listOf(NESTED_TYPE, type.index) } ?: listOf(MESSAGE_TYPE, type.index)
}
