package dev.tpp.updates

import com.google.protobuf.DescriptorProtos.FileDescriptorProto
import com.google.protobuf.DescriptorProtos.FileDescriptorSet
import com.google.protobuf.Descriptors.Descriptor
import com.google.protobuf.Descriptors.FileDescriptor
import com.google.protobuf.DurationProto

private const val RESOURCE = "/updates_descriptor.binpb"
private const val PACKAGE = "tpp.updates.v1"
private const val OWN = "tpp/updates/v1/"
private const val DURATION = "google/protobuf/duration.proto"

/**
 * The messages of the proto `tpp.updates.v1`, read at start from the serialized descriptor set that the link
 * repository keeps
 * (`updates/updates.binpb`, a resource of this library), so that they cannot differ from the proto the generated code
 * came from.
 *
 * Only the files of the package are built, with their dependencies cut to each other and to `duration.proto`
 * (protobuf-java's own);
 * options, which are no wire format, stay in the file as unknown fields, and the service is dropped.
 */
internal object Schema {
    private val files: Map<String, FileDescriptor> by lazy { build(load()) }

    private fun load(): Map<String, FileDescriptorProto> {
        val stream = checkNotNull(Schema::class.java.getResourceAsStream(RESOURCE)) { "no $RESOURCE in the jar" }
        val bytes = stream.use { it.readBytes() }
        return FileDescriptorSet
            .parseFrom(bytes)
            .fileList
            .filter { it.name.startsWith(OWN) }
            .associateBy { it.name }
    }

    private fun build(protos: Map<String, FileDescriptorProto>): Map<String, FileDescriptor> {
        val done = HashMap<String, FileDescriptor>()

        fun make(name: String): FileDescriptor =
            done.getOrPut(name) {
                if (name == DURATION) return@getOrPut DurationProto.getDescriptor()
                val proto = checkNotNull(protos[name]) { "no $name in the descriptor set" }
                val deps = proto.dependencyList.filter { it.startsWith(OWN) || it == DURATION }
                val cut =
                    proto
                        .toBuilder()
                        .clearDependency()
                        .clearPublicDependency()
                        .clearWeakDependency()
                        .clearService()
                deps.forEach { cut.addDependency(it) }
                FileDescriptor.buildFrom(cut.build(), deps.map(::make).toTypedArray())
            }
        protos.keys.forEach { make(it) }
        return done
    }

    /** The descriptor of the message [name] of the package, for example "OfferUpdateRequest". */
    fun type(name: String): Descriptor =
        files.values.firstNotNullOfOrNull { it.findMessageTypeByName(name) } ?: error("no message $PACKAGE.$name")
}
