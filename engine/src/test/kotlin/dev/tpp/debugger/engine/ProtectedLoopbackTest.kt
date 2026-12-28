package dev.tpp.debugger.engine

import dev.tpp.debugger.engine.contract.RAW_THERMOMETER
import dev.tpp.debugger.engine.log.EventKind
import dev.tpp.debugger.engine.log.recordingOf
import dev.tpp.debugger.engine.session.LinkKey
import dev.tpp.debugger.engine.session.Outcome
import dev.tpp.debugger.engine.session.Status
import dev.tpp.debugger.engine.tests.BreakIt
import dev.tpp.debugger.engine.tests.TestRunner
import dev.tpp.debugger.engine.tests.TestState
import dev.tpp.debugger.engine.tests.Trouble
import dev.tpp.debugger.engine.wire.Way
import dev.tpp.link.adapters.jca.JcaLinkCrypto
import dev.tpp.link.core.KeyLookup
import dev.tpp.link.core.LinkConfig
import dev.tpp.link.core.SecurityConfig
import kotlinx.coroutines.delay
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A protected link to a real Link peer over UDP on 127.0.0.1. The keys are made for each run. */
class ProtectedLoopbackTest {
    private val secret = Random.nextBytes(LinkKey.BYTES)

    private fun device(
        secret: ByteArray = this.secret,
        id: Int = 7,
    ): LinkConfig =
        RAW_THERMOMETER.config.copy(security = SecurityConfig(JcaLinkCrypto.create(), id, KeyLookup { if (it == id) secret.copyOf() else null }))

    private fun refused(
        config: LinkConfig,
        key: LinkKey?,
        says: String,
    ) = withDevice(RAW_THERMOMETER, ::rawDevice, config, mustOpen = false, key = key) { session, _ ->
        eventually("a refusal") { session.status.value is Status.Refused }
        delay(1000)
        val status = assertIs<Status.Refused>(session.status.value)
        assertTrue(says in status.why, status.why)
        assertEquals(1, session.log.snapshot().count { it.name == "Protection" })
        assertEquals(0, session.tracker.counts.value.sessions)
        val call = RAW_THERMOMETER.calls.single()
        assertEquals(Outcome.FAILED, session.call(call, call.request.encode(mapOf("ms" to "500"))).outcome)
    }

    @Test
    fun theSameKeyOpensAndTheTrafficCanBeRead() =
        withDevice(RAW_THERMOMETER, ::rawDevice, device(), key = LinkKey(7, secret)) { session, _ ->
            val call = RAW_THERMOMETER.calls.single()
            assertEquals(Outcome.ANSWERED, session.call(call, call.request.encode(mapOf("ms" to "500"))).outcome)
            eventually("readings") { session.tracker.counts.value.received > 3 }
            val events = session.log.snapshot()
            assertTrue(events.any { it.name == "Session" && it.says == "The session is open and protected" })
            assertNotNull(events.first { it.kind == EventKind.MESSAGE && it.way == Way.RECEIVED }.decoded)
            assertEquals("500 ms", events.first { it.kind == EventKind.CALL && it.way == Way.SENT }.says)
            assertTrue(events.any { it.kind == EventKind.CALL && it.way == Way.RECEIVED && it.says.startsWith("OK") })
            assertTrue(events.none { it.kind == EventKind.PROBLEM }, "${events.filter { it.kind == EventKind.PROBLEM }.map { it.says }}")
            assertFalse(recordingOf("a", "b", "c", session.tracker.counts.value, events, protected = true).contains(secret.toHexString()))
        }

    @Test
    fun theTestsAndTheTroublesWorkUnderTheSeal() =
        withDevice(RAW_THERMOMETER, ::rawDevice, device(), key = LinkKey(7, secret)) { session, _ ->
            val runner = TestRunner(session)
            runner.run()
            assertTrue(runner.lines.value.all { it.state == TestState.PASSED }, "${runner.lines.value.map { it.title to it.note }}")
            for (trouble in Trouble.entries) BreakIt(session).cause(trouble).let { assertTrue(it.well, "$trouble: ${it.words}") }
        }

    @Test
    fun anotherKeyIsRefused() = refused(device(Random.nextBytes(LinkKey.BYTES)), LinkKey(7, secret), "not the same")

    @Test
    fun anotherNumberIsRefused() = refused(device(id = 8), LinkKey(7, secret), "no key with the number")

    @Test
    fun aDeviceWithoutProtectionIsNotTrusted() = refused(RAW_THERMOMETER.config, LinkKey(7, secret), "does not protect")

    @Test
    fun aPhoneWithoutAKeyIsToldToAddOne() = refused(device(), null, "wants a protected link")

    @Test
    fun aKeyIsReadAndNeverWritten() {
        val hex = secret.toHexString()
        assertTrue(secret.contentEquals(LinkKey.fromHex(hex.uppercase().chunked(8).joinToString(" "))))
        assertTrue(secret.contentEquals(LinkKey.fromFile("$hex\n".toByteArray())))
        assertTrue(secret.contentEquals(LinkKey.fromFile(secret)))
        assertNull(LinkKey.fromHex(hex.dropLast(1)))
        assertNull(LinkKey.fromHex("g" + hex.drop(1)))
        assertNull(LinkKey.fromFile(ByteArray(31)))
        assertTrue(LinkKey.isBlank(ByteArray(LinkKey.BYTES)))
        val key = LinkKey(7, secret)
        assertEquals("LinkKey(id=7)", key.toString())
        key.wipe()
        key.read { assertTrue(it.all { byte -> byte == 0.toByte() }) }
        assertFalse(LinkKey.isBlank(secret), "the caller's bytes are not touched")
    }
}
