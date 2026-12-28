package dev.tpp.debugger.engine

import dev.tpp.debugger.engine.contract.ProtoContract
import dev.tpp.debugger.engine.contract.RAW_THERMOMETER
import dev.tpp.debugger.engine.firmware.BadRelease
import dev.tpp.debugger.engine.firmware.FirmwareRelease
import dev.tpp.debugger.engine.firmware.speaksUpdates
import dev.tpp.updates.PretendBoard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Reading the two files of a release, and the contract that can send it. */
class FirmwareReleaseTest {
    private val image = PretendBoard.image(5000)
    private val manifest = PretendBoard.manifestFor(image)

    private fun problemOf(
        image: ByteArray,
        manifest: ByteArray,
    ): String? = assertFailsWith<BadRelease> { FirmwareRelease.read(image, manifest) }.message

    @Test
    fun theFilesSayWhatTheyAre() {
        val release = FirmwareRelease.read(image, manifest)
        assertEquals("1.1.0.2", release.version)
        assertEquals(5000, release.size)
        assertEquals(4294967280, release.keyId)
        assertNull(release.needs)
        assertEquals(16, release.fingerprint.length)
    }

    @Test
    fun filesThatDoNotFitAreExplained() {
        assertEquals("This is no manifest: a manifest file has 176 bytes.", problemOf(image, image))
        assertEquals("This is no manifest that the app knows. Make it with updates_sign.", problemOf(image, ByteArray(176)))
        assertEquals("The manifest is for an image of 5000 bytes, and this one has 4999.", problemOf(image.copyOf(4999), manifest))
        assertEquals("The manifest is for another image of the same size.", problemOf(image.copyOf().also { it[7]++ }, manifest))
    }

    @Test
    fun onlyTheContractOfUpdatesCanSendFirmware() {
        assertTrue(speaksUpdates(ProtoContract.updates()))
        assertFalse(speaksUpdates(ProtoContract.starter()))
        assertFalse(speaksUpdates(RAW_THERMOMETER))
    }

    @Test
    fun whatChangesTheBoardIsNotOfferedAsACall() {
        val contract = ProtoContract.updates()
        assertEquals(listOf("InspectUpdateStatus", "ReplayUpdateAttempts"), contract.calls.map { it.name }.sorted())
        assertEquals(10, contract.entries.size)
    }
}
