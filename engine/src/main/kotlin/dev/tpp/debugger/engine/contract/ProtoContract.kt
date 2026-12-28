package dev.tpp.debugger.engine.contract

import dev.tpp.link.core.LinkConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

private const val PROTOBUF_CODEC = 1
private const val STREAM_WINDOW = 4
private const val DIGEST_BYTES = 4
private const val HEX = 16

private fun JsonObject.text(key: String): String = getValue(key).jsonPrimitive.content

private fun JsonObject.number(key: String): Int = getValue(key).jsonPrimitive.int

/**
 * Makes a [Contract] from any service: the descriptor set of its .proto (with imports, and with source info for the
 * comments), and the contract file of protoc-gen-link, which holds the numbers on the wire.
 */
object ProtoContract {
    /** Reads [descriptors] and [numbers]; an exception says what is missing or does not fit. */
    fun read(
        descriptors: ByteArray,
        numbers: String,
    ): Contract {
        val files = ProtoFiles(descriptors)
        val shapes = ProtoRules(files)
        val root = Json.parseToJsonElement(numbers).jsonObject
        val service = root.getValue("services").jsonArray.first().jsonObject
        val items = service.getValue("items").jsonArray.map { it.jsonObject }
        val fullName = service.text("full_name")
        return Contract(
            id = fullName,
            title = fullName.substringAfterLast('.'),
            source = service.text("file").substringAfterLast('/'),
            about = service.text("doc"),
            entries = items.map { entry(it, files, shapes) },
            config = config(root, items),
        )
    }

    /** The starter service of the Link repository, acme.thermo.v1.Thermometer. */
    fun starter(): Contract {
        fun resource(name: String) = checkNotNull(ProtoContract::class.java.getResourceAsStream("/contracts/$name")) { "no $name" }
        val numbers = resource("thermo.link.json").use { it.readBytes().decodeToString() }
        return resource("thermo.binpb").use { read(it.readBytes(), numbers) }
    }

    private fun entry(
        item: JsonObject,
        files: ProtoFiles,
        rules: ProtoRules,
    ): Entry {
        fun shape(side: String) = ProtoShape(files.message(item.getValue(side).jsonObject.text("full_name")), files, rules)
        return Entry(
            id = item.number("id"),
            channel = item.number("channel"),
            name = item.text("full_name").substringAfterLast('.'),
            kind =
                when (item.text("kind")) {
                    "topic" -> EntryKind.TOPIC
                    "call" -> EntryKind.CALL
                    "server_stream" -> EntryKind.SERVER_STREAM
                    else -> EntryKind.OTHER_STREAM
                },
            doc = item.text("doc"),
            request = shape("input"),
            reply = shape("output"),
            deadlineMs = item.number("deadline_ms"),
            repeatable = item.getValue("idempotent").jsonPrimitive.boolean,
            fromDevice = item.text("direction") == "device_to_host",
        )
    }

    private fun config(
        root: JsonObject,
        items: List<JsonObject>,
    ): LinkConfig {
        val digests = root.getValue("digests").jsonArray.map { digest(it.jsonPrimitive.content) }
        val largest = items.flatMap { item -> listOf("input", "output").map { item.getValue(it).jsonObject.number("max_size") } }.max()
        val streams = root.number("stream_window_needed") > 0
        return LinkConfig(
            channels = maxOf(LinkConfig().channels, root.number("channels_needed")),
            maxMessage = maxOf(1, largest),
            namesCount = digests.size - 1,
            namesDigests = digests,
            schemaDigest = root.getValue("schema_digest").jsonObject.getValue("u32").jsonPrimitive.long.toUInt(),
            codecs = listOf(PROTOBUF_CODEC),
            streamWindow = if (streams) STREAM_WINDOW else 0,
        )
    }

    /** The file writes a digest as its bytes on the wire, lowest first. */
    private fun digest(hex: String): UInt = hex.chunked(2).take(DIGEST_BYTES).reversed().joinToString("").toUInt(HEX)
}
