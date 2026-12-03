package world.taqwa.app.feature.tasbeeh

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import world.taqwa.app.qibla.Haptics
import world.taqwa.app.settings.TasbeehStore
import world.taqwa.app.tasbeeh.TasbeehEngine
import world.taqwa.app.tasbeeh.TasbeehPresets
import world.taqwa.app.tasbeeh.TasbeehState
import kotlin.random.Random
import kotlin.random.nextULong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Counts what the screen would feel, one field per call, so a mapping error cannot hide. */
private class FakeHaptics : Haptics {
    var ticks = 0
    var counts = 0
    var parts = 0
    var sets = 0
    override fun tick() { ticks++ }
    override fun count() { counts++ }
    override fun partComplete() { parts++ }
    override fun setComplete() { sets++ }
}

/**
 * A real [TasbeehStore] over a real DataStore, with the two things the tests need that the store
 * does not expose: how many times it was written, and when a write has actually landed.
 *
 * [writes] moves when `updateData` is *called*, so "no write yet" can be asserted from a
 * virtual-time test without waiting on a file at all; [awaitWrite] then waits for the real write
 * behind it to finish, which is what makes the value readable afterwards.
 */
private class CountingDataStore(private val delegate: DataStore<Preferences>) : DataStore<Preferences> {
    var writes = 0
    private val completed = Channel<Unit>(Channel.UNLIMITED)
    override val data: Flow<Preferences> get() = delegate.data
    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
        writes++
        val result = delegate.updateData(transform)
        completed.send(Unit)
        return result
    }

    /** Suspends until one more write has been written through to the file. */
    suspend fun awaitWrite() { completed.receive() }
}

class TasbeehViewModelTest {

    // The store's writes run on the test's own scheduler (`scope = backgroundScope`), as Android's
    // DataStore testing guidance has it. On its default IO scope a write raced the virtual clock,
    // and a test waiting for the stored value could hang until runTest gave up (seen in CI).
    private fun TestScope.dataStore() = PreferenceDataStoreFactory.createWithPath(scope = backgroundScope) {
        "/tmp/taqwa-tasbeeh-vm-${Random.nextULong()}.preferences_pb".toPath()
    }

    /**
     * The view model's scope is the test's, so the 300 ms debounce runs on virtual time:
     * `advanceTimeBy` is the clock, and no test has to sleep for a third of a second.
     */
    private fun TestScope.viewModel(store: TasbeehStore, haptics: Haptics = FakeHaptics()) =
        TasbeehViewModel(store, haptics, backgroundScope)

    @Test
    fun eachTapEventFiresItsOwnHaptic() = runTest {
        val haptics = FakeHaptics()
        val vm = viewModel(TasbeehStore(dataStore()), haptics)
        runCurrent()

        repeat(32) { vm.tap() }
        assertEquals(32, haptics.counts)
        assertEquals(0, haptics.parts)

        // 33 ends SubhanAllah, and the dhikr on screen becomes Alhamdulillah at the same moment.
        vm.tap()
        assertEquals(1, haptics.parts)
        assertEquals(1, vm.state.value.currentPart)

        repeat(32) { vm.tap() }
        vm.tap()
        assertEquals(2, haptics.parts)
        assertEquals(66, vm.state.value.state.count)
        assertEquals(2, vm.state.value.currentPart)

        repeat(33) { vm.tap() }
        vm.tap()
        assertEquals(1, haptics.sets)
        assertEquals(100, vm.state.value.state.count)

        // The tap that opens the next round is a plain count, not a second celebration.
        val countsBefore = haptics.counts
        vm.tap()
        assertEquals(countsBefore + 1, haptics.counts)
        assertEquals(TasbeehState("after_prayer", 1, 2), vm.state.value.state)
        assertEquals(1, haptics.sets)
        assertEquals(2, haptics.parts)
        // The compass's own call belongs to the compass.
        assertEquals(0, haptics.ticks)
    }

    @Test
    fun aBurstOfTapsIsOneWriteAfterTheDebounce() = runTest {
        val ds = CountingDataStore(dataStore())
        val store = TasbeehStore(ds)
        val vm = viewModel(store)
        runCurrent()
        val before = ds.writes

        repeat(5) { vm.tap() }
        advanceTimeBy(TasbeehViewModel.WRITE_DEBOUNCE_MS - 1)
        runCurrent()
        assertEquals(before, ds.writes, "nothing is written while the taps are still coming")

        advanceTimeBy(2)
        runCurrent()
        assertEquals(before + 1, ds.writes, "five taps, one write")
        ds.awaitWrite()
        assertEquals(TasbeehState("after_prayer", 5, 1), store.stateOf("after_prayer").first())
    }

    @Test
    fun flushWritesWithoutWaitingForTheDebounce() = runTest {
        val ds = CountingDataStore(dataStore())
        val store = TasbeehStore(ds)
        val vm = viewModel(store)
        runCurrent()
        val before = ds.writes

        repeat(3) { vm.tap() }
        vm.flush()
        runCurrent()
        assertEquals(before + 1, ds.writes)
        ds.awaitWrite()
        assertEquals(TasbeehState("after_prayer", 3, 1), store.stateOf("after_prayer").first())

        // The pending debounced write was cancelled by the flush, not left to fire again.
        advanceTimeBy(TasbeehViewModel.WRITE_DEBOUNCE_MS * 2)
        runCurrent()
        assertEquals(before + 1, ds.writes)
    }

    @Test
    fun selectingAPresetRestoresThatPresetsOwnCount() = runTest {
        val store = TasbeehStore(dataStore())
        val vm = viewModel(store)
        runCurrent()

        repeat(4) { vm.tap() }
        vm.select("astaghfirullah")
        assertEquals("astaghfirullah", vm.state.first { it.preset.id == "astaghfirullah" }.preset.id)
        assertEquals(0, vm.state.value.state.count)

        repeat(2) { vm.tap() }
        vm.select("after_prayer")
        assertEquals(4, vm.state.first { it.preset.id == "after_prayer" }.state.count)

        vm.select("astaghfirullah")
        assertEquals(2, vm.state.first { it.preset.id == "astaghfirullah" }.state.count)
        // And the selection itself survives, so the screen opens where it was left.
        assertEquals("astaghfirullah", store.selectedId.first())
    }

    @Test
    fun resetReturnsToZeroAndRoundOneAndWritesAtOnce() = runTest {
        val ds = CountingDataStore(dataStore())
        val store = TasbeehStore(ds)
        val vm = viewModel(store)
        runCurrent()
        val before = ds.writes

        repeat(101) { vm.tap() }
        assertEquals(TasbeehState("after_prayer", 1, 2), vm.state.value.state)
        vm.flush()
        runCurrent()
        ds.awaitWrite()
        assertEquals(TasbeehState("after_prayer", 1, 2), store.stateOf("after_prayer").first())

        vm.reset()
        assertEquals(TasbeehState("after_prayer", 0, 1), vm.state.value.state)
        runCurrent()
        ds.awaitWrite()
        assertEquals(TasbeehState("after_prayer", 0, 1), store.stateOf("after_prayer").first())
        assertEquals(2, ds.writes - before, "reset writes at once rather than waiting 300 ms")
    }

    @Test
    fun aCustomPhraseIsAddedSelectedAndDeleted() = runTest {
        val store = TasbeehStore(dataStore()) { 4_242L }
        val vm = viewModel(store)
        runCurrent()

        vm.addCustom("يا لطيف", 40)
        val added = vm.state.first { it.preset.custom }
        assertEquals("custom_4242", added.preset.id)
        assertEquals(40, added.preset.total)
        assertEquals(listOf("custom_4242"), added.custom.map { it.id })
        assertTrue(added.presets.last().custom, "the reader's own phrase comes after the built-ins")

        repeat(3) { vm.tap() }
        vm.removeCustom("custom_4242")
        val after = vm.state.first { !it.preset.custom }
        // Deleting the phrase on screen falls back to the default preset, and its count goes too.
        assertEquals("after_prayer", after.preset.id)
        assertEquals(emptyList(), after.custom)
        assertEquals(emptyList(), store.customPresets.first())
        assertEquals(TasbeehState("custom_4242", 0, 1), store.stateOf("custom_4242").first())
    }

    /**
     * The sheet on an existing phrase is an edit, not only a delete: the phrase and the target
     * both come back changed, and the count is clamped where a lowered target has overtaken it —
     * 8 against a new target of 5 reads 5 of 5, complete.
     */
    @Test
    fun editingTheSelectedCustomRerendersItsPhraseAndTarget() = runTest {
        val store = TasbeehStore(dataStore()) { 4_242L }
        val vm = viewModel(store)
        runCurrent()

        vm.addCustom("La hawla", 10)
        vm.state.first { it.preset.id == "custom_4242" }
        repeat(8) { vm.tap() }

        vm.updateCustom("custom_4242", "La hawla wa la quwwata", 5)
        val edited = vm.state.first { it.preset.total == 5 }

        assertEquals("custom_4242", edited.preset.id, "the id, and so the chip's place, is kept")
        assertEquals("La hawla wa la quwwata", edited.preset.parts.first().dhikr.arabic)
        assertEquals(5, edited.state.count, "the count is clamped to the target it now exceeds")
        assertEquals(1f, edited.progress, "5 of 5 is a closed ring")
        assertEquals(listOf("La hawla wa la quwwata"), edited.custom.map { it.parts.first().dhikr.arabic })
        // And the clamp reached disk, not only the screen.
        assertEquals(TasbeehState("custom_4242", 5, 1), store.stateOf("custom_4242").first { it.count == 5 })
    }

    /**
     * Editing a phrase that is not the one being counted must leave the counting alone: the chip
     * row is re-read, the selection and its count are not touched, and the pending taps still
     * reach disk — the same contract [removingACustomWritesThePendingCountFirst] holds a delete to.
     */
    @Test
    fun editingACustomThatIsNotSelectedLeavesTheSelectionAlone() = runTest {
        var stamp = 4_242L
        val store = TasbeehStore(dataStore()) { stamp++ }
        val vm = viewModel(store)
        runCurrent()

        vm.addCustom("first", 40)
        vm.state.first { it.preset.id == "custom_4242" }
        vm.addCustom("second", 40)
        vm.state.first { it.preset.id == "custom_4243" }

        repeat(3) { vm.tap() }
        vm.updateCustom("custom_4242", "first, rewritten", 3)
        runCurrent()

        val after = vm.state.first { it.custom.first().parts.first().dhikr.arabic == "first, rewritten" }
        assertEquals("custom_4243", after.preset.id, "the selection is untouched")
        assertEquals(3, after.state.count)
        assertEquals(40, after.preset.total, "and so is the target it is being counted against")
        assertEquals(listOf("custom_4242", "custom_4243"), after.custom.map { it.id })
        assertEquals(
            TasbeehState("custom_4243", 3, 1),
            store.stateOf("custom_4243").first { it.count == 3 },
            "the three taps reach disk rather than being cancelled by the edit",
        )
    }

    /**
     * A chip tap and a page tap land within the same 300 ms more often than not. The switch used
     * to share its job slot with the debounced write, so the tap's `scheduleWrite` cancelled the
     * switch outright — between saving the old count and selecting the new preset — and the chip
     * quietly did nothing.
     */
    @Test
    fun aTapDuringAPresetSwitchDoesNotCancelTheSwitch() = runTest {
        val store = TasbeehStore(dataStore())
        val vm = viewModel(store)
        runCurrent()

        vm.select("astaghfirullah")
        // The switch is still in flight — its coroutine has not run yet.
        vm.tap()
        runCurrent()

        // It survives the tap and lands: the tap counted against the preset still on screen.
        assertEquals(0, vm.state.first { it.preset.id == "astaghfirullah" }.state.count)
        assertEquals("astaghfirullah", store.selectedId.first())

        vm.tap()
        assertEquals("astaghfirullah", vm.state.value.preset.id)
        assertEquals(1, vm.state.value.state.count)
    }

    /**
     * Deleting a phrase that is not the one being counted must not take the pending count with
     * it: `removeCustom` writes what is on screen before it removes anything, exactly as a chip
     * switch writes the preset it leaves.
     */
    @Test
    fun removingACustomWritesThePendingCountFirst() = runTest {
        var stamp = 4_242L
        val store = TasbeehStore(dataStore()) { stamp++ }
        val vm = viewModel(store)
        runCurrent()

        vm.addCustom("يا لطيف", 40)
        vm.state.first { it.preset.id == "custom_4242" }
        vm.addCustom("يا رحيم", 40)
        vm.state.first { it.preset.id == "custom_4243" }

        repeat(3) { vm.tap() }
        // The debounced write is still pending, and the phrase going is not the one on screen.
        vm.removeCustom("custom_4242")
        runCurrent()

        assertEquals(
            TasbeehState("custom_4243", 3, 1),
            store.stateOf("custom_4243").first { it.count == 3 },
            "the three taps reach disk rather than being cancelled by the delete",
        )
        assertEquals(listOf("custom_4243"), vm.state.first { it.custom.size == 1 }.custom.map { it.id })
        assertEquals("custom_4243", vm.state.value.preset.id)
    }

    /**
     * SubhanAllah's target went from 33 to 100. Someone who left it at 20 of 33 keeps the twenty
     * taps they made: the count is stored per preset and the target is not stored at all, so the
     * same state reads as 20 of 100 and the ring is a fifth full rather than most of the way round.
     */
    @Test
    fun aCountStoredUnderTheOldThirtyThreeReopensAgainstTheHundred() = runTest {
        val store = TasbeehStore(dataStore())
        store.select("subhanallah")
        store.save(TasbeehState("subhanallah", 20, 1))

        val vm = viewModel(store)
        runCurrent()

        val opened = vm.state.first { it.preset.id == "subhanallah" }
        assertEquals(20, opened.count, "the taps already made are not touched")
        assertEquals(100, opened.preset.total)
        assertEquals(0.2f, opened.progress, absoluteTolerance = 1e-6f)
    }

    /**
     * The other direction, which the built-ins can no longer produce but a shrinking target could:
     * a count past its total reads as a finished set rather than as a ring drawn past itself.
     */
    @Test
    fun aStoredCountAboveItsTargetIsClampedToTheTarget() {
        val preset = TasbeehPresets.custom("custom_1", "ya latif", 5)
        val ui = TasbeehUiState(preset, TasbeehState("custom_1", 9, 1))
        assertEquals(9, ui.state.count, "what is stored is left alone")
        assertEquals(5, ui.count, "what is shown is the target")
        assertEquals(1f, ui.progress, absoluteTolerance = 1e-6f)
    }

    /**
     * The stored selection can outlive the phrase it names — a delete from the widget, a
     * half-written file. The screen opens on the default instead of throwing on the read.
     */
    @Test
    fun aStoredSelectionOfAMissingCustomFallsBackToTheDefault() = runTest {
        val store = TasbeehStore(dataStore())
        store.select("custom_9999")
        store.save(TasbeehState("after_prayer", 7, 1))

        val vm = viewModel(store)
        runCurrent()

        // The fallback brings its own stored count with it, so the read plainly completed.
        assertEquals(TasbeehState("after_prayer", 7, 1), vm.state.first { it.state.count == 7 }.state)
        assertEquals("after_prayer", vm.state.value.preset.id)
        assertTrue(vm.state.value.custom.isEmpty())
    }

    /**
     * A finished set used to sit at 100 until the next tap took it to 1 of the next round. Now the
     * hundred is held just long enough to be seen and felt, then the counter rolls over to 0 of
     * round 2 by itself — and that reaches disk, so a kill during the next minute cannot bring
     * the hundred back.
     */
    @Test
    fun aCompletedSetRollsOverToZeroOfTheNextRoundOnItsOwn() = runTest {
        val haptics = FakeHaptics()
        val ds = CountingDataStore(dataStore())
        val store = TasbeehStore(ds)
        val vm = viewModel(store, haptics)
        runCurrent()

        repeat(100) { vm.tap() }
        assertEquals(TasbeehState("after_prayer", 100, 1), vm.state.value.state)
        assertEquals(1, haptics.sets)

        advanceTimeBy(TasbeehViewModel.SET_COMPLETE_HOLD_MS - 1)
        runCurrent()
        assertEquals(100, vm.state.value.state.count, "the hundred is held long enough to be seen")

        advanceTimeBy(2)
        runCurrent()
        assertEquals(TasbeehState("after_prayer", 0, 2), vm.state.value.state)
        assertEquals(0f, vm.state.value.progress)
        // Rolling over is not a count: no haptic of any kind.
        assertEquals(100, haptics.counts + haptics.parts + haptics.sets)

        // The write is real disk I/O: wait for the value, not for a write count — the debounce's
        // own write from 300 ms after the hundredth tap is in flight too.
        assertEquals(TasbeehState("after_prayer", 0, 2), store.stateOf("after_prayer").first { it.round == 2 })
    }

    /**
     * Someone who keeps going straight through the hundred gets what they always got: the tap
     * opens round 2 at 1. The pending rollover must not then land on top and wipe that 1 to 0.
     */
    @Test
    fun aTapDuringTheHoldOpensTheNextRoundAtOneAndCancelsTheRollover() = runTest {
        val vm = viewModel(TasbeehStore(dataStore()))
        runCurrent()

        repeat(100) { vm.tap() }
        advanceTimeBy(TasbeehViewModel.SET_COMPLETE_HOLD_MS / 2)
        vm.tap()
        assertEquals(TasbeehState("after_prayer", 1, 2), vm.state.value.state)

        advanceTimeBy(TasbeehViewModel.SET_COMPLETE_HOLD_MS * 2)
        runCurrent()
        assertEquals(TasbeehState("after_prayer", 1, 2), vm.state.value.state)
    }

    /**
     * The rollover as a screen reader hears it (accessibility round 2, spec §1): the hundredth tap
     * is the set's end; the hold's own rollover a second later is a new round, whose sentence
     * repeats the completion, so the first sentence being cut loses nothing; and a tap inside the
     * hold is a plain count, with no rollover landing after it.
     */
    @Test
    fun theRolloverIsHeardAsANewRoundAndATapThroughItAsACount() = runTest {
        val vm = viewModel(TasbeehStore(dataStore()))
        runCurrent()
        fun moment() = vm.state.value.let { countMoment(it.count, it.state.round, TasbeehEngine.partEnds(it.preset)) }

        repeat(100) { vm.tap() }
        assertEquals(CountMoment.SetDone, moment())
        advanceTimeBy(TasbeehViewModel.SET_COMPLETE_HOLD_MS + 1)
        runCurrent()
        assertEquals(CountMoment.NewRound, moment())

        repeat(100) { vm.tap() }
        assertEquals(CountMoment.SetDone, moment())
        advanceTimeBy(TasbeehViewModel.SET_COMPLETE_HOLD_MS / 2)
        vm.tap()
        assertEquals(CountMoment.Plain, moment())
        advanceTimeBy(TasbeehViewModel.SET_COMPLETE_HOLD_MS * 2)
        runCurrent()
        assertEquals(CountMoment.Plain, moment(), "no rollover lands on a tap through the hold")
    }

    /** Leaving on the hundred stores the round it was about to open, not the hundred itself. */
    @Test
    fun leavingDuringTheHoldStoresZeroOfTheNextRound() = runTest {
        val ds = CountingDataStore(dataStore())
        val store = TasbeehStore(ds)
        val vm = viewModel(store)
        runCurrent()

        repeat(100) { vm.tap() }
        vm.flush()
        runCurrent()
        assertEquals(TasbeehState("after_prayer", 0, 2), vm.state.value.state)
        ds.awaitWrite()
        assertEquals(TasbeehState("after_prayer", 0, 2), store.stateOf("after_prayer").first())

        // The rollover already happened; its timer must not fire a second one.
        advanceTimeBy(TasbeehViewModel.SET_COMPLETE_HOLD_MS * 2)
        runCurrent()
        assertEquals(TasbeehState("after_prayer", 0, 2), vm.state.value.state)
    }

    /** The same for a chip switch: the preset left on its hundred comes back at 0 of round 2. */
    @Test
    fun switchingChipsDuringTheHoldStoresZeroOfTheNextRound() = runTest {
        val store = TasbeehStore(dataStore())
        val vm = viewModel(store)
        runCurrent()

        repeat(100) { vm.tap() }
        vm.select("astaghfirullah")
        vm.state.first { it.preset.id == "astaghfirullah" }
        assertEquals(TasbeehState("after_prayer", 0, 2), store.stateOf("after_prayer").first())

        vm.select("after_prayer")
        assertEquals(TasbeehState("after_prayer", 0, 2), vm.state.first { it.preset.id == "after_prayer" }.state)
    }

    /**
     * A hundred can still be on disk — written by the debounce 300 ms after the last tap, and the
     * process gone before the hold ended, or left there by a build from before the rollover. It
     * opens as the hundred it was and then rolls over exactly as a fresh one does.
     */
    @Test
    fun aStoredCompletedSetRollsOverAfterTheScreenOpens() = runTest {
        val store = TasbeehStore(dataStore())
        store.save(TasbeehState("after_prayer", 100, 3))
        val vm = viewModel(store)
        // The read is real disk I/O, so wait for it rather than for the dispatcher.
        assertEquals(TasbeehState("after_prayer", 100, 3), vm.state.first { it.state.count == 100 }.state)

        advanceTimeBy(TasbeehViewModel.SET_COMPLETE_HOLD_MS + 1)
        runCurrent()
        assertEquals(TasbeehState("after_prayer", 0, 4), vm.state.value.state)
        assertEquals(TasbeehState("after_prayer", 0, 4), store.stateOf("after_prayer").first { it.round == 4 })
    }

    /** Reset inside the hold means round 1, and the hold must not then open round 2 on top. */
    @Test
    fun resetDuringTheHoldStaysAtRoundOne() = runTest {
        val vm = viewModel(TasbeehStore(dataStore()))
        runCurrent()

        repeat(100) { vm.tap() }
        vm.reset()
        assertEquals(TasbeehState("after_prayer", 0, 1), vm.state.value.state)

        advanceTimeBy(TasbeehViewModel.SET_COMPLETE_HOLD_MS * 2)
        runCurrent()
        assertEquals(TasbeehState("after_prayer", 0, 1), vm.state.value.state)
    }

    /**
     * The custom edits write the preset on screen before they touch anything, as a chip switch
     * does; deleting some other phrase mid-hold stores the hundred as 0 of the next round too.
     */
    @Test
    fun deletingAnotherPhraseDuringTheHoldStoresZeroOfTheNextRound() = runTest {
        val store = TasbeehStore(dataStore()) { 4_242L }
        val vm = viewModel(store)
        runCurrent()

        vm.addCustom("يا لطيف", 40)
        vm.state.first { it.preset.id == "custom_4242" }
        vm.select("after_prayer")
        vm.state.first { it.preset.id == "after_prayer" }

        repeat(100) { vm.tap() }
        vm.removeCustom("custom_4242")
        vm.state.first { it.custom.isEmpty() }

        assertEquals(TasbeehState("after_prayer", 0, 2), vm.state.value.state)
        assertEquals(TasbeehState("after_prayer", 0, 2), store.stateOf("after_prayer").first { it.round == 2 })
    }

    /**
     * A chip can hold a stored hundred exactly as the screen can open on one (a build from before
     * the rollover left it there). Switching to it shows the hundred and then rolls it over after
     * the same hold, rather than leaving it to sit until tapped.
     */
    @Test
    fun switchingToAChipStoredOnItsHundredRollsItOver() = runTest {
        val store = TasbeehStore(dataStore())
        store.save(TasbeehState("astaghfirullah", 100, 1))
        val vm = viewModel(store)
        runCurrent()

        vm.select("astaghfirullah")
        assertEquals(100, vm.state.first { it.preset.id == "astaghfirullah" }.state.count)

        advanceTimeBy(TasbeehViewModel.SET_COMPLETE_HOLD_MS + 1)
        runCurrent()
        assertEquals(TasbeehState("astaghfirullah", 0, 2), vm.state.value.state)
    }

    /**
     * The hold's coroutine has no suspension point after its delay, so a tap or a chip switch
     * landing in that same instant cannot cancel it. The rollover therefore has to do nothing on
     * anything that is not a completed set: a 1 of round 2 stays a 1, and only a hundred moves.
     */
    @Test
    fun rollingOverLeavesAnythingButACompletedSetAlone() {
        val preset = TasbeehPresets.default
        assertEquals(
            TasbeehState("after_prayer", 0, 2),
            TasbeehUiState(preset, TasbeehState("after_prayer", 100, 1)).rolledOver().state,
        )
        val midRound = TasbeehUiState(preset, TasbeehState("after_prayer", 1, 2))
        assertEquals(midRound, midRound.rolledOver())
        val fresh = TasbeehUiState(preset, TasbeehState("after_prayer", 0, 1))
        assertEquals(fresh, fresh.rolledOver())
    }

    /**
     * The watch carries the reader's own phrases (plan 2 Task 4), so a phrase added, edited or
     * deleted asks it for a new feed, once each. Counting, switching chips and resetting change no
     * phrase and ask nothing.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun addingEditingOrRemovingAPhraseTellsTheWatch() = runTest {
        var told = 0
        val store = TasbeehStore(dataStore()) { 4_242L }
        val vm = TasbeehViewModel(store, FakeHaptics(), backgroundScope, onPhrasesChanged = { told++ })
        runCurrent()

        vm.addCustom("يا لطيف", 40)
        vm.state.first { it.preset.id == "custom_4242" }
        runCurrent()
        assertEquals(1, told)

        repeat(3) { vm.tap() }
        vm.select("subhanallah")
        vm.state.first { it.preset.id == "subhanallah" }
        vm.reset()
        vm.flush()
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(1, told, "counting, switching and resetting change no phrase")

        vm.updateCustom("custom_4242", "يا لطيف يا خبير", 33)
        vm.state.first { it.custom.single().total == 33 }
        runCurrent()
        assertEquals(2, told)

        vm.removeCustom("custom_4242")
        vm.state.first { it.custom.isEmpty() }
        runCurrent()
        assertEquals(3, told)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun theWatchIsToldAfterTheChipIsShown() = runTest {
        val seen = mutableListOf<List<String>>()
        val store = TasbeehStore(dataStore()) { 4_242L }
        lateinit var vm: TasbeehViewModel
        vm = TasbeehViewModel(
            store,
            FakeHaptics(),
            backgroundScope,
            onPhrasesChanged = { seen += vm.state.value.custom.map { it.parts.first().dhikr.arabic } },
        )
        runCurrent()

        vm.addCustom("يا لطيف", 40)
        vm.state.first { it.custom.isNotEmpty() }
        runCurrent()
        vm.updateCustom("custom_4242", "يا لطيف يا خبير", 33)
        vm.state.first { it.custom.single().total == 33 }
        runCurrent()
        vm.removeCustom("custom_4242")
        vm.state.first { it.custom.isEmpty() }
        runCurrent()

        assertEquals(listOf(listOf("يا لطيف"), listOf("يا لطيف يا خبير"), emptyList()), seen)
    }
}
