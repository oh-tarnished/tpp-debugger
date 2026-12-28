package dev.tpp.debugger.engine.tests

import dev.tpp.debugger.engine.session.DebugSession

/** How a test stands. */
enum class TestState {
    /** Its turn has not come. */
    WAITING,

    /** It runs now. */
    RUNNING,

    /** The device did what the contract says. */
    PASSED,

    /** It did something else. */
    FAILED,

    /** It cannot be tested with this contract. */
    SKIPPED,
}

/** How a test ended, with [words] for a person. */
class Verdict(
    val state: TestState,
    val words: String,
)

/** One test: [title] is what must be true, [note] is what is sent. */
class TestCase(
    val title: String,
    val note: String,
    internal val run: suspend (DebugSession) -> Verdict,
)

/** A test as the list shows it: [note] is what is sent, then what happened. */
data class TestLine(
    val title: String,
    val note: String,
    val state: TestState,
)
