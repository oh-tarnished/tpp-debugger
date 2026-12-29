package dev.tpp.debugger.engine

import dev.tpp.debugger.engine.contract.Contract
import dev.tpp.debugger.engine.contract.ProtoContract
import dev.tpp.debugger.engine.contract.RAW_THERMOMETER
import dev.tpp.debugger.engine.contract.colorFields
import dev.tpp.debugger.engine.contract.colorFor
import dev.tpp.debugger.engine.contract.colorReader
import dev.tpp.debugger.engine.session.Outcome
import dev.tpp.debugger.engine.session.Status
import dev.tpp.link.CallFailed
import dev.tpp.link.core.LinkStatus
import dev.tpp.link.serve
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The build light of the firmware repository, played by a real Link peer over UDP. */
class LightLoopbackTest {
    private val light = ProtoContract.light()

    /** Answers with the color that was asked, and refuses a hue outside the circle. */
    private suspend fun lightDevice(device: Device) {
        val show = light.calls.first { it.name == "ShowColor" }
        device.link.serve(show.channel, show.id) { request ->
            val asked = show.request.decode(request.payload).fields.associate { it.name to it.value }
            val hue = asked.getValue("color.hue_degrees").substringBefore(' ').toInt()
            if (hue !in 0..359) throw CallFailed(LinkStatus.INVALID_ARGUMENT)
            show.reply.encode(mapOf("name" to "light", "phase" to "CLEARED", "color.hue_degrees" to "$hue", "color.brightness_percent" to "50"))
        }
    }

    private fun statusWith(contract: Contract): Status {
        var seen: Status? = null
        withDevice(contract, { device, _ -> lightDevice(device) }, deviceConfig = light.config, mustOpen = false) { session, _ ->
            eventually("a verdict") { session.status.value !is Status.Connecting }
            seen = session.status.value
        }
        return seen!!
    }

    @Test
    fun theColorArrivesAndAHueOutsideTheCircleIsRefused() =
        withDevice(light, { device, _ -> lightDevice(device) }) { session, _ ->
            assertTrue(assertIs<Status.Open>(session.status.value).sameContract)
            val show = light.calls.first { it.name == "ShowColor" }
            val color = mapOf("name" to "light", "color.saturation_percent" to "100", "color.brightness_percent" to "50")
            val good = session.call(show, show.request.encode(color + ("color.hue_degrees" to "210")))
            assertEquals(Outcome.ANSWERED, good.outcome, good.words)
            assertTrue(good.answers.single().fields.any { it.name == "color.hue_degrees" && it.value.startsWith("210") })
            assertEquals(Outcome.REFUSED, session.call(show, show.request.encode(color + ("color.hue_degrees" to "360"))).outcome)
        }

    @Test
    fun theSlidersStartAtTheColorThatTheLightShows() {
        val reader = checkNotNull(light.colorReader())
        assertEquals("GetLight", reader.name)
        val from = checkNotNull(reader.reply.colorFields())
        val into = checkNotNull(light.calls.first { it.name == "ShowColor" }.request.colorFields())

        fun said(vararg values: Pair<String, String>) = reader.reply.decode(reader.reply.encode(mapOf("name" to "light", *values))).colorFor(from, into)
        assertEquals(listOf("280", "100", "60"), said("color.hue_degrees" to "280", "color.saturation_percent" to "100", "color.brightness_percent" to "60")?.values?.toList())
        assertEquals(listOf("0", "0", "60"), said("color.brightness_percent" to "60")?.values?.toList())
        assertEquals(null, said("phase" to "PASSED"))
    }

    @Test
    fun theOtherContractsOpenButSayThatTheyDiffer() {
        for (other in listOf(ProtoContract.starter(), RAW_THERMOMETER)) assertFalse(assertIs<Status.Open>(statusWith(other)).sameContract)
    }

    @Test
    fun theLinkSettingsCoverAllServicesOfTheBoard() {
        assertEquals(5, light.config.namesCount)
        assertEquals(240, light.config.maxMessage)
        assertEquals(listOf("GetLight", "ReportBuild", "ShowColor"), light.calls.map { it.name })
    }
}
