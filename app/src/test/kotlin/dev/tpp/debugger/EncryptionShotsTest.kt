package dev.tpp.debugger

import dev.tpp.debugger.engine.session.Status
import dev.tpp.debugger.model.Tab
import dev.tpp.debugger.screens.EncryptionActions
import dev.tpp.debugger.screens.EncryptionScreen
import dev.tpp.debugger.screens.EncryptionView
import dev.tpp.debugger.screens.HealthActions
import dev.tpp.debugger.screens.HealthScreen
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws what a person sees about the protection of a link. On a phone, Android keeps the Encryption screen out of every picture. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h1100dp-xhdpi")
class EncryptionShotsTest(
    look: Look,
) : Shots(look) {
    @Test
    fun none() = shot("encryption", Tab.TOOLS) { EncryptionScreen(EncryptionView("tpp-thermometer", null, changed = false), EncryptionActions()) }

    @Test
    fun kept() = shot("encryption-kept", Tab.TOOLS) { EncryptionScreen(EncryptionView("tpp-thermometer", 7, changed = true), EncryptionActions()) }

    @Test
    @Config(qualifiers = "w412dp-h892dp-xhdpi")
    fun refused() =
        shot("health-key", Tab.HEALTH) {
            val status = Status.Refused("The key of this phone and the key of the device are not the same", aboutKey = true)
            HealthScreen(Fixtures.view(status = status, events = emptyList(), keyId = 7), HealthActions())
        }

    /** Every look. */
    companion object {
        /** The looks. */
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun parameters(): List<Any> = Look.entries
    }
}
