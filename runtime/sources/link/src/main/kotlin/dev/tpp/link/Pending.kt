package dev.tpp.link

import dev.tpp.link.core.LinkCompletion
import dev.tpp.link.core.LinkStatus

private const val PING_CHANNEL = 0

/**
 * The operations that the core accepted and that wait for their completion (api.md section 5.2: a completion carries
 * the call id, 0 for a publish and a ping, and the channel, 0 for a ping; one acknowledged message is in flight per
 * channel). Owner only.
 */
internal class Pending {
    private val calls = HashMap<Int, Operation>()
    private val acks = HashMap<Int, Operation>()

    /** Remembers an accepted operation until its completion; a best-effort publish and a reply are done at once. */
    fun register(op: Operation) {
        when (op.kind) {
            OpKind.CALL -> calls[op.callId] = op
            OpKind.ACK_PUBLISH -> acks[op.channel] = op
            OpKind.PING -> acks[PING_CHANNEL] = op
            else -> op.result.complete(ByteArray(0))
        }
    }

    /** Forgets [op]; true when it was waiting, so that its completion will find nobody. */
    fun forget(op: Operation): Boolean =
        when (op.kind) {
            OpKind.CALL -> calls[op.callId] === op && calls.remove(op.callId) != null
            OpKind.ACK_PUBLISH -> acks[op.channel] === op && acks.remove(op.channel) != null
            OpKind.PING -> acks[PING_CHANNEL] === op && acks.remove(PING_CHANNEL) != null
            else -> false
        }

    /** The core reported an end: complete the waiting caller, if there is one. */
    fun complete(completion: LinkCompletion) {
        val op = if (completion.callId != 0) calls.remove(completion.callId) else acks.remove(completion.channel)
        when {
            op == null -> Unit
            completion.status == LinkStatus.OK -> op.result.complete(completion.payload)
            else -> op.result.completeExceptionally(CallFailed(completion.status, completion.payload))
        }
    }

    /** Fails every waiting caller with [error] (the link is closed). */
    fun failAll(error: LinkException) {
        (calls.values + acks.values).forEach { it.result.completeExceptionally(error) }
        calls.clear()
        acks.clear()
    }
}
