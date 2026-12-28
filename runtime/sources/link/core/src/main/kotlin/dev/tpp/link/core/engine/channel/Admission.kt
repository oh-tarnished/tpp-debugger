package dev.tpp.link.core.engine.channel

import dev.tpp.link.core.engine.control.Control
import dev.tpp.link.core.packet.AckStatus
import dev.tpp.link.core.packet.DataPacket
import dev.tpp.link.core.packet.HeaderResult
import dev.tpp.link.core.packet.MessageHeader
import dev.tpp.link.core.packet.PublishHeader
import dev.tpp.link.core.packet.RequestHeader
import dev.tpp.link.core.packet.StreamHeader

private const val FIRST_ID = 32
private const val CONTROL_LIMIT = 64

/** What the admission checks (spec 5.4 steps 3 to 8) found about a whole message or a first fragment. */
internal sealed interface Admission {
    /** The message passed: its kind, header (null on channel 0), header length and payload length of the whole. */
    class Accepted(
        val kind: Int,
        val header: MessageHeader?,
        val headerLength: Int,
        val totalLen: Int,
    ) : Admission

    /** The message is refused with [status]: answered, counted, its seq consumed. */
    class Refused(
        val status: Int,
    ) : Admission

    /** A first fragment with more payload than total_len (step 6): dropped, no sequence state is touched. */
    object BadFragment : Admission
}

internal typealias Accepted = Admission.Accepted

/** Steps 3 to 8 of spec 5.4, in order, the first failure decides. Step 9 (a slot) is the receiver's. */
internal class AdmissionSteps(
    private val env: ChannelEnv,
    private val control: Control,
    private val calls: CallLayer,
) {
    /**
     * Steps 3 to 6 only (spec 5.4, the paragraph after the continuation fragments): a first fragment that carries the
     * seq of an open slot runs these and then is a repeat or complete in itself. Null when none of them refuses.
     */
    fun early(packet: DataPacket): Admission? = early(packet, readHead(packet))

    private fun early(
        packet: DataPacket,
        head: Head,
    ): Admission? {
        val fragment = packet.fragment
        return when {
            head.status != AckStatus.OK -> Admission.Refused(head.status)
            fragment != null && packet.body.size - head.length > fragment.totalLen -> Admission.BadFragment
            else -> null
        }
    }

    /** Judges the whole packet or first fragment [packet]. */
    fun judge(packet: DataPacket): Admission {
        val head = readHead(packet)
        return early(packet, head) ?: late(packet, head)
    }

    /** Steps 7 and 8: the size against the limit, the id. */
    private fun late(
        packet: DataPacket,
        head: Head,
    ): Admission {
        val total = packet.fragment?.totalLen ?: (packet.body.size - head.length)
        val limit = if (packet.channel == 0) CONTROL_LIMIT else env.limits.maxMessage
        val refusal = if (total > limit) AckStatus.TOO_LARGE else idCheck(head.header)
        return refusal?.let { Admission.Refused(it) } ?: Accepted(packet.kind, head.header, head.length, total)
    }

    /** Steps 3 to 5: the answer, the header, the length of the header. */
    private class Head(
        val status: Int,
        val header: MessageHeader? = null,
        val length: Int = 0,
    )

    private fun readHead(packet: DataPacket): Head {
        val state = if (packet.channel != 0 && !control.setupReceived) AckStatus.NOT_OPEN else AckStatus.OK
        val opcode = if (packet.channel == 0) control.opcodeStatus(packet.kind) else AckStatus.OK
        return when {
            state != AckStatus.OK -> {
                Head(state)
            }

            opcode != AckStatus.OK -> {
                Head(opcode)
            }

            else -> {
                when (val found = packet.readHeader(env.streaming)) {
                    is HeaderResult.Found -> Head(AckStatus.OK, found.header, found.length)
                    is HeaderResult.NoHeader -> Head(AckStatus.OK)
                    is HeaderResult.UnsupportedKind -> Head(AckStatus.UNSUPPORTED)
                    is HeaderResult.Malformed -> Head(AckStatus.MALFORMED)
                }
            }
        }
    }

    /** Step 8: a PUBLISH or REQUEST id outside 32..31+m is UNKNOWN_ID; a REQUEST then reserves its entry. */
    private fun idCheck(header: MessageHeader?): Int? {
        val id =
            when (header) {
                is PublishHeader -> header.id
                is RequestHeader -> header.id
                else -> FIRST_ID
            }
        val known = id in FIRST_ID..(FIRST_ID - 1 + env.session.agreedNames)
        return when {
            header is StreamHeader -> calls.admitStream(header)
            header !is PublishHeader && header !is RequestHeader -> null
            !known -> AckStatus.UNKNOWN_ID
            header is RequestHeader -> calls.admitRequest(header)
            else -> null
        }
    }
}
