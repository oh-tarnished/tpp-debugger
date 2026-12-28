package dev.tpp.debugger.engine.health

import dev.tpp.debugger.engine.log.Counts
import dev.tpp.debugger.engine.log.EventKind
import dev.tpp.debugger.engine.log.LogEvent
import dev.tpp.debugger.engine.log.SILENCE
import dev.tpp.debugger.engine.log.Tone
import dev.tpp.debugger.engine.session.ProblemKind
import dev.tpp.debugger.engine.session.Status
import dev.tpp.debugger.engine.wire.Way

private const val BARS = 24
private const val BAR_MS = 2500L
private const val RECENT_MS = 120_000L
private const val PATIENCE_MS = 8000L
private const val MANY_REPEATS = 10

/** One bar of the chart: [messages] arrived in its 2.5 seconds; [bad] when something was wrong then. */
data class Bar(
    val messages: Int,
    val bad: Boolean,
)

/**
 * The health of a session in one look.
 *
 * @property title the verdict
 * @property why one sentence about it
 * @property problem the event to look at, or null
 * @property diagnose whether the Diagnose screen can help
 * @property bars the last minute, oldest first
 * @property calls the calls that were answered
 */
data class Health(
    val title: String,
    val why: String,
    val problem: Long?,
    val diagnose: Boolean,
    val bars: List<Bar>,
    val calls: Int,
) {
    /** Makes the verdict. */
    companion object {
        /** The health at [now], from everything that is known. */
        fun of(
            events: List<LogEvent>,
            counts: Counts,
            status: Status,
            now: Long,
        ): Health {
            val problem = events.lastOrNull { it.tone == Tone.BAD && !it.onPurpose && now - it.atMs < RECENT_MS }
            val (title, why) = verdict(problem, counts, status, now)
            return Health(
                title = title,
                why = why,
                problem = problem?.id,
                diagnose = status is Status.Failed,
                bars = bars(events, now),
                calls = events.count { it.kind == EventKind.CALL && it.tone == Tone.GOOD && it.way == Way.RECEIVED },
            )
        }

        private fun verdict(
            problem: LogEvent?,
            counts: Counts,
            status: Status,
            now: Long,
        ): Pair<String, String> =
            when (status) {
                is Status.Failed ->
                    if (status.problem.kind == ProblemKind.OLD_PAIRING) {
                        "The device has forgotten this phone" to "The phone still has an old key for it."
                    } else if (status.problem.kind == ProblemKind.CABLE) {
                        "The board is gone" to status.problem.message.orEmpty()
                    } else {
                        "It did not connect" to status.problem.message.orEmpty()
                    }
                is Status.Refused -> (if (status.aboutKey) "The link cannot be protected" else "The two sides do not fit") to "${status.why}."
                Status.Ended -> "Disconnected" to "You ended this session. What it recorded is still here."
                is Status.Connecting -> waiting(status, now)
                is Status.Open -> open(problem, counts, status)
            }

        private fun waiting(
            status: Status.Connecting,
            now: Long,
        ): Pair<String, String> =
            when {
                status.lostBefore -> "The connection is gone" to "The app keeps trying. Is the device on, and close?"
                now - status.sinceMs > PATIENCE_MS -> "Nobody answers" to "The app keeps trying. Check that the device is on and that the address is right."
                else -> "Connecting" to "Waiting for the first answer."
            }

        private fun open(
            problem: LogEvent?,
            counts: Counts,
            status: Status.Open,
        ): Pair<String, String> =
            when {
                !status.sameContract -> "The contracts differ" to "The device was built with another contract, so calls may not work. Open Discover and choose the one that fits the device."
                problem?.name == SILENCE -> "It went silent" to "${problem.says}."
                problem?.way == Way.RECEIVED && problem.kind == EventKind.CALL -> "${problem.name} was refused" to "The device says: ${problem.says.removePrefix("Refused: ")}."
                problem != null -> "Something went wrong" to "${problem.name}: ${problem.says}."
                counts.again >= MANY_REPEATS && counts.again * 10 > counts.received + counts.sent ->
                    "Many messages are sent again" to "${counts.again} packets went out more than once. The connection is weak."
                counts.received + counts.sent == 0 -> "Connected" to "The session is open. Nothing was sent yet."
                counts.received == 0 -> "No problems found" to "Nothing arrived yet."
                else -> "No problems found" to "Messages arrive, and nothing was refused in the last two minutes."
            }

        private fun bars(
            events: List<LogEvent>,
            now: Long,
        ): List<Bar> {
            val first = now - BARS * BAR_MS
            val messages = IntArray(BARS)
            val bad = BooleanArray(BARS)
            for (event in events) {
                val at = ((event.atMs - first) / BAR_MS).toInt()
                if (event.atMs < first || at >= BARS) continue
                if (event.way == Way.RECEIVED && event.kind != EventKind.SESSION) messages[at]++
                if (event.tone == Tone.BAD && !event.onPurpose) bad[at] = true
            }
            return List(BARS) { Bar(messages[it], bad[it]) }
        }
    }
}
