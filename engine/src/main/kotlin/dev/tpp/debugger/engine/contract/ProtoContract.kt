package dev.tpp.debugger.engine.contract

import dev.tpp.link.core.LinkConfig

private const val PROTOBUF_CODEC = 1
private const val STREAM_WINDOW = 4
private const val MEGABYTE = 1024 * 1024
private const val BYTE_ORDER_MARK = 0xFEFF
private val CLIENT_STREAMS = setOf("client_stream", "bidi_stream")
private val SERVER_STREAMS = setOf("server_stream", "bidi_stream")

/**
 * Makes a [Contract] from any .proto: the descriptor set (with imports, and with source info for the comments), and the
 * contract file of protoc-gen-link, which holds the numbers on the wire. Both may come from anywhere, so both are checked
 * in full, alone and against each other, before anything of them is used.
 */
object ProtoContract {
    /** The largest descriptor set that is read, in bytes. */
    const val LARGEST_DESCRIPTORS: Int = 4 * MEGABYTE

    /** The largest contract file that is read, in bytes. */
    const val LARGEST_NUMBERS: Int = MEGABYTE

    /** Reads [descriptors] and [numbers]; a [ContractProblem] says what is wrong. [own] marks a contract that a person added. */
    fun read(
        descriptors: ByteArray,
        numbers: ByteArray,
        own: Boolean = false,
    ): Contract {
        checkSizes(descriptors, numbers)
        return try {
            join(descriptors, numbers, own)
        } catch (broken: RuntimeException) {
            // The protobuf library links a damaged descriptor set with unchecked exceptions of several kinds.
            refuse("The descriptor set is damaged: ${broken.javaClass.simpleName}. Make it again with protoc.")
        }
    }

    private fun join(
        descriptors: ByteArray,
        numbers: ByteArray,
        own: Boolean,
    ): Contract {
        val table = LinkNumbers.read(textOf(numbers))
        val files = ProtoFiles(descriptors)
        val rules = ProtoRules(files)
        table.items.forEach { checkNames(it, files) }
        val names = table.items.groupingBy { it.name }.eachCount()
        val short = table.services.map { it.fullName.substringAfterLast('.') }
        val labels = table.services.associate { service -> service.fullName to service.fullName.substringAfterLast('.').let { if (short.count(it::equals) == 1) it else service.fullName } }
        val id = table.services.joinToString("+") { it.fullName }
        return Contract(
            id = if (own) "own:$id" else id,
            title = labels.values.joinToString(" and "),
            source = table.services.map { it.file.substringAfterLast('/') }.distinct().joinToString(" and "),
            about = table.services.first().doc,
            entries = table.items.map { entry(it, files, rules, if (names.getValue(it.name) == 1) it.name else "${labels[it.service]}.${it.name}") },
            config = config(table),
            own = own,
        )
    }

    /** The starter service of the Link repository, acme.thermo.v1.Thermometer. */
    fun starter(): Contract = read(resource("thermo.binpb"), resource("thermo.link.json"))

    private fun resource(name: String): ByteArray = checkNotNull(ProtoContract::class.java.getResourceAsStream("/contracts/$name")) { "no $name" }.use { it.readBytes() }

    private fun checkSizes(
        descriptors: ByteArray,
        numbers: ByteArray,
    ) {
        if (descriptors.isEmpty()) refuse("The descriptor set is empty.")
        if (numbers.isEmpty()) refuse("The .link.json is empty.")
        if (descriptors.size > LARGEST_DESCRIPTORS) refuse("The descriptor set is larger than 4 MB, which is the limit of the app.")
        if (numbers.size > LARGEST_NUMBERS) refuse("The .link.json is larger than 1 MB, which is the limit of the app.")
    }

    private fun textOf(numbers: ByteArray): String =
        try {
            numbers.decodeToString(throwOnInvalidSequence = true).removePrefix(BYTE_ORDER_MARK.toChar().toString())
        } catch (_: CharacterCodingException) {
            refuse("The .link.json is not a text file. Are the two files swapped?")
        }

    /** The number must be about the same method and messages as the descriptors. */
    private fun checkNames(
        item: NumberedItem,
        files: ProtoFiles,
    ) {
        val method = files.methodOrNull(item.service, item.name) ?: refuse("The descriptor set has no ${item.fullName}. The two files are not from the same .proto.")
        val same =
            method.inputType.fullName == item.input &&
                method.outputType.fullName == item.output &&
                method.isClientStreaming == item.word in CLIENT_STREAMS &&
                method.isServerStreaming == item.word in SERVER_STREAMS
        if (!same) refuse("${item.name} takes or returns something else in the descriptor set. The two files are not from the same version.")
    }

    private fun entry(
        item: NumberedItem,
        files: ProtoFiles,
        rules: ProtoRules,
        name: String,
    ): Entry =
        Entry(
            id = item.id,
            channel = item.channel,
            name = name,
            kind = item.kind,
            doc = item.doc,
            request = ProtoShape(files.message(item.input), files, rules),
            reply = ProtoShape(files.message(item.output), files, rules),
            deadlineMs = item.deadlineMs,
            repeatable = item.repeatable,
            fromDevice = item.fromDevice,
        )

    private fun config(table: LinkNumbers): LinkConfig =
        LinkConfig(
            channels = maxOf(LinkConfig().channels, table.channels),
            maxMessage = maxOf(1, table.items.maxOf { it.largest }),
            namesCount = table.digests.size - 1,
            namesDigests = table.digests,
            schemaDigest = table.schema,
            codecs = listOf(PROTOBUF_CODEC),
            streamWindow = if (table.streams) STREAM_WINDOW else 0,
        )
}
