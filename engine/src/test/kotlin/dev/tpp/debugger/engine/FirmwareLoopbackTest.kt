package dev.tpp.debugger.engine

import dev.tpp.debugger.engine.contract.ProtoContract
import dev.tpp.debugger.engine.firmware.Firmware
import dev.tpp.debugger.engine.firmware.FirmwareRelease
import dev.tpp.debugger.engine.firmware.Stage
import dev.tpp.debugger.engine.session.Carrier
import dev.tpp.debugger.engine.session.DebugSession
import dev.tpp.debugger.engine.session.Target
import dev.tpp.debugger.engine.session.UdpConnector
import dev.tpp.debugger.engine.tests.TestRunner
import dev.tpp.debugger.engine.tests.TestState
import dev.tpp.updates.PretendBoard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val NEW = "1.1.0.2"

/** Firmware updates against a pretend board over UDP: the scripted device of runtime-kotlin, whose power can be cut. */
class FirmwareLoopbackTest {
    private val image = PretendBoard.image(60_000)
    private val release = FirmwareRelease.read(image, PretendBoard.manifestFor(image))
    private val ports = freePorts()
    private val phone = ports.first
    private val port = ports.second
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private fun connect() = DebugSession(Target("127.0.0.1:$port", "board", Carrier.UDP, localPort = phone), ProtoContract.updates(), UdpConnector, scope, { System.nanoTime() / 1_000_000 }).also { it.start() }

    private fun DebugSession.firmware() = Firmware(this, pollMs = 100)

    private suspend fun Firmware.rest() = eventually("the end of ${view.value.doing}", 40_000) { view.value.doing == null }

    private fun onBoard(test: suspend (PretendBoard, DebugSession) -> Unit) =
        runBlocking {
            PretendBoard(port, phone).use { board ->
                board.on()
                val session = connect()
                try {
                    withTimeout(120_000) {
                        assertTrue(session.awaitOpen(20_000))
                        test(board, session)
                    }
                } finally {
                    session.close()
                    scope.cancel()
                }
            }
        }

    @Test
    fun anImageIsSentInstalledAndKept() =
        onBoard { board, session ->
            val firmware = session.firmware()
            firmware.look()
            firmware.rest()
            assertEquals(PretendBoard.OLD, firmware.view.value.board?.version)
            assertNull(firmware.view.value.attempt)
            firmware.send(release)
            firmware.rest()
            assertNull(firmware.view.value.problem)
            assertEquals(Stage.READY, firmware.view.value.attempt?.stage)
            assertEquals(PretendBoard.OLD, board.running, "it was installed without being asked")
            firmware.install(firmware.view.value.attempt!!)
            firmware.rest()
            assertEquals(Stage.TRIAL, firmware.view.value.attempt?.stage, firmware.view.value.problem)
            assertEquals(NEW, board.running)
            delay(1000)
            assertEquals("TRIAL", board.state, "it was kept without being asked")
            firmware.keep(firmware.view.value.attempt!!)
            firmware.rest()
            val end = firmware.view.value
            assertEquals(Stage.KEPT, end.attempt?.stage, end.problem)
            assertEquals(listOf(NEW), end.history.map { it.to })
            assertEquals(true, end.board?.kept)
        }

    @Test
    fun aPowerCutWhileItIsSentCostsOnlyTheLastBlock() =
        onBoard { board, session ->
            board.chunkMs = 5
            val firmware = session.firmware()
            firmware.send(release)
            eventually("a part of the image") { board.offset > 15_000 }
            board.cutPower()
            val kept = board.offset
            assertTrue(kept in 12_288..<60_000, "$kept bytes were kept")
            delay(1500)
            board.on()
            firmware.rest()
            assertEquals(Stage.READY, firmware.view.value.attempt?.stage, firmware.view.value.problem)
            assertEquals(1, board.attempts)
            board.cutPower()
            delay(500)
            board.on()
            assertTrue(eventuallyOpen(session))
            firmware.install(firmware.view.value.attempt!!)
            firmware.rest()
            assertEquals(Stage.TRIAL, firmware.view.value.attempt?.stage, firmware.view.value.problem)
        }

    private suspend fun eventuallyOpen(session: DebugSession): Boolean = session.awaitOpen(20_000)

    @Test
    fun anotherConnectionGoesOnWhereTheBoardIs() =
        onBoard { board, session ->
            board.chunkMs = 5
            val first = session.firmware()
            first.send(release)
            eventually("a part of the image") { board.offset > 15_000 }
            session.close()
            val kept = board.offset
            val again = connect()
            assertTrue(again.awaitOpen(20_000))
            val second = again.firmware()
            second.look()
            second.rest()
            assertEquals(Stage.SENDING, second.view.value.attempt?.stage)
            assertEquals(release.fingerprint, second.view.value.attempt!!.fingerprint)
            assertTrue(second.view.value.attempt!!.offset >= kept)
            second.send(release)
            second.rest()
            assertEquals(Stage.READY, second.view.value.attempt?.stage, second.view.value.problem)
            assertEquals(1, board.attempts)
            again.close()
        }

    @Test
    fun aVersionThatIsNotWantedGoesBack() =
        onBoard { board, session ->
            val firmware = session.firmware()
            firmware.send(release)
            firmware.rest()
            firmware.install(firmware.view.value.attempt!!)
            firmware.rest()
            firmware.goBack(firmware.view.value.attempt!!)
            firmware.rest()
            assertEquals(Stage.WENT_BACK, firmware.view.value.attempt?.stage, firmware.view.value.problem)
            assertEquals("The phone asked for the old version again.", firmware.view.value.attempt?.reason)
            assertEquals(PretendBoard.OLD, board.running)
            assertEquals(PretendBoard.OLD, firmware.view.value.board?.version)
        }

    @Test
    fun aVersionThatCrashesGoesBackByItself() =
        onBoard { board, session ->
            val firmware = session.firmware()
            board.crashesInTrial()
            firmware.send(release)
            firmware.rest()
            firmware.install(firmware.view.value.attempt!!)
            firmware.rest()
            assertEquals("The new version restarted before it was kept.", firmware.view.value.attempt?.reason, firmware.view.value.problem)
            assertEquals(PretendBoard.OLD, board.running)
        }

    @Test
    fun whatTheBoardDoesNotTakeIsExplained() =
        onBoard { board, session ->
            val firmware = session.firmware()
            firmware.send(FirmwareRelease.read(image, PretendBoard.manifestFor(image, badSignature = true)))
            firmware.rest()
            assertEquals("The signature is wrong. The board takes only what its maker signed.", firmware.view.value.problem)
            firmware.send(FirmwareRelease.read(image, PretendBoard.manifestFor(image, version = "0.9.0.0")))
            firmware.rest()
            assertEquals("The image is older than what runs now.", firmware.view.value.problem)
            assertEquals(0, board.attempts)
            firmware.send(release)
            firmware.rest()
            val other = PretendBoard.image(500)
            firmware.send(FirmwareRelease.read(other, PretendBoard.manifestFor(other)))
            firmware.rest()
            assertEquals("The board still has an update to $NEW. Cancel that one first.", firmware.view.value.problem)
            firmware.cancel(firmware.view.value.attempt!!)
            firmware.rest()
            assertEquals("It was cancelled.", firmware.view.value.attempt?.reason, firmware.view.value.problem)
        }

    @Test
    fun theGeneratedTestsChangeNothing() =
        onBoard { board, session ->
            val runner = TestRunner(session)
            runner.run()
            val lines = runner.lines.value
            // The pretend board does not know the limits of ReplayUpdateAttempts, so only the others must pass.
            assertTrue(lines.none { it.state == TestState.FAILED && "ReplayUpdateAttempts" !in it.title }, lines.joinToString("\n"))
            assertEquals(emptyList(), lines.filter { line -> listOf("Offer", "Upload", "Apply", "Confirm", "Revert", "Cancel").any { it in line.title } })
            assertEquals(0, board.attempts)
        }
}
