package dev.tpp.debugger

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.tpp.debugger.model.BUILT_IN
import dev.tpp.debugger.model.ContractDraft
import dev.tpp.debugger.model.ContractPart
import dev.tpp.debugger.model.Contracts
import dev.tpp.debugger.model.DraftView
import dev.tpp.debugger.screens.AddContractActions
import dev.tpp.debugger.screens.AddContractScreen
import dev.tpp.debugger.screens.TestsScreen
import dev.tpp.debugger.theme.DebuggerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the app does with the files of a contract that a person chooses. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h892dp-xhdpi")
class ContractsTest {
    /** Holds the screens. */
    @get:Rule
    val rule = createComposeRule()

    private val app: Application = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val contracts = Contracts(app, scope)
    private val draft = ContractDraft(app, scope, contracts)

    /** Stops the work. */
    @After
    fun stop(): Unit = scope.cancel()

    private fun <T> StateFlow<T>.wait(fits: (T) -> Boolean): T = runBlocking { withTimeout(20_000) { first(fits) } }

    private fun choose(
        part: ContractPart,
        bytes: ByteArray,
    ): DraftView {
        val file = File(app.cacheDir, part.name).apply { writeBytes(bytes) }
        draft.choose(part, Uri.fromFile(file))
        return draft.view.wait { !it.busy && part in it.files && (it.files.size < 2 || it.contract != null || it.problem != null) }
    }

    @Test
    fun aContractIsKeptFoundAgainAndDeleted() {
        contracts.known.wait { it.ready }
        assertNull(choose(ContractPart.DESCRIPTORS, Fixtures.file("two.binpb")).contract)
        val good = assertNotNull(choose(ContractPart.NUMBERS, Fixtures.file("two.link.json")).contract)
        draft.keep {}
        assertEquals(good.id, contracts.known.wait { it.own.isNotEmpty() }.own.single().contract?.id)
        val later = Contracts(app, scope)
        val found = later.known.wait { it.ready }
        assertEquals(BUILT_IN.size + 1, found.all.size)
        assertEquals("device.proto and thermo.proto", found.find(good.id)?.source)
        val own = found.own.single()
        runBlocking { later.delete(own) }
        assertFalse(own.folder.exists())
        assertEquals(BUILT_IN, later.known.value.all)
    }

    @Test
    fun theSameServiceReplacesItself() {
        contracts.known.wait { it.ready }
        repeat(2) { runBlocking { contracts.add(Fixtures.file("two.binpb"), Fixtures.file("two.link.json")) } }
        assertEquals(1, contracts.known.value.own.size)
    }

    @Test
    fun aProblemKeepsNothing() {
        choose(ContractPart.DESCRIPTORS, Fixtures.file("two.link.json"))
        val view = choose(ContractPart.NUMBERS, Fixtures.file("two.link.json"))
        assertNull(view.contract)
        assertTrue("cannot be read" in view.problem!!)
        assertTrue(contracts.known.wait { it.ready }.own.isEmpty())
    }

    @Test
    fun aHugeFileIsNotReadToItsEnd() {
        val view = choose(ContractPart.NUMBERS, ByteArray(ContractPart.NUMBERS.limit + 500_000))
        assertEquals(ContractPart.NUMBERS.limit + 1, view.files.getValue(ContractPart.NUMBERS).bytes.size)
        val both = choose(ContractPart.DESCRIPTORS, Fixtures.file("two.binpb"))
        assertTrue("larger than 1 MB" in both.problem!!)
    }

    @Test
    fun aFileThatCannotBeOpenedSaysSo() {
        draft.choose(ContractPart.NUMBERS, Uri.fromFile(File(app.cacheDir, "nothing")))
        assertEquals("Android could not open this file. Choose it again.", draft.view.wait { it.problem != null }.problem)
        assertFalse(draft.view.value.busy)
    }

    @Test
    fun filesThatWereDamagedLaterAreShownAndCanBeDeleted() {
        contracts.known.wait { it.ready }
        runBlocking { contracts.add(Fixtures.file("two.binpb"), Fixtures.file("two.link.json")) }
        val folder = contracts.known.value.own.single().folder
        File(folder, "contract.link.json").writeText("{")
        val broken = Contracts(app, scope).known.wait { it.ready }.own.single()
        assertNull(broken.contract)
        assertNotNull(broken.problem)
        runBlocking { contracts.delete(broken) }
        assertFalse(folder.exists())
    }

    @Test
    fun onlyACheckedContractCanBeKept() {
        var kept = 0
        val shown = mutableStateOf(DraftView(problem = "The two files are not from the same .proto."))
        rule.setContent { DebuggerTheme { AddContractScreen(shown.value, false, AddContractActions(keep = { kept++ })) } }
        rule.onNodeWithText("The two files are not from the same .proto.", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("Keep this contract").assertIsNotEnabled()
        shown.value = DraftView(contract = Fixtures.twoServices())
        rule.onNodeWithText("1 topic, 3 calls", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("Keep this contract").assertIsEnabled().performClick()
        assertEquals(1, kept)
    }

    @Test
    fun theTestsOfAnAddedContractAskFirst() {
        var runs = 0
        rule.setContent { DebuggerTheme { TestsScreen(Fixtures.view(Fixtures.twoServices(), events = emptyList()), {}, { runs++ }) } }
        rule.onNodeWithText("Run all tests").performClick()
        assertEquals(0, runs)
        rule.onNodeWithText("The tests make these calls", substring = true).assertExists()
        rule.onNodeWithText("Run them").performClick()
        assertEquals(1, runs)
    }
}
