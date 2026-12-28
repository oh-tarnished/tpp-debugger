package dev.tpp.debugger.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tpp.debugger.engine.contract.Contract
import dev.tpp.debugger.engine.contract.LIGHT_NAME
import dev.tpp.debugger.engine.contract.RAW_THERMOMETER
import dev.tpp.debugger.engine.contract.RAW_THERMOMETER_NAME
import dev.tpp.debugger.engine.session.Carrier
import dev.tpp.debugger.engine.session.Target
import dev.tpp.debugger.model.Found
import dev.tpp.debugger.ui.AppIcons
import dev.tpp.debugger.ui.BigButton
import dev.tpp.debugger.ui.Heading
import dev.tpp.debugger.ui.NameChoices
import dev.tpp.debugger.ui.Note

private val Hero = 116.dp
private const val TILT = 15f

/** The search as one card: how much was found, and whether the app still looks. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SearchCard(
    found: Found,
    count: Int,
) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(40.dp), color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
        Row(Modifier.fillMaxWidth().padding(20.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
            Box(Modifier.size(Hero), Alignment.Center) {
                Box(Modifier.size(Hero).rotate(TILT).background(colors.onPrimaryContainer.copy(alpha = 0.12f), MaterialShapes.Cookie12Sided.toShape()))
                Box(Modifier.size(84.dp).background(colors.onPrimaryContainer, MaterialShapes.Cookie9Sided.toShape()), Alignment.Center) {
                    if (found.stop == null) {
                        LoadingIndicator(Modifier.size(52.dp), colors.primaryContainer)
                    } else {
                        Icon(AppIcons.Search, null, Modifier.size(32.dp), colors.primaryContainer)
                    }
                }
            }
            Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(4.dp)) {
                Text(if (count == 0) "Nothing found yet" else "$count found", style = MaterialTheme.typography.headlineSmallEmphasized)
                Text(if (found.stop == null) "Looking for Bluetooth devices nearby" else "Bluetooth devices, boards on USB and your addresses", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** What the app thinks that [target] is, the choice of the contract, and the button that starts. */
@Composable
internal fun StartCard(
    target: Target,
    best: Contract,
    contracts: List<Contract>,
    onStart: (Target, Contract) -> Unit,
) {
    var chosen by rememberSaveable(target.id, best.id) { mutableStateOf(best.id) }
    val contract = contracts.firstOrNull { it.id == chosen } ?: best
    val why =
        when {
            target.carrier == Carrier.UDP -> "You added this address."
            target.carrier == Carrier.USB -> "It is on the cable. It does not say which contract it uses, so choose one."
            target.name == RAW_THERMOMETER_NAME -> "It has the name of the Thermometer example."
            target.name == LIGHT_NAME -> "It has the name of the build light."
            else -> "It speaks Link, but it does not say which contract it uses. Choose one."
        }
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(36.dp)).padding(24.dp),
        Arrangement.spacedBy(14.dp),
    ) {
        Heading("What does it speak?")
        Note(why)
        NameChoices(contracts.map(::shortName), contracts.indexOf(contract), { chosen = contracts[it].id })
        if (contract.about.isNotEmpty()) Text(contract.about, style = MaterialTheme.typography.bodyLarge)
        Note("From ${contract.source}")
        BigButton("Start debugging", { onStart(target, contract) }, Modifier.fillMaxWidth().heightIn(min = 60.dp))
    }
}

/** The icon of what carries the messages. */
internal fun iconOf(carrier: Carrier): ImageVector =
    when (carrier) {
        Carrier.BLUETOOTH -> AppIcons.Bluetooth
        Carrier.UDP -> AppIcons.Network
        Carrier.USB -> AppIcons.Usb
    }

/** The contract in a few words: its file, whether a person added it, or that it has no file. */
internal fun shortName(contract: Contract): String =
    when {
        contract === RAW_THERMOMETER -> "4-byte example"
        contract.own -> "${contract.source}, yours"
        else -> contract.source
    }
