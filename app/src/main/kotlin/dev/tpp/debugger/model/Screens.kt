package dev.tpp.debugger.model

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.graphics.vector.ImageVector
import dev.tpp.debugger.ui.TabIcons

/** The five places of the navigation bar. */
enum class Tab(
    /** The words under the icon. */
    val label: String,
    /** The screen that it opens. */
    val root: Screen,
) {
    /** How the connection is doing. */
    HEALTH("Health", Screen.Health),

    /** Everything that was sent and received. */
    TRAFFIC("Traffic", Screen.Traffic),

    /** Ask the device to do something. */
    CALLS("Calls", Screen.Calls),

    /** Tests and trouble. */
    TOOLS("Tools", Screen.Tools),

    /** What can be debugged. */
    TARGETS("Targets", Screen.Targets),
    ;

    /** The icon of the place, while the person is somewhere else. */
    val icon: ImageVector
        get() =
            when (this) {
                HEALTH -> TabIcons.Health
                TRAFFIC -> TabIcons.Traffic
                CALLS -> TabIcons.Calls
                TOOLS -> TabIcons.Tools
                TARGETS -> TabIcons.Targets
            }

    /** The icon of the place, while the person is there. */
    val chosenIcon: ImageVector
        get() =
            when (this) {
                HEALTH -> TabIcons.HealthFilled
                TRAFFIC -> TabIcons.TrafficFilled
                CALLS -> TabIcons.CallsFilled
                TOOLS -> TabIcons.ToolsFilled
                TARGETS -> TabIcons.TargetsFilled
            }
}

/** Every screen of the app. */
sealed interface Screen {
    /** How the connection is doing. */
    data object Health : Screen

    /** Everything that was sent and received. */
    data object Traffic : Screen

    /** One event of the traffic. */
    data class Message(
        /** The number of the event in the log. */
        val id: Long,
    ) : Screen

    /** Ask the device to do something. */
    data object Calls : Screen

    /** The list of tools. */
    data object Tools : Screen

    /** The tests that are made from the contract. */
    data object Tests : Screen

    /** Trouble on purpose. */
    data object Break : Screen

    /** The key that protects the link. */
    data object Encryption : Screen

    /** The firmware of the board. */
    data object Firmware : Screen

    /** What can be debugged. */
    data object Targets : Screen

    /** Add a contract from files. */
    data object AddContract : Screen

    /** Find something to debug. */
    data object Discover : Screen

    /** Why a paired device does not connect. */
    data object Diagnose : Screen

    /** The examples that the app knows. */
    data object Examples : Screen

    /** The place of the navigation bar that this screen belongs to. */
    val tab: Tab
        get() =
            when (this) {
                Health -> Tab.HEALTH
                Traffic, is Message -> Tab.TRAFFIC
                Calls -> Tab.CALLS
                Tools, Tests, Break, Encryption, Firmware -> Tab.TOOLS
                Targets, AddContract, Discover, Diagnose, Examples -> Tab.TARGETS
            }
}

/** Where the person is, and the way back. */
class Navigator {
    private val stack = mutableStateListOf<Screen>(Screen.Discover)

    /** The screen that is shown. */
    val now: Screen get() = stack.last()

    /** Whether [back] goes to another screen of the app. */
    val canGoBack: Boolean get() = stack.size > 1

    /** Opens [screen]; a place of the navigation bar starts a new way. */
    fun open(screen: Screen) {
        if (screen == now) return
        if (screen == screen.tab.root) stack.clear()
        stack.remove(screen)
        stack.add(screen)
    }

    /** Goes one step back. */
    fun back() {
        if (canGoBack) stack.removeAt(stack.lastIndex)
    }
}
