package dev.tpp.debugger.engine.contract

import com.google.protobuf.DescriptorProtos.FileDescriptorProto
import com.google.protobuf.DescriptorProtos.FileDescriptorSet
import com.google.protobuf.Descriptors.Descriptor
import com.google.protobuf.Descriptors.FieldDescriptor
import com.google.protobuf.Descriptors.FileDescriptor

private const val MESSAGE_TYPE = 4
private const val NESTED_TYPE = 3
private const val FIELD = 2

/** The files of a descriptor set, linked, with the comments of their fields. */
internal class ProtoFiles(
    bytes: ByteArray,
) {
    private val protos: List<FileDescriptorProto> = FileDescriptorSet.parseFrom(bytes).fileList
    private val files = LinkedHashMap<String, FileDescriptor>()
    private val comments = HashMap<Pair<String, List<Int>>, String>()

    init {
        // A compiler writes every file after the files that it imports.
        for (proto in protos) {
            val imports = proto.dependencyList.map { files[it] ?: error("${proto.name} imports $it, which is not in the set") }
            files[proto.name] = FileDescriptor.buildFrom(proto, imports.toTypedArray())
            for (place in proto.sourceCodeInfo.locationList) {
                val text = place.leadingComments.trim().replace(Regex("\\s+"), " ")
                if (text.isNotEmpty()) comments[proto.name to place.pathList] = text
            }
        }
    }

    /** The message with this full name; an exception names it when it is missing. */
    fun message(fullName: String): Descriptor = messageOrNull(fullName) ?: error("$fullName is not in the descriptor set")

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
