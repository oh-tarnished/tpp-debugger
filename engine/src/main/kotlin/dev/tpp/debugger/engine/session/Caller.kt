package dev.tpp.debugger.engine.session

import dev.tpp.debugger.engine.contract.Entry
import dev.tpp.debugger.engine.contract.EntryKind
import dev.tpp.debugger.engine.log.Tracker
import dev.tpp.debugger.engine.log.wordsOf
import dev.tpp.link.CallFailed
import dev.tpp.link.Codec
import dev.tpp.link.Link
import dev.tpp.link.LinkException
import dev.tpp.link.NotOpen
import dev.tpp.link.ServerStreamMethod
import dev.tpp.link.UnknownId
import dev.tpp.link.callStream
import dev.tpp.link.core.LinkStatus
import kotlinx.coroutines.flow.toList
import kotlin.time.Duration.Companion.milliseconds

private object Bytes : Codec<ByteArray> {
    override fun encode(value: ByteArray): ByteArray = value

    override fun decode(bytes: ByteArray): ByteArray = bytes
}

private val WITHOUT_AN_ANSWER =
    setOf(LinkStatus.DEADLINE_EXCEEDED, LinkStatus.UNAVAILABLE, LinkStatus.RESOURCE_EXHAUSTED, LinkStatus.CANCELLED)

/** Makes one call and says how it ended. What passed on the wire is in the log already; a call without an answer is not. */
internal class Caller(
    private val tracker: Tracker,
    private val clock: () -> Long,
) {
    /** Calls [entry] over [link], which is null before the first connect. */
    suspend fun call(
        link: Link?,
        entry: Entry,
        payload: ByteArray,
    ): CallResult {
        val began = clock()

        fun end(
            outcome: Outcome,
            words: String,
            answers: List<ByteArray> = emptyList(),
        ): CallResult {
            if (outcome == Outcome.FAILED) tracker.note(entry.name, "${words.replaceFirstChar(Char::uppercase)}", bad = true)
            return CallResult(entry, outcome, words, answers.map(entry.reply::decode), clock() - began)
        }
        return try {
            val answers = send(link ?: throw NotOpen(), entry, payload)
            val one = entry.reply.takeIf { answers.size == 1 }?.decode(answers.single())?.says
            end(Outcome.ANSWERED, one ?: "${answers.size} answers", answers)
        } catch (failed: CallFailed) {
            end(if (failed.status in WITHOUT_AN_ANSWER) Outcome.FAILED else Outcome.REFUSED, wordsOf(failed.status))
        } catch (closed: NotOpen) {
            end(Outcome.FAILED, "not sent: the session is not open")
        } catch (unknown: UnknownId) {
            end(Outcome.FAILED, "not sent: the two sides do not share this name")
        } catch (refused: LinkException) {
            end(Outcome.FAILED, "not sent: ${refused.message}")
        }
    }

    private suspend fun send(
        link: Link,
        entry: Entry,
        payload: ByteArray,
    ): List<ByteArray> {
        val limit = entry.deadlineMs.coerceAtLeast(1).milliseconds
        if (entry.kind != EntryKind.SERVER_STREAM) return listOf(link.call(entry.channel, entry.id, payload, limit))
        return link.callStream(ServerStreamMethod(entry.id, entry.channel, Bytes, Bytes), payload, limit).toList()
    }
}
