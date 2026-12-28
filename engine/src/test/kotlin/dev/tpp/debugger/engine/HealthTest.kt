package dev.tpp.debugger.engine

import dev.tpp.debugger.engine.contract.RAW_THERMOMETER
import dev.tpp.debugger.engine.health.Health
import dev.tpp.debugger.engine.log.Counts
import dev.tpp.debugger.engine.log.EventKind
import dev.tpp.debugger.engine.log.Fact
import dev.tpp.debugger.engine.log.LogEvent
import dev.tpp.debugger.engine.log.Tone
import dev.tpp.debugger.engine.log.recordingOf
import dev.tpp.debugger.engine.session.ConnectProblem
import dev.tpp.debugger.engine.session.ProblemKind
import dev.tpp.debugger.engine.session.Status
import dev.tpp.debugger.engine.wire.Way
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HealthTest {
    private val open = Status.Open(0, sameContract = true)
    private val some = Counts(received = 5, sent = 1, sessions = 1)

    private fun refused(
        at: Long,
        onPurpose: Boolean,
    ) = LogEvent(1, at, Way.RECEIVED, EventKind.CALL, "SetInterval", "Refused: the value is not allowed", Tone.BAD, onPurpose = onPurpose)

    @Test
    fun aProblemOnPurposeIsNoProblemOfTheDevice() {
        assertEquals("SetInterval was refused", Health.of(listOf(refused(1000, false)), some, open, 2000).title)
        val health = Health.of(listOf(refused(1000, true)), some, open, 2000)
        assertEquals("No problems found", health.title)
        assertTrue(health.bars.none { it.bad })
    }

    @Test
    fun anOldProblemIsForgottenByTheVerdict() {
        assertNull(Health.of(listOf(refused(1000, false)), some, open, 200_000).problem)
    }

    @Test
    fun theVerdictNamesAnOldPairingAndADeviceThatIsAway() {
        val problem = ConnectProblem("x", ProblemKind.OLD_PAIRING, 133)
        assertEquals("The device has forgotten this phone", Health.of(emptyList(), some, Status.Failed(problem), 0).title)
        assertEquals("Connecting", Health.of(emptyList(), Counts(), Status.Connecting(0, false), 1000).title)
        assertEquals("Nobody answers", Health.of(emptyList(), Counts(), Status.Connecting(0, false), 20_000).title)
        assertEquals("The connection is gone", Health.of(emptyList(), some, Status.Connecting(0, true), 1000).title)
        assertEquals("The contracts differ", Health.of(emptyList(), some, Status.Open(0, sameContract = false), 0).title)
    }

    @Test
    fun theBarsCountWhatArrivedInTheLastMinute() {
        val topic = RAW_THERMOMETER.topics.single()
        val events = listOf(1000L, 61_000L, 61_500L).map { LogEvent(it, it, Way.RECEIVED, EventKind.MESSAGE, topic.name, "") }
        val bars = Health.of(events, some, open, 62_000).bars
        assertEquals(24, bars.size)
        assertEquals(2, bars.sumOf { it.messages })
        assertEquals(2, bars.last().messages)
    }

    @Test
    fun aRecordingIsOneJsonObjectInEachLine() {
        val topic = RAW_THERMOMETER.topics.single()
        val bytes = byteArrayOf(0x66, 8, 0, 0)
        val event =
            LogEvent(7, 1500, Way.RECEIVED, EventKind.MESSAGE, topic.name, "21.50 °C", payload = bytes, decoded = topic.request.decode(bytes), facts = listOf(Fact("Over", "UDP")))
        val lines = recordingOf("board", "UDP", "example", some, listOf(event)).trim().lines().map { Json.parseToJsonElement(it).jsonObject }
        assertEquals(2, lines.size)
        assertEquals("5", lines[0].getValue("received").jsonPrimitive.content)
        assertEquals("66 08 00 00", lines[1].getValue("bytes").jsonPrimitive.content)
        assertEquals("21.50 °C", lines[1].getValue("fields").jsonArray.single().jsonObject.getValue("value").jsonPrimitive.content)
    }
}
