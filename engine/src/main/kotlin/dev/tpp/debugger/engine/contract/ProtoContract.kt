package dev.tpp.debugger.engine.contract

import dev.tpp.link.core.LinkConfig

/** The name that the build light advertises. */
const val LIGHT_NAME: String = "Build light"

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

    /**
     * Reads [descriptors] and [numbers]; a [ContractProblem] says what is wrong. [own] marks a contract that a person added.
     * The link settings are always those of every service of the file, because they share one link.
     */
    fun read(
        descriptors: ByteArray,
        numbers: ByteArray,
        own: Boolean = false,
    ): Contract = read(descriptors, numbers, Ways(own = own))

    /**
     * How a contract is read: [first] shows the first service only, [starts] has values that a form starts with, by the path of
     * the field, and [byTool] names what only a tool of the app uses.
     */
    private class Ways(
        val own: Boolean = false,
        val first: Boolean = false,
        val starts: Map<String, String> = emptyMap(),
        val byTool: Set<String> = emptySet(),
    )

    private fun read(
        descriptors: ByteArray,
        numbers: ByteArray,
        ways: Ways,
    ): Contract {
        checkSizes(descriptors, numbers)
        return try {
            join(descriptors, numbers, ways)
        } catch (broken: RuntimeException) {
            // The protobuf library links a damaged descriptor set with unchecked exceptions of several kinds.
            refuse("The descriptor set is damaged: ${broken.javaClass.simpleName}. Make it again with protoc.")
        }
    }

    private fun join(
        descriptors: ByteArray,
        numbers: ByteArray,
        ways: Ways,
    ): Contract {
        val table = LinkNumbers.read(textOf(numbers))
        val files = ProtoFiles(descriptors)
        val rules = ProtoRules(files)
        val services = if (ways.first) table.services.take(1) else table.services
        services.flatMap { it.items }.forEach { checkNames(it, files) }
        val id = services.joinToString("+") { it.fullName }
        val labels = labelsOf(services)
        return Contract(
            id = if (ways.own) "own:$id" else id,
            title = labels.values.joinToString(" and "),
            source = services.map { it.file.substringAfterLast('/') }.distinct().joinToString(" and "),
            about = services.first().doc,
            entries = entriesOf(services, labels) { type -> ProtoShape(files.message(type), files, rules, ways.starts) },
            config = config(table),
            own = ways.own,
            byTool = services.flatMap { it.items }.filter { it.name in ways.byTool }.mapTo(HashSet()) { it.id },
        )
    }

    /** The short name of each service, or its full name when two of them end in the same word. */
    private fun labelsOf(services: List<NumberedService>): Map<String, String> {
        val short = services.map { it.fullName.substringAfterLast('.') }
        return services.zip(short).associate { (service, name) -> service.fullName to if (short.count(name::equals) == 1) name else service.fullName }
    }

    /** The starter service of the Link repository, acme.thermo.v1.Thermometer. */
    fun starter(): Contract = read(resource("thermo.binpb"), resource("thermo.link.json"))

    /** The build light of the firmware repository, buildlight.v1.BuildLight. The other service of the board is not shown. */
    fun light(): Contract = read(resource("buildlight.binpb"), resource("buildlight.link.json"), Ways(first = true, starts = mapOf("name" to "light")))

    /** The firmware updates of the Link repository, tpp.updates.v1.Updates. What changes the board is left to the tool for it. */
    fun updates(): Contract =
        read(
            resource("updates.binpb"),
            resource("updates.link.json"),
            Ways(starts = mapOf("attempt_id" to "0"), byTool = setOf("OfferUpdate", "UploadImage", "ApplyUpdate", "ConfirmUpdate", "RevertUpdate", "CancelUpdate", "PublishUpdateEvent", "PublishUpdateProgress")),
        )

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
        val method = files.methodOrNull(item.service, item.name) ?: refuse("The descriptor set has no ${item.fullName}. Give protoc every .proto of the link, or check that the two files belong together.")
        val same =
            method.inputType.fullName == item.input &&
                method.outputType.fullName == item.output &&
                method.isClientStreaming == item.word in CLIENT_STREAMS &&
                method.isServerStreaming == item.word in SERVER_STREAMS
        if (!same) refuse("${item.name} takes or returns something else in the descriptor set. The two files are not from the same version.")
    }

    private fun entriesOf(
        services: List<NumberedService>,
        labels: Map<String, String>,
        shape: (String) -> Shape,
    ): List<Entry> {
        val items = services.flatMap { it.items }
        val names = items.groupingBy { it.name }.eachCount()
        return items.map { item ->
            Entry(
                id = item.id,
                channel = item.channel,
                name = if (names[item.name] == 1) item.name else "${labels[item.service]}.${item.name}",
                kind = item.kind,
                doc = item.doc,
                request = shape(item.input),
                reply = shape(item.output),
                deadlineMs = item.deadlineMs,
                repeatable = item.repeatable,
                fromDevice = item.fromDevice,
            )
        }
    }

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
