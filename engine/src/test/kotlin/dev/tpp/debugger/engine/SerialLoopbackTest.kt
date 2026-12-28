package dev.tpp.debugger.engine

import dev.tpp.debugger.engine.contract.RAW_THERMOMETER
import dev.tpp.debugger.engine.health.Health
import dev.tpp.debugger.engine.log.EventKind
import dev.tpp.debugger.engine.serial.CdcPort
import dev.tpp.debugger.engine.serial.SerialConnector
import dev.tpp.debugger.engine.serial.SerialTransport
import dev.tpp.debugger.engine.session.Carrier
import dev.tpp.debugger.engine.session.DebugSession
import dev.tpp.debugger.engine.session.LinkKey
import dev.tpp.debugger.engine.session.ProblemKind
import dev.tpp.debugger.engine.session.Status
import dev.tpp.debugger.engine.session.Target
import dev.tpp.debugger.engine.tests.BreakIt
import dev.tpp.debugger.engine.tests.TestRunner
import dev.tpp.debugger.engine.tests.TestState
import dev.tpp.debugger.engine.tests.Trouble
import dev.tpp.link.Ownership
import dev.tpp.link.adapters.jca.JcaLinkCrypto
import dev.tpp.link.core.KeyLookup
import dev.tpp.link.core.SecurityConfig
import dev.tpp.link.startLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The engine with a board on a cable that is not there: real Link on both ends, and bytes that arrive in any pieces. */
class SerialLoopbackTest {
    private fun onCable(
        secret: ByteArray? = null,
        before: (FakeCable) -> Unit = {},
        test: suspend (DebugSession, FakeCable) -> Unit,
    ) = runBlocking {
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        val cable = FakeCable()
        before(cable)
        val security = secret?.let { SecurityConfig(JcaLinkCrypto.create(), 3, KeyLookup { id -> if (id == 3) it.copyOf() else null }) }
        rawDevice(Device(startLink(scope, RAW_THERMOMETER.config.copy(security = security), SerialTransport(cable.board, scope), Ownership.OWNED)), scope)
        val target = Target("usb", "board", Carrier.USB)
        val session = DebugSession(target, RAW_THERMOMETER, SerialConnector { CdcPort(cable.phone) }, scope, { System.nanoTime() / 1_000_000 }, key = secret?.let { LinkKey(3, it.copyOf()) })
        try {
            withTimeout(90_000) {
                session.start()
                assertTrue(session.awaitOpen(20_000), "the session did not open: ${session.status.value}")
                test(session, cable)
            }
        } finally {
            session.close()
            scope.cancel()
        }
        eventually("the port is free") { cable.released }
    }

    private fun DebugSession.readings() = log.snapshot().count { it.entry == contract.topics.single().id && it.payload != null }

    private fun DebugSession.unreadable() = log.snapshot().count { it.kind == EventKind.PROBLEM && it.name == "Unreadable" }

    @Test
    fun readingsAndTestsWorkOverTheCable() =
        onCable { session, cable ->
            eventually("readings") { session.readings() > 5 }
            val runner = TestRunner(session)
            runner.run()
            assertTrue(runner.lines.value.all { it.state == TestState.PASSED }, runner.lines.value.joinToString("\n"))
            assertEquals(0, session.unreadable())
            val speed = listOf(0x00, 0xC2, 0x01, 0x00, 0, 0, 8).map { it.toByte() }
            assertEquals(listOf(Triple(0x20, 0, speed), Triple(0x22, 3, emptyList())), cable.requests)
        }

    @Test
    fun textAndNoiseOnTheLineAreShownAndDoNotStopIt() =
        onCable(before = { it.prints("ESP-ROM:esp32s3-20210327\r\nrst:0x1 (POWERON)\r\n") }) { session, cable ->
            eventually("the text is shown") { session.unreadable() > 0 }
            cable.prints("I (512) main: hello\r\n".repeat(300))
            cable.noise = 0.002
            val before = session.readings()
            eventually("more readings", 40_000) { session.readings() > before + 20 }
            cable.noise = 0.0
            eventually("open") { session.status.value is Status.Open }
        }

    @Test
    fun oneFrameCanBeLostOrSentTwice() =
        onCable { session, _ ->
            session.faults.losePercent = 20
            val before = session.readings()
            eventually("readings in spite of the loss", 40_000) { session.readings() > before + 20 }
            session.faults.losePercent = 0
            assertTrue(session.tracker.counts.value.again > 0)
            val twice = BreakIt(session).cause(Trouble.TWICE)
            assertTrue(twice.well, twice.words)
            assertEquals(0, session.unreadable())
        }

    @Test
    fun aProtectedLinkIsReadToo() =
        onCable(secret = Random.nextBytes(LinkKey.BYTES)) { session, _ ->
            eventually("readings") { session.readings() > 5 }
            assertEquals(0, session.unreadable())
        }

    @Test
    fun aPulledCableEndsTheSession() =
        onCable { session, cable ->
            cable.plugged = false
            eventually("the end") { session.status.value is Status.Failed }
            assertEquals(ProblemKind.CABLE, assertIs<Status.Failed>(session.status.value).problem.kind)
            val health = Health.of(session.log.snapshot(), session.tracker.counts.value, session.status.value, session.elapsedMs())
            assertEquals("The board is gone", health.title)
        }
}
