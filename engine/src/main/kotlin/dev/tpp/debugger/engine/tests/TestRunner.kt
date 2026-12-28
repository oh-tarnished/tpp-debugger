package dev.tpp.debugger.engine.tests

import dev.tpp.debugger.engine.session.DebugSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Runs the tests of a session one after the other. */
class TestRunner(
    private val session: DebugSession,
) {
    private val cases = TestPlan.of(session.contract)
    private val linesNow = MutableStateFlow(waiting())

    /** Every test and how it stands. */
    val lines: StateFlow<List<TestLine>> = linesNow

    /** Runs all tests. Cancel the coroutine to stop: the tests that did not run wait again. */
    suspend fun run() {
        linesNow.value = waiting()
        session.tracker.onPurpose = true
        try {
            cases.forEachIndexed { at, case ->
                show(at, TestState.RUNNING, case.note)
                val verdict = case.run(session)
                show(at, verdict.state, verdict.words)
            }
        } finally {
            session.tracker.onPurpose = false
            linesNow.value = linesNow.value.map { if (it.state == TestState.RUNNING) it.copy(state = TestState.WAITING) else it }
        }
    }

    private fun waiting() = cases.map { TestLine(it.title, it.note, TestState.WAITING) }

    private fun show(
        at: Int,
        state: TestState,
        note: String,
    ) {
        linesNow.value = linesNow.value.mapIndexed { i, line -> if (i == at) line.copy(state = state, note = note) else line }
    }
}
