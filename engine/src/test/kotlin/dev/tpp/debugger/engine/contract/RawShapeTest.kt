package dev.tpp.debugger.engine.contract

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class RawShapeTest {
    private val reading = RAW_THERMOMETER.topics.single().request
    private val interval = RAW_THERMOMETER.calls.single().request

    @Test
    fun aReadingIsHundredthsOfADegree() {
        assertEquals("21.50 °C", reading.decode(bytesIn("66 08 00 00")!!).says)
        assertEquals("-0.05 °C", reading.decode(bytesIn("FB FF FF FF")!!).says)
    }

    @Test
    fun aReadingOfAnotherSizeSaysSo() {
        assertEquals("3 bytes, but a Reading has 4", reading.decode(ByteArray(3)).says)
    }

    @Test
    fun anIntervalIsWrittenLowestByteFirst() {
        assertContentEquals(bytesIn("E8 03 00 00"), interval.encode(mapOf("ms" to "1000")))
        assertContentEquals(bytesIn("FF FF FF FF"), interval.encode(mapOf("ms" to "4294967295")))
        assertContentEquals(ByteArray(0), interval.encode(emptyMap()))
    }

    @Test
    fun aValueThatDoesNotFitIsRefusedBeforeItIsSent() {
        assertFailsWith<BadValue> { interval.encode(mapOf("ms" to "-1")) }
        assertFailsWith<BadValue> { interval.encode(mapOf("ms" to "1.5")) }
        assertFailsWith<BadValue> { interval.encode(mapOf("ms" to "soon")) }
    }

    @Test
    fun theRuleOfTheIntervalIsChecked() {
        val field = interval.fields.single()
        assertNotNull(field.check("0"))
        assertNull(field.check("1"))
        assertEquals("This field is required", field.check(" "))
        assertEquals("At least 1 ms. Required", field.allowed())
    }
}
