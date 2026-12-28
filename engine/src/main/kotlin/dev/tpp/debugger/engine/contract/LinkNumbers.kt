package dev.tpp.debugger.engine.contract

import java.security.MessageDigest

private const val FIRST_ID = 32L
private const val LAST_ID = 12287L
private const val MOST_ENTRIES = 1000
private const val MOST_SERVICES = 32
private const val MOST_ITEMS = 256
private const val LAST_CHANNEL = 15L
private const val LARGEST_MESSAGE = 65535L
private const val LONGEST_DEADLINE = 3_600_000L
private const val LARGEST_WINDOW = 15L
private const val DIGEST_BYTES = 4
private const val HEX = 16
private const val UINT_MAX = 0xFFFF_FFFFL
private val HEX_DIGEST = Regex("[0-9a-f]{8}")
private val KINDS =
    mapOf(
        "topic" to EntryKind.TOPIC,
        "call" to EntryKind.CALL,
        "server_stream" to EntryKind.SERVER_STREAM,
        "client_stream" to EntryKind.OTHER_STREAM,
        "bidi_stream" to EntryKind.OTHER_STREAM,
    )

/** One topic, call or stream, as the file has it. */
internal class NumberedItem(
    val service: String,
    val fullName: String,
    val id: Int,
    val channel: Int,
    val word: String,
    val doc: String,
    val input: String,
    val output: String,
    val largest: Int,
    val deadlineMs: Int,
    val repeatable: Boolean,
    val fromDevice: Boolean,
) {
    val name: String = fullName.substringAfterLast('.')
    val kind: EntryKind = KINDS.getValue(word)
}

/** One service, as the file has it. */
internal class NumberedService(
    val fullName: String,
    val file: String,
    val doc: String,
    val items: List<NumberedItem>,
)

/** The .link.json of protoc-gen-link: the numbers of every service on one link, checked against each other. */
internal class LinkNumbers private constructor(
    private val root: JsonNode,
) {
    private val table = root.nodes("entries", MOST_ENTRIES, "entry")

    /** The services. */
    val services: List<NumberedService> = root.nodes("services", MOST_SERVICES, "service").map(::service)

    /** Every item of every service. */
    val items: List<NumberedItem> = services.flatMap { it.items }

    /** The digests of the prefixes of the table. */
    val digests: List<UInt>

    /** The digest of the message types. */
    val schema: UInt = root.node("schema_digest").number("u32", 0..UINT_MAX).toUInt()

    /** How many channels a link needs. */
    val channels: Int = root.number("channels_needed", 1..LAST_CHANNEL + 1).toInt()

    /** Whether a link needs streams. An older generator does not write the number, so the kinds count too. */
    val streams: Boolean = (root.has("stream_window_needed") && root.number("stream_window_needed", 0..LARGEST_WINDOW) > 0) || items.any { it.word.endsWith("stream") }

    init {
        if (items.isEmpty()) refuse("The .link.json has no topics and no calls.")
        items.groupBy { it.id }.values.firstOrNull { it.size > 1 }?.let { refuse("${it[0].name} and ${it[1].name} have the same number, ${it[0].id}.") }
        items.firstOrNull { it.channel >= channels }?.let { refuse("${it.name} is on channel ${it.channel}, but the file says that a link has $channels channels.") }
        val texts = root.texts("digests", MOST_ENTRIES + 1)
        if (texts.size != table.size + 1) refuse("The .link.json has ${table.size} entries and ${texts.size} digests. There must be one digest more than entries.")
        checkTable(texts)
        // The file writes a digest as its bytes on the wire, lowest first.
        digests = texts.map { it.chunked(2).reversed().joinToString("").toUInt(HEX) }
    }

    private fun service(node: JsonNode): NumberedService {
        val name = node.name("full_name")
        return NumberedService(name, node.sentence("file"), node.sentence("doc"), node.nodes("items", MOST_ITEMS, "item of $name, number").map { item(name, it) })
    }

    private fun item(
        service: String,
        node: JsonNode,
    ): NumberedItem {
        val fullName = node.name("full_name")
        if (fullName.substringBeforeLast('.') != service) refuse("$fullName is listed under $service, which is another service.")
        val word = node.name("kind")
        if (word !in KINDS) refuse("$fullName is a \"$word\", which this version of the app does not know.")
        val direction = node.name("direction")
        if (direction !in setOf("device_to_host", "host_to_device")) refuse("$fullName goes \"$direction\", which this version of the app does not know.")
        val (input, output) = node.node("input") to node.node("output")
        return NumberedItem(
            service = service,
            fullName = fullName,
            id = node.number("id", FIRST_ID..LAST_ID).toInt(),
            channel = node.number("channel", 0..LAST_CHANNEL).toInt(),
            word = word,
            doc = node.sentence("doc"),
            input = input.name("full_name"),
            output = output.name("full_name"),
            largest = listOf(input, output).maxOf { it.number("max_size", 0..LARGEST_MESSAGE) }.toInt(),
            deadlineMs = node.number("deadline_ms", 1..LONGEST_DEADLINE).toInt(),
            repeatable = node.flag("idempotent"),
            fromDevice = direction == "device_to_host",
        )
    }

    /** The table against the items, and each digest against the one before it (section 9.3 of the Link specification). */
    private fun checkTable(digests: List<String>) {
        val byId = items.associateBy { it.id }.toMutableMap()
        if (digests.first() != "00000000") refuse("The first digest of the .link.json is not zero.")
        table.forEachIndexed { at, entry ->
            val id = entry.number("id", FIRST_ID..LAST_ID).toInt()
            val name = entry.name("name")
            if (id != FIRST_ID.toInt() + at) refuse("$name has the number $id. The table must count from $FIRST_ID without a gap.")
            val item = byId.remove(id)
            if (item == null && !entry.flag("removed")) refuse("$name is in the table, but no service has it.")
            val same = item == null || listOf(item.fullName, item.word, item.input, item.output) == listOf("name", "kind", "input", "output").map(entry::name)
            if (!same) refuse("The number $id is ${item?.fullName} in the service and $name in the table, or their messages differ.")
            val expected = sha256(bytesOf(digests[at]) + bytesOf(entry.name("hash"))).copyOf(DIGEST_BYTES)
            if (digests[at + 1] != entry.name("digest") || !expected.contentEquals(bytesOf(digests[at + 1]))) refuse("The digest of $name does not follow from the names before it. The file was changed or cut.")
        }
        byId.values.firstOrNull()?.let { refuse("${it.fullName} is not in the table.") }
    }

    private fun bytesOf(digest: String): ByteArray {
        if (!HEX_DIGEST.matches(digest)) refuse("A digest of the .link.json is not eight hexadecimal digits.")
        return digest.chunked(2).map { it.toInt(HEX).toByte() }.toByteArray()
    }

    private fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

    /** Reads the file. */
    companion object {
        /** The numbers in [text]; a [ContractProblem] says what is wrong. */
        fun read(text: String): LinkNumbers = LinkNumbers(JsonNode.parse(text))
    }
}
