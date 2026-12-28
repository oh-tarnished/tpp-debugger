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

/** The name that the build light advertises. */
const val LIGHT_NAME: String = "Build light"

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
    /**
     * Reads [descriptors] and [numbers]; an exception says what is missing or does not fit. The service is the first
     * one of the file; the link settings are those of all its services, because they share one link. [starts] has values
     * that a form starts with, by the path of the field.
     */
    fun read(
        descriptors: ByteArray,
        numbers: String,
        starts: Map<String, String> = emptyMap(),
    ): Contract {
        val files = ProtoFiles(descriptors)
        val shapes = ProtoRules(files)
        val root = Json.parseToJsonElement(numbers).jsonObject
        val services = root.getValue("services").jsonArray.map { it.jsonObject }
        val service = services.first()

        fun itemsOf(of: JsonObject) = of.getValue("items").jsonArray.map { it.jsonObject }
        val fullName = service.text("full_name")
        return Contract(
            id = fullName,
            title = fullName.substringAfterLast('.'),
            source = service.text("file").substringAfterLast('/'),
            about = service.text("doc"),
            entries = itemsOf(service).map { entry(it, files, shapes, starts) },
            config = config(root, services.flatMap(::itemsOf)),
        )
    }

    /** The starter service of the Link repository, acme.thermo.v1.Thermometer. */
    fun starter(): Contract = builtIn("thermo")

    /** The build light of the firmware repository, buildlight.v1.BuildLight. */
    fun light(): Contract = builtIn("buildlight", mapOf("name" to "light"))

    private fun builtIn(
        name: String,
        starts: Map<String, String> = emptyMap(),
    ): Contract {
        fun resource(file: String) =
            checkNotNull(ProtoContract::class.java.getResourceAsStream("/contracts/$file")) { "no $file" }.use { it.readBytes() }
        return read(resource("$name.binpb"), resource("$name.link.json").decodeToString(), starts)
    }

    private fun entry(
        item: JsonObject,
        files: ProtoFiles,
        rules: ProtoRules,
        starts: Map<String, String>,
    ): Entry {
        fun shape(side: String) = ProtoShape(files.message(item.getValue(side).jsonObject.text("full_name")), files, rules, starts)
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
