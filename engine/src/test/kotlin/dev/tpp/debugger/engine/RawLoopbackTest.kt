package dev.tpp.debugger.engine

import dev.tpp.debugger.engine.contract.RAW_THERMOMETER
import dev.tpp.debugger.engine.health.Health
import dev.tpp.debugger.engine.log.EventKind
import dev.tpp.debugger.engine.log.SILENCE
import dev.tpp.debugger.engine.log.Tone
import dev.tpp.debugger.engine.session.DebugSession
import dev.tpp.debugger.engine.session.Outcome
import dev.tpp.debugger.engine.session.Status
import dev.tpp.debugger.engine.tests.BreakIt
import dev.tpp.debugger.engine.tests.TestRunner
import dev.tpp.debugger.engine.tests.TestState
import dev.tpp.debugger.engine.tests.Trouble
import dev.tpp.debugger.engine.wire.Way
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The engine against a real Link peer over UDP, with the contract of the ESP32-S3 thermometer. */
class RawLoopbackTest {
    private val call = RAW_THERMOMETER.calls.single()

    @Test
    fun readingsAreLoggedWithTheirBytesAndFields() =
        withDevice(RAW_THERMOMETER, ::rawDevice) { session, _ ->
            eventually("three readings") { session.log.snapshot().count { it.kind == EventKind.MESSAGE } >= 3 }
            val reading = session.log.snapshot().first { it.kind == EventKind.MESSAGE }
            assertEquals("Reading", reading.name)
            assertEquals("21.50 °C", reading.says)
            assertEquals(Way.RECEIVED, reading.way)
            assertContentEquals(byteArrayOf(0x66, 0x08, 0, 0), reading.payload)
            assertEquals(0 to 4, reading.decoded!!.fields.single().let { it.start to it.end })
            assertEquals(2, session.log.snapshot().count { it.name == "HELLO" && it.kind == EventKind.SESSION }.coerceAtMost(2))
            assertEquals(1, session.tracker.counts.value.sessions)
            assertTrue((session.status.value as Status.Open).sameContract)
        }

    @Test
    fun aCallIsAnsweredAndAWrongOneIsRefusedByTheDevice() =
        withDevice(RAW_THERMOMETER, ::rawDevice) { session, device ->
            val good = session.call(call, call.request.encode(mapOf("ms" to "500")))
            assertEquals(Outcome.ANSWERED, good.outcome)
            assertEquals("500 ms", good.words)
            assertEquals(500L, device.intervalMs)
            val bad = session.call(call, call.request.encode(mapOf("ms" to "0")))
            assertEquals(Outcome.REFUSED, bad.outcome)
            assertEquals(500L, device.intervalMs)
            val refused = session.log.snapshot().last { it.name == "SetInterval" && it.way == Way.RECEIVED }
            assertEquals(Tone.BAD, refused.tone)
            assertEquals(1, session.tracker.counts.value.refused)
            val health = Health.of(session.log.snapshot(), session.tracker.counts.value, session.status.value, session.elapsedMs())
            assertEquals("SetInterval was refused", health.title)
            assertEquals(refused.id, health.problem)
        }

    @Test
    fun silenceIsNoticedAndItsEndToo() =
        withDevice(RAW_THERMOMETER, ::rawDevice) { session, device ->
            eventually("readings") { session.log.snapshot().count { it.kind == EventKind.MESSAGE } >= 5 }
            device.publishes = false
            eventually("silence") { session.log.snapshot().any { it.name == SILENCE } }
            val health = Health.of(session.log.snapshot(), session.tracker.counts.value, session.status.value, session.elapsedMs())
            assertEquals("It went silent", health.title)
            device.publishes = true
            eventually("the end of the silence") { session.log.snapshot().any { it.name == SILENCE && it.says.endsWith("it came back") } }
        }

    @Test
    fun theGeneratedTestsPassAndLeaveTheIntervalAsItWas() =
        withDevice(RAW_THERMOMETER, ::rawDevice) { session, device ->
            session.call(call, call.request.encode(mapOf("ms" to "150")))
            val runner = TestRunner(session)
            runner.run()
            val lines = runner.lines.value
            assertEquals(6, lines.size, lines.toString())
            assertTrue(lines.all { it.state == TestState.PASSED }, lines.toString())
            assertTrue(lines.any { it.title == "SetInterval refuses 0 ms" })
            assertEquals(150L, device.intervalMs)
            val health = Health.of(session.log.snapshot(), session.tracker.counts.value, session.status.value, session.elapsedMs())
            assertEquals("No problems found", health.title, health.why)
        }

    @Test
    fun aStoppedTestSetsTheIntervalBack() =
        limitTestInterrupted { _, run ->
            run.cancel()
        }

    @Test
    fun aLostLinkDoesNotKeepTheIntervalOfTheTest() =
        limitTestInterrupted { session, run ->
            session.faults.cut = true
            run.cancel()
        }

    /** Calls [interrupt] at the worst moment: the device has taken 1 ms and has not answered yet. */
    private fun limitTestInterrupted(interrupt: (DebugSession, Job) -> Unit) =
        withDevice(RAW_THERMOMETER, ::rawDevice) { session, device ->
            session.call(call, call.request.encode(mapOf("ms" to "150")))
            coroutineScope {
                val taken = CompletableDeferred<Unit>()
                val run = launch(Dispatchers.Default, CoroutineStart.LAZY) { TestRunner(session).run() }
                device.onInterval = { ms ->
                    if (ms == 1L && !taken.isCompleted) {
                        interrupt(session, run)
                        taken.complete(Unit)
                    }
                }
                run.start()
                taken.await()
                delay(500)
                session.faults.cut = false
                run.join()
            }
            assertEquals(150L, device.intervalMs)
        }

    @Test
    fun everyTroubleIsRealAndEndsWell() =
        withDevice(RAW_THERMOMETER, ::rawDevice) { session, device ->
            val breaker = BreakIt(session)
            for (trouble in Trouble.entries) {
                val result = breaker.cause(trouble)
                assertTrue(result.well, "$trouble: ${result.words}")
            }
            assertEquals(1, session.tracker.counts.value.reconnects)
            assertTrue(session.tracker.counts.value.again >= 1)
            assertEquals(1, device.served.get(), "the second copy reached the handler")
        }

    /**
     * Link doubles its waiting time after each loss, and an answer waits for the one before it, so a call under loss can
     * run out of its time. What must hold: packets go again, nothing is taken for a refusal, and calls work after it.
     */
    @Test
    fun lostPacketsAreSentAgainAndCallsWorkAfterwards() =
        withDevice(RAW_THERMOMETER, ::rawDevice) { session, _ ->
            session.faults.losePercent = 20
            val during = List(8) { session.call(call, call.request.encode(mapOf("ms" to "${100 + it}"))) }
            session.faults.losePercent = 0
            assertTrue(during.none { it.outcome == Outcome.REFUSED }, during.joinToString { it.words })
            val counts = session.tracker.counts.value
            assertTrue(counts.dropped > 0, "nothing was dropped: $counts")
            assertTrue(counts.again > 0, "nothing went again: $counts")
            assertTrue(session.awaitOpen(20_000), "the session did not open again")
            val after = session.call(call, call.request.encode(mapOf("ms" to "120")))
            assertEquals(Outcome.ANSWERED, after.outcome, after.words)
            assertNotNull(session.tracker.lastAccepted(call.id))
        }

    @Test
    fun aCallWithNoAnswerIsAProblem() =
        withDevice(RAW_THERMOMETER, ::rawDevice) { session, _ ->
            session.faults.losePercent = 100
            val result = session.call(call, call.request.encode(mapOf("ms" to "100")))
            assertEquals(Outcome.FAILED, result.outcome)
            assertTrue(session.log.snapshot().any { it.name == "SetInterval" && it.kind == EventKind.PROBLEM })
        }
}
