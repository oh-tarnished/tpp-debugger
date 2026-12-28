package dev.tpp.debugger.engine.contract

import dev.tpp.link.core.LinkConfig
import java.math.BigDecimal

private const val READING = 32
private const val INTERVAL = 33
private const val DEADLINE_MS = 5000
private const val DIGEST = 0x7E31u

/** The name that the board of the raw thermometer advertises. */
const val RAW_THERMOMETER_NAME: String = "tpp-thermometer"

private val reading =
    Field(
        path = "centi_c",
        type = FieldType.NUMBER,
        unit = "°C",
        decimals = 2,
        meaning = "The temperature, in hundredths of a degree.",
    )

// The device refuses 0 and has no upper limit; it starts with 1000 (device.hpp of the thermometer example).
private val interval =
    Field(
        path = "ms",
        type = FieldType.NUMBER,
        unit = "ms",
        meaning = "The time between two readings.",
        rules = Rules(required = true, min = Bound(BigDecimal.ONE)),
        start = "1000",
    )

/**
 * The thermometer example of the ESP32-S3 (contract.hpp of runtime-cpp, Contract.kt of runtime-kotlin), written by hand:
 * its payloads are four plain bytes, so there is no .proto to read. The board itself names nothing.
 */
val RAW_THERMOMETER: Contract =
    Contract(
        id = "raw-thermometer",
        title = "Thermometer",
        source = "Thermometer example, 4-byte messages",
        about = "One live reading and one call that sets how often it comes.",
        entries =
            listOf(
                Entry(
                    id = READING,
                    channel = 1,
                    name = "Reading",
                    kind = EntryKind.TOPIC,
                    doc = "The device publishes its temperature.",
                    request = RawShape("Reading", reading, signed = true),
                    reply = EmptyShape,
                    deadlineMs = 0,
                    repeatable = false,
                    fromDevice = true,
                ),
                Entry(
                    id = INTERVAL,
                    channel = 2,
                    name = "SetInterval",
                    kind = EntryKind.CALL,
                    doc = "Sets how often the device publishes a reading.",
                    request = RawShape("Interval", interval, signed = false),
                    reply = RawShape("Interval", interval.copy(meaning = "The interval the device now uses."), signed = false),
                    deadlineMs = DEADLINE_MS,
                    repeatable = true,
                    fromDevice = false,
                ),
            ),
        config =
            LinkConfig(
                namesCount = 2,
                namesDigests = listOf(0u, 0u, DIGEST),
                codecs = listOf(0),
                streamWindow = 0,
            ),
    )

/** A message with no fields. */
object EmptyShape : Shape {
    override val name: String = "Nothing"
    override val fields: List<Field> = emptyList()

    override fun decode(bytes: ByteArray): Decoded =
        Decoded(emptyList(), if (bytes.isEmpty()) null else "${bytes.size} bytes, but nothing was expected")

    override fun encode(values: Map<String, String>): ByteArray = ByteArray(0)
}
