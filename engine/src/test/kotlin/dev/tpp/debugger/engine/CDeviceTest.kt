package dev.tpp.debugger.engine

import dev.tpp.debugger.engine.contract.ProtoContract
import dev.tpp.debugger.engine.firmware.Firmware
import dev.tpp.debugger.engine.firmware.FirmwareRelease
import dev.tpp.debugger.engine.firmware.Stage
import dev.tpp.debugger.engine.session.Carrier
import dev.tpp.debugger.engine.session.DebugSession
import dev.tpp.debugger.engine.session.Status
import dev.tpp.debugger.engine.session.Target
import dev.tpp.debugger.engine.session.UdpConnector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val RESTART = 75
private const val SIZE = 400_000

/**
 * Firmware updates against updates_device of runtime-cpp, the C core over a flash in a file. Its power is cut with SIGKILL.
 * TPP_UPDATES_DEVICE and TPP_UPDATES_SIGN name the two programs; without them the test is skipped.
 */
class CDeviceTest {
    private val folder = Files.createTempDirectory("updates").toFile()
    private val ports = freePorts()

    @Volatile
    private var power = false

    @Volatile
    private var process: Process? = null

    private fun program(name: String): String = System.getenv("TPP_UPDATES_$name").orEmpty().also { assumeTrue("no TPP_UPDATES_$name", File(it).canExecute()) }

    /** Runs the device, and again each time that it asks for a restart, until the power is cut. */
    private fun powerOn(device: String) {
        power = true
        thread(isDaemon = true) {
            while (power) {
                val command = listOf(device, "--port", "${ports.second}", "--peer", "${ports.first}", "--image-slot-size", "524288", "--state", "${folder.resolve("state")}")
                val now = ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(folder.resolve("log"))).start()
                process = now
                if (!power) now.destroyForcibly()
                if (now.waitFor() != RESTART) break
            }
        }
    }

    private fun powerOff() {
        power = false
        process?.destroyForcibly()?.waitFor(5, TimeUnit.SECONDS)
    }

    private fun release(
        sign: String,
        version: String,
        seed: Int,
    ): FirmwareRelease {
        val (image, manifest) = folder.resolve("image-$seed") to folder.resolve("manifest-$seed")

        fun run(vararg words: String) = assertEquals(0, ProcessBuilder(sign, *words).redirectErrorStream(true).redirectOutput(folder.resolve("sign-log")).start().waitFor())
        run("image", image.path, "$SIZE", "$seed")
        run("manifest", image.path, manifest.path, version)
        return FirmwareRelease.read(image.readBytes(), manifest.readBytes())
    }

    private suspend fun Firmware.rest() = eventually("the end of ${view.value.doing}", 90_000) { view.value.doing == null }

    @Test
    fun anUpdateSurvivesTwoPowerCuts() {
        val (device, sign) = program("DEVICE") to program("SIGN")
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        val session = DebugSession(Target("127.0.0.1:${ports.second}", "board", Carrier.UDP, localPort = ports.first), ProtoContract.updates(), UdpConnector, scope, { System.nanoTime() / 1_000_000 })
        val firmware = Firmware(session, pollMs = 100)

        fun stage() = firmware.view.value.attempt?.stage
        runBlocking {
            try {
                withTimeout(300_000) {
                    powerOn(device)
                    session.start()
                    assertTrue(session.awaitOpen(20_000))
                    val first = release(sign, "1.0.0.2", 2)
                    firmware.send(first)
                    eventually("a part of the image", 60_000) { (firmware.view.value.attempt?.offset ?: 0) > 60_000 }
                    powerOff()
                    val had = firmware.view.value.attempt!!.offset
                    assertTrue(had < SIZE, "the image was complete before the power was cut")
                    delay(1000)
                    powerOn(device)
                    firmware.rest()
                    assertEquals(Stage.READY, stage(), firmware.view.value.problem)
                    assertEquals("1.0.0.1", firmware.view.value.board?.version)
                    firmware.install(firmware.view.value.attempt!!)
                    firmware.rest()
                    assertEquals(Stage.TRIAL, stage(), firmware.view.value.problem)
                    firmware.keep(firmware.view.value.attempt!!)
                    firmware.rest()
                    assertEquals(Stage.KEPT, stage(), firmware.view.value.problem)
                    firmware.send(release(sign, "1.0.0.3", 3))
                    firmware.rest()
                    firmware.install(firmware.view.value.attempt!!)
                    firmware.rest()
                    assertEquals(Stage.TRIAL, stage(), firmware.view.value.problem)
                    powerOff()
                    delay(1000)
                    powerOn(device)
                    eventually("a new session", 30_000) { session.status.value is Status.Open && process?.isAlive == true }
                    firmware.look()
                    firmware.rest()
                    assertEquals(Stage.WENT_BACK, stage(), firmware.view.value.problem)
                    assertEquals("1.0.0.2", firmware.view.value.board?.version)
                    assertEquals(2, firmware.view.value.history.size)
                }
            } finally {
                session.close()
                scope.cancel()
                powerOff()
                println(folder.resolve("log").takeIf { it.exists() }?.readText()?.takeLast(4000))
                folder.deleteRecursively()
            }
        }
    }
}
