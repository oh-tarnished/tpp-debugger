package dev.tpp.debugger.engine

import dev.tpp.debugger.engine.contract.ProtoContract
import dev.tpp.debugger.engine.log.EventKind
import dev.tpp.debugger.engine.session.Outcome
import dev.tpp.debugger.engine.tests.TestRunner
import dev.tpp.debugger.engine.tests.TestState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The engine against a real Link peer over UDP, with the contract that is read from thermo.proto. */
class ProtoLoopbackTest {
    private val contract = ProtoContract.starter()

    @Test
    fun readingsCallsAndStreamsAreReadWithTheContract() =
        withDevice(contract, { device, scope -> protoDevice(device, contract, scope) }) { session, _ ->
            eventually("a reading") { session.log.snapshot().any { it.name == "PublishReading" } }
            val reading = session.log.snapshot().first { it.name == "PublishReading" }
            assertEquals("21.50 °C", reading.says)
            assertEquals("1.5 s", reading.decoded!!.fields.last().value)
            val replay = contract.calls.first { it.name == "ReplayReadings" }
            val result = session.call(replay, replay.request.encode(mapOf("count" to "5")))
            assertEquals(Outcome.ANSWERED, result.outcome, result.words)
            assertEquals(5, result.answers.size)
            assertTrue(session.log.snapshot().any { it.kind == EventKind.CALL && it.says == "Finished, 5 answers" })
        }

    @Test
    fun theGeneratedTestsPass() =
        withDevice(contract, { device, scope -> protoDevice(device, contract, scope) }) { session, _ ->
            val runner = TestRunner(session)
            runner.run()
            val lines = runner.lines.value
            assertTrue(lines.all { it.state == TestState.PASSED }, lines.joinToString("\n"))
            val titles = lines.map { it.title }
            assertTrue("ConfigureReporting refuses 0.09 s" in titles, titles.toString())
            assertTrue("ConfigureReporting takes 60 s" in titles)
            assertTrue("ReplayReadings refuses 61" in titles)
        }

    @Test
    fun aDeviceThatBendsARuleFailsThatTestOnly() =
        withDevice(contract, { device, scope -> protoDevice(device, contract, scope, clamps = true) }) { session, _ ->
            val runner = TestRunner(session)
            runner.run()
            val failed = runner.lines.value.filter { it.state != TestState.PASSED }
            assertEquals(listOf("ConfigureReporting refuses 0.09 s"), failed.map { it.title }, failed.toString())
            assertTrue(failed.single().note.startsWith("Not refused. It answered: 0.1 s. Set back to "), failed.single().note)
        }
}
