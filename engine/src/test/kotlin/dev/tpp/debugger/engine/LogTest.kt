package dev.tpp.debugger.engine

import dev.tpp.debugger.engine.log.EventKind
import dev.tpp.debugger.engine.log.EventLog
import dev.tpp.debugger.engine.log.LogEvent
import dev.tpp.debugger.engine.log.SilenceWatch
import dev.tpp.debugger.engine.session.hostAndPort
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LogTest {
    private fun EventLog.put(says: String) = add { LogEvent(it, 0, null, EventKind.MESSAGE, "Reading", says) }

    @Test
    fun theLogForgetsTheOldestAndStillFindsTheRest() {
        val log = EventLog(capacity = 3)
        val ids = List(5) { log.put("n$it") }
        assertEquals(listOf("n2", "n3", "n4"), log.snapshot().map { it.says })
        assertEquals(2, log.forgotten)
        log.change(ids[3]) { it.retold(says = "changed") }
        log.change(ids[0]) { it.retold(says = "gone") }
        assertEquals("changed", log.find(ids[3])!!.says)
        assertNull(log.find(ids[0]))
    }

    @Test
    fun aSearchLooksAtNamesAndWords() {
        val event = LogEvent(1, 0, null, EventKind.MESSAGE, "Reading", "21.50 °C")
        assertTrue(event.matches("read"))
        assertTrue(event.matches(" 21.5"))
        assertTrue(!event.matches("interval"))
    }

    @Test
    fun silenceNeedsARhythmFirst() {
        val watch = SilenceWatch()
        watch.arrived(0)
        assertNull(watch.silentFor(60_000))
        watch.arrived(1000)
        watch.arrived(2000)
        assertNull(watch.silentFor(4900))
        assertNotNull(watch.silentFor(5100))
        assertEquals(14_000, watch.arrived(16_000))
        assertNull(watch.silentFor(17_000))
    }

    @Test
    fun anAddressNeedsAHostAndAPort() {
        assertEquals("192.168.4.1" to 4000, hostAndPort("192.168.4.1:4000"))
        assertEquals("::1" to 4000, hostAndPort("[::1]:4000"))
        for (wrong in listOf("", "host", "host:", ":80", "host:0", "host:70000", "a b:80")) assertNull(hostAndPort(wrong), wrong)
    }
}
