package dev.tpp.debugger.model

import android.content.Context
import androidx.core.content.edit
import dev.tpp.debugger.engine.session.Carrier
import dev.tpp.debugger.engine.session.Target
import dev.tpp.debugger.engine.session.hostAndPort
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

private const val KEY = "addresses"
private const val LAST_PORT = 65535

/**
 * An address that a person added.
 *
 * @property address the host and the port of the device
 * @property phonePort the port of this phone that the device sends to, 0 when it answers to any
 * @property contractId what the device speaks
 */
data class Address(
    val address: String,
    val phonePort: Int,
    val contractId: String,
) {
    /** The address as something to connect to. */
    fun target(): Target = Target(address, address, Carrier.UDP, localPort = phonePort)
}

/** Why [address] or [phonePort] cannot be used, or null when they are fine. */
fun addressProblem(
    address: String,
    phonePort: String,
): String? =
    when {
        hostAndPort(address) == null -> "Write it as address:port, for example 192.168.1.20:4000"
        phonePort.isNotBlank() && phonePort.trim().toIntOrNull() !in 0..LAST_PORT -> "The port of this phone is a number up to $LAST_PORT"
        else -> null
    }

/** The added addresses, kept on the phone. */
class Addresses(
    context: Context,
) {
    private val store = context.getSharedPreferences("debugger", Context.MODE_PRIVATE)
    private val now = MutableStateFlow(read())

    /** The addresses, in alphabetical order. */
    val all: StateFlow<List<Address>> = now

    /** Adds [address], or replaces the one with the same host and port. */
    fun add(address: Address): Unit = keep(now.value.filter { it.address != address.address } + address)

    /** Forgets [address]. */
    fun remove(address: Address): Unit = keep(now.value - address)

    private fun keep(addresses: List<Address>) {
        store.edit { putStringSet(KEY, addresses.map { "${it.phonePort} ${it.contractId} ${it.address}" }.toSet()) }
        now.value = addresses.sortedBy(Address::address)
    }

    private fun read(): List<Address> =
        store.getStringSet(KEY, null).orEmpty().mapNotNull { line ->
            val parts = line.split(' ', limit = 3)
            parts.takeIf { it.size == 3 }?.let { (port, contract, address) -> Address(address, port.toIntOrNull() ?: 0, contract) }
        }.sortedBy(Address::address)
}
