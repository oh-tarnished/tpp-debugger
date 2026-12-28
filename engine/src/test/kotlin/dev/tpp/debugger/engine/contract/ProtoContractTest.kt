package dev.tpp.debugger.engine.contract

import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProtoContractTest {
    private val contract = ProtoContract.starter()
    private val publish = contract.topics.single().request
    private val configure = contract.calls.first { it.name == "ConfigureReporting" }
    private val replay = contract.calls.first { it.name == "ReplayReadings" }

    @Test
    fun theNumbersAreTheOnesOfTheGeneratedTable() {
        assertEquals(listOf(33, 32, 34), contract.entries.map { it.id })
        assertEquals(listOf(0u, 0xdff62635u, 0x6114f203u, 0xf96d1da9u), contract.config.namesDigests)
        assertEquals(0x2dd3c53du, contract.config.schemaDigest)
        assertEquals(30, contract.config.maxMessage)
        assertEquals(3, contract.config.namesCount)
    }

    @Test
    fun theRulesComeFromTheOptions() {
        val interval = configure.request.fields.single()
        assertEquals(FieldType.DURATION, interval.type)
        assertEquals(0, BigDecimal("0.1").compareTo(interval.rules.min!!.value))
        assertEquals("From 0.1 to 60 s. Required", interval.allowed())
        val count = replay.request.fields.single()
        assertEquals("From 1 to 60. Required", count.allowed())
        val celsius = publish.fields.first()
        assertEquals("From -50 to 150 °C. Required", celsius.allowed())
        assertTrue(celsius.meaning.startsWith("Temperature in hundredths"), celsius.meaning)
        assertTrue(configure.repeatable)
    }

    @Test
    fun everyFieldKnowsItsBytes() {
        // reading { centi_celsius: 2150 (zigzag 4300), uptime { seconds: 1 } }
        val read = publish.decode(bytesIn("0A 07 08 CC 21 12 02 08 01")!!)
        assertNull(read.problem)
        val places = read.fields.associate { it.name to (it.start to it.end) }
        assertEquals(mapOf("reading" to (0 to 2), "reading.centi_celsius" to (2 to 5), "reading.uptime" to (5 to 9)), places)
        assertEquals("21.50 °C", read.says)
        assertEquals("1 s", read.fields.last().value)
    }

    @Test
    fun whatIsNotSentIsShownAndWhatIsUnknownToo() {
        val empty = configure.request.decode(ByteArray(0))
        assertEquals("Not sent", empty.fields.single().value)
        val strange = replay.request.decode(bytesIn("08 05 78 01")!!)
        assertEquals("5", strange.says)
        assertTrue(strange.fields.any { it.name == "field 15" })
    }

    @Test
    fun aBrokenPayloadSaysSoAndNeverThrows() {
        assertNotNull(publish.decode(bytesIn("0A 09 08")!!).problem)
        val all = bytesIn("0A 07 08 CC 21 12 02 08 01")!!
        for (size in all.indices) publish.decode(all.copyOf(size))
        for (byte in 0..255) publish.decode(byteArrayOf(byte.toByte(), 1, 2))
    }

    @Test
    fun aFormBecomesTheBytesOfProtobuf() {
        assertContentEquals(bytesIn("0A 02 08 01"), configure.request.encode(mapOf("interval" to "1")))
        assertContentEquals(bytesIn("0A 05 10 80 C2 D7 2F"), configure.request.encode(mapOf("interval" to "0.1")))
        assertContentEquals(bytesIn("08 3C"), replay.request.encode(mapOf("count" to "60")))
        val reading = publish.encode(mapOf("reading.centi_celsius" to "21.5", "reading.uptime" to "1"))
        assertContentEquals(bytesIn("0A 07 08 CC 21 12 02 08 01"), reading)
    }
}
