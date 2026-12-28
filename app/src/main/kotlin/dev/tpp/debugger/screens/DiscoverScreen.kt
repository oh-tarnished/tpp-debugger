package dev.tpp.debugger.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.tpp.debugger.engine.contract.Contract
import dev.tpp.debugger.engine.session.Target
import dev.tpp.debugger.model.Address
import dev.tpp.debugger.model.BUILT_IN
import dev.tpp.debugger.model.Found
import dev.tpp.debugger.model.ScanStop
import dev.tpp.debugger.model.contractFor
import dev.tpp.debugger.ui.AppIcons
import dev.tpp.debugger.ui.BigButton
import dev.tpp.debugger.ui.Choices
import dev.tpp.debugger.ui.GroupRow
import dev.tpp.debugger.ui.IconTile
import dev.tpp.debugger.ui.Note
import dev.tpp.debugger.ui.Page
import dev.tpp.debugger.ui.Title
import dev.tpp.debugger.ui.block
import dev.tpp.debugger.usb.UsbBoard

/** Where the Discover screen looks. */
enum class Place(
    /** The words on the button. */
    val label: String,
) {
    /** Everywhere. */
    ALL("All"),

    /** Devices that advertise. */
    BLUETOOTH("Bluetooth"),

    /** Boards on a cable. */
    USB("USB"),

    /** Added addresses. */
    NETWORK("Network"),
}

/** What a person must know before they use a cable. */
const val NEVER_ON_A_CABLE: String = "Plug the board into the phone. This was tested with a pretend cable on a computer, and not yet on a phone."

/** What a person can do on the Discover screen. */
class DiscoverActions(
    /** Starts to debug a target with a contract. */
    val connect: (Target, Contract) -> Unit = { _, _ -> },
    /** Does what the reason of a stopped search needs, then looks again. */
    val fix: (ScanStop) -> Unit = {},
    /** Opens the form for an address. */
    val add: () -> Unit = {},
    /** Opens the examples. */
    val examples: () -> Unit = {},
)

/** One thing that can be debugged: a [target], what is known about it, and the contract that fits best. */
private class Candidate(
    val target: Target,
    val info: String,
    val contract: Contract,
)

private fun candidates(
    found: Found,
    addresses: List<Address>,
    boards: List<UsbBoard>,
    contracts: List<Contract>,
    place: Place,
): List<Candidate> {
    val radio =
        found.heard.map { heard ->
            Candidate(heard.target, "Bluetooth, ${heard.strength} dBm", contractFor(heard.target.name))
        }
    val network =
        addresses.map { address ->
            Candidate(address.target(), "UDP, an address you added", contracts.firstOrNull { it.id == address.contractId } ?: contractFor(""))
        }
    val cable = boards.filter { it.usable }.map { Candidate(it.target, "USB cable", contractFor(it.target.name)) }
    return when (place) {
        Place.ALL -> cable + radio + network
        Place.BLUETOOTH -> radio
        Place.USB -> cable
        Place.NETWORK -> network
    }
}

/** Finds something to debug. */
@Composable
fun DiscoverScreen(
    found: Found,
    addresses: List<Address>,
    actions: DiscoverActions,
    contracts: List<Contract> = BUILT_IN,
    boards: List<UsbBoard> = emptyList(),
    start: String? = null,
) {
    var place by rememberSaveable { mutableStateOf(Place.ALL) }
    var chosen by rememberSaveable { mutableStateOf(start) }
    val rows = candidates(found, addresses, boards, contracts, place)
    val pick = rows.firstOrNull { it.target.id == chosen }
    Page {
        block { Title("Discover") }
        block { SearchCard(found, rows.size) }
        block { Choices(Place.entries.map(Place::label), place.ordinal, { place = Place.entries[it] }) }
        if (place == Place.USB) block { Note(NEVER_ON_A_CABLE) }
        val strange = boards.filter { !it.usable }
        if (strange.isNotEmpty() && place in setOf(Place.ALL, Place.USB)) block { Note("On the cable, but the app has no driver for it: ${strange.joinToString { it.target.name }}.") }
        val stop = found.stop
        if (stop != null && place in setOf(Place.ALL, Place.BLUETOOTH)) block { StopCard(stop) { actions.fix(stop) } }
        rows.forEachIndexed { at, row ->
            item(row.target.id) {
                GroupRow(
                    index = at,
                    count = rows.size,
                    title = row.target.name,
                    info = row.info,
                    mono = true,
                    selected = row === pick,
                    onClick = { chosen = row.target.id },
                    leading = { IconTile(iconOf(row.target.carrier), row === pick) },
                    trailing = if (row === pick) ({ Icon(AppIcons.Check, "Chosen") }) else null,
                )
            }
        }
        if (pick != null) block("start") { StartCard(pick.target, pick.contract, contracts, actions.connect) }
        block {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("Add address", actions.add, Modifier.weight(1f), quiet = true)
                BigButton("Examples", actions.examples, Modifier.weight(1f), quiet = true)
            }
        }
    }
}

@Composable
private fun StopCard(
    stop: ScanStop,
    onFix: () -> Unit,
) {
    val (words, button) =
        when (stop) {
            ScanStop.IDLE -> "The app is not looking for Bluetooth devices now." to "Look again"
            ScanStop.PERMISSION -> "To find devices, the app needs to be allowed to use nearby devices. It never asks for your location." to "Allow Bluetooth"
            ScanStop.OFF -> "Bluetooth is off." to "Open Bluetooth settings"
            ScanStop.TOO_OLD -> "Bluetooth needs Android 13 here. Addresses work." to null
            ScanStop.REFUSED -> "The phone refused to look for devices. It does that when it was asked too often: wait half a minute." to "Look again"
        }
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(28.dp)).padding(20.dp),
        Arrangement.spacedBy(14.dp),
    ) {
        Text(words, style = MaterialTheme.typography.bodyLarge)
        if (button != null) BigButton(button, onFix, Modifier.fillMaxWidth())
    }
}
