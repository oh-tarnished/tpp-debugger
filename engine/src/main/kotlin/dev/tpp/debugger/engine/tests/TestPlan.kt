package dev.tpp.debugger.engine.tests

import dev.tpp.debugger.engine.contract.Contract
import dev.tpp.debugger.engine.contract.Entry
import dev.tpp.debugger.engine.contract.EntryKind
import dev.tpp.debugger.engine.contract.check
import dev.tpp.debugger.engine.session.CallResult
import dev.tpp.debugger.engine.session.DebugSession
import dev.tpp.debugger.engine.session.Outcome
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

private const val TOPIC_LIMIT_MS = 15_000L
private const val OPEN_LIMIT_MS = 20_000L
private const val CUT_MS = 1000L
private const val SET_BACK = " The old value is set again at once, also when you stop or the link is lost"

/** Makes the tests of a contract from its rules: nothing in here knows a service. */
object TestPlan {
    /** Every test of [contract], in the order in which they run. */
    fun of(contract: Contract): List<TestCase> =
        contract.topics.filter { it.id !in contract.byTool }.map(::arrives) + contract.calls.flatMap(::callTests) + unknown(contract) + listOfNotNull(reconnect(contract))

    private fun arrives(topic: Entry) =
        TestCase("${topic.name} arrives", "Waits up to 15 seconds, then reads it with the contract") { session ->
            val after = session.log.snapshot().lastOrNull()?.id ?: 0

            fun found() = session.log.snapshot().firstOrNull { it.id > after && it.entry == topic.id && it.payload != null }
            withTimeoutOrNull(TOPIC_LIMIT_MS) { session.log.version.first { found() != null } }
            val decoded = found()?.decoded
            val broken =
                topic.request.fields.firstNotNullOfOrNull { field ->
                    val value = decoded?.fields?.firstOrNull { it.name == field.path }?.value
                    if (value == "Not sent") "${field.name} is missing".takeIf { field.rules.required } else value?.let { field.check(it.removeSuffix(" " + field.unit)) }
                }
            when {
                decoded == null -> failed("Nothing arrived in 15 seconds")
                decoded.problem != null -> failed(decoded.problem)
                broken != null -> failed(broken)
                else -> passed(decoded.says)
            }
        }

    private fun callTests(call: Entry): List<TestCase> {
        val start = startValues(call)
        val samples = samplesOf(call).sortedByDescending { it.allowed }
        val limits =
            samples.map { sample ->
                val title = if (sample.allowed) "${call.name} takes ${sample.words}" else "${call.name} refuses ${sample.words}"
                val note = if (sample.allowed) "${sample.field.name}, the limit itself.${if (call.repeatable) SET_BACK else ""}" else "${sample.field.name}, just outside the rule"
                ask(call, title, note, start + (sample.field.path to sample.value), sample.allowed)
            }
        val plain = ask(call, "${call.name} is answered", start.entries.joinToString { "${it.key}: ${it.value}" }.ifEmpty { "No values" }, start, true)
        val missing =
            call.request.fields.filter { it.rules.required }.map { field ->
                ask(call, "${call.name} without ${field.name} is refused", "The field is required", start - field.path, false)
            }
        return (if (limits.any()) emptyList() else listOf(plain)) + limits + missing
    }

    private fun ask(
        call: Entry,
        title: String,
        note: String,
        values: Map<String, String>,
        allowed: Boolean,
    ) = TestCase(title, note) { session ->
        val payload = payloadOrNull(call, values) ?: return@TestCase Verdict(TestState.SKIPPED, "The type cannot hold it")
        var result: CallResult? = null
        var back: String? = null
        try {
            result = session.call(call, payload)
        } finally {
            // Also when the tests are stopped or the answer is lost: the device may have taken the value all the same.
            if (call.repeatable && result?.outcome != Outcome.REFUSED) back = PutBack(session).surely(call)
        }
        verdictOf(checkNotNull(result), allowed, call.repeatable, back)
    }

    private fun verdictOf(
        result: CallResult,
        allowed: Boolean,
        repeatable: Boolean,
        back: String?,
    ): Verdict {
        if (result.outcome == Outcome.REFUSED) {
            return if (allowed) failed("Refused: ${result.words}") else passed("Refused: ${result.words}")
        }
        val end =
            when {
                !repeatable -> ""
                back == null -> ". The old value could not be set again"
                else -> ". Set back to $back"
            }
        val answered = result.outcome == Outcome.ANSWERED
        val words =
            when {
                !answered -> result.words.replaceFirstChar(Char::uppercase)
                allowed -> "Answered: ${result.words}"
                else -> "Not refused. It answered: ${result.words}"
            }
        return if (answered && allowed && (back != null || !repeatable)) passed(words + end) else failed(words + end)
    }

    private fun unknown(contract: Contract): TestCase {
        val wrong = unknownCall(contract)
        return TestCase("An unknown call is refused", "Calls a name that the device does not serve") { session ->
            if (wrong == null) return@TestCase Verdict(TestState.SKIPPED, "Every name of this contract is a call")
            val result = session.call(wrong, ByteArray(0))
            if (result.outcome == Outcome.REFUSED) passed("Refused: ${result.words}") else failed(result.words.replaceFirstChar(Char::uppercase))
        }
    }

    private fun reconnect(contract: Contract): TestCase? {
        val call = contract.calls.firstOrNull { it.repeatable } ?: contract.calls.firstOrNull() ?: return null
        return TestCase("Works after a reconnect", "Cut, wait, call again") { session ->
            val began = session.elapsedMs()
            session.cut(CUT_MS)
            if (!session.awaitOpen(OPEN_LIMIT_MS)) return@TestCase failed("The session did not open again")
            val open = session.elapsedMs() - began
            if (PutBack(session).once(call) != null) passed("Open again after $open ms, and ${call.name} is answered") else failed("${call.name} has no answer")
        }
    }

    private fun passed(words: String) = Verdict(TestState.PASSED, words)

    private fun failed(words: String) = Verdict(TestState.FAILED, words)
}

/**
 * A call that both sides can name but the device never serves: a topic, asked as if it were a call. A name that the two
 * sides do not share would stop on the phone, because Link checks it before it sends.
 */
internal fun unknownCall(contract: Contract): Entry? =
    contract.topics.firstOrNull()?.let { topic ->
        Entry(
            id = topic.id,
            channel = topic.channel,
            name = "${topic.name}, as a call",
            kind = EntryKind.CALL,
            doc = topic.doc,
            request = topic.request,
            reply = topic.reply,
            deadlineMs = 5000,
            repeatable = false,
            fromDevice = false,
        )
    }
