package world.taqwa.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import world.taqwa.app.adhkar.AdhkarCatalogue
import world.taqwa.app.adhkar.AdhkarSet
import world.taqwa.app.design.KeepScreenOn
import world.taqwa.app.design.keepScreenOnUntilIdle
import world.taqwa.app.di.AppContainer
import world.taqwa.app.domain.GeoLocation
import world.taqwa.app.domain.NotificationSettings
import world.taqwa.app.feature.adhkar.AdhkarReadingSheet
import world.taqwa.app.feature.adhkar.AdhkarScreen
import world.taqwa.app.feature.adhkar.AdhkarViewModel
import world.taqwa.app.feature.adhkar.recited
import world.taqwa.app.feature.qibla.QiblaScreen
import world.taqwa.app.feature.qibla.QiblaViewModel
import world.taqwa.app.feature.qibla.keepsScreenOn
import world.taqwa.app.feature.recitation.rememberSurahName
import world.taqwa.app.feature.tasbeeh.TasbeehScreen
import world.taqwa.app.feature.tasbeeh.TasbeehViewModel
import world.taqwa.app.feature.prayer.FollowWatchCard
import world.taqwa.app.feature.prayer.HomeWatchCard
import world.taqwa.app.feature.prayer.PrayerScreen
import world.taqwa.app.feature.prayer.PrayerUiState
import world.taqwa.app.feature.prayer.PrayerViewModel
import world.taqwa.app.feature.prayer.OneTimeCardSession
import world.taqwa.app.feature.prayer.clockSetByHand
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.PlatformFormat
import world.taqwa.app.i18n.uiLanguage
import world.taqwa.app.location.LocationPermission
import world.taqwa.app.nav.Navigator
import world.taqwa.app.nav.Screen
import world.taqwa.app.notifications.adhkarNotificationId
import world.taqwa.app.notifications.openAppSettings
import world.taqwa.app.notifications.requestExactAlarmAccess
import world.taqwa.app.qibla.createCompassSource
import world.taqwa.app.qibla.createHaptics
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.adhkar_evening
import world.taqwa.app.resources.adhkar_morning
import world.taqwa.app.settings.SettingsRepository
import world.taqwa.app.watchfeed.WatchSyncReason
import kotlin.time.Clock

@Composable
internal fun PrayerRoute(
    languageTag: String,
    container: AppContainer,
    settings: SettingsRepository,
    platformFormat: PlatformFormat,
    useGpsFix: () -> Unit,
    navigator: Navigator,
    notificationSettingsState: State<NotificationSettings>,
    exactAlarmsAllowedState: State<Boolean>,
    /** Home's watch card, held by App for the app's composition and read here while Home is in front. */
    watchCard: HomeWatchCard,
) {
    val notificationSettings by notificationSettingsState
    val exactAlarmsAllowed by exactAlarmsAllowedState
    // The last state this screen showed, carried across the view-model
    // swap below. Plain `remember`, so a language change — which does not
    // recreate the composition — leaves it standing.
    val lastState = remember { mutableStateOf<PrayerUiState>(PrayerUiState.Loading) }
    // Rebuilt when the language changes, with a format that reports the
    // new one, because the header's city name, the Hijri and Gregorian
    // dates and the high-latitude note all read their language from it.
    // The cost is one extra widget-mirror write per language change.
    val viewModel = remember(languageTag) {
        PrayerViewModel(
            engine = container.prayerTimesEngine,
            settings = settings,
            locationOf = { settings.location.first() },
            now = { Clock.System.now() },
            // For the header's city name in the reader's language, and
            // for the one-time backfill of a location saved without an id.
            cityRepository = container.cityRepository,
            format = platformFormat,
            // A backfilled country or region can change the timetable (ruling R53).
            onLocationBackfilled = { refreshForNewTimes(container, settings) },
            // A language change swaps the view model; without this the
            // new one would start at Loading and blank the whole screen
            // until its first refresh landed.
            initialState = lastState.value,
            clockSetByHand = ::clockSetByHand,
            // The process's own: an answered card keeps the other one
            // away until the next launch, across a language change too.
            cardSession = OneTimeCardSession.process,
        )
    }
    // Gated on the *lifecycle*, not just composition: leaving the Prayer screen for another
    // tab cancels this via composition alone, but the activity being merely
    // stopped (screen off, Home pressed) does not tear down the composable —
    // it stays composed and a plain LaunchedEffect would keep ticking, writing
    // the widget mirror once or more a minute, for as long as the process lives.
    // repeatOnLifecycle suspends the block on STOP and restarts it on the next
    // START, so the tick truly runs only while the Prayer screen is showing.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.tickWhileActive()
        }
    }
    val state by viewModel.state.collectAsState()
    SideEffect { lastState.value = state }
    val scope = rememberCoroutineScope()

    // "No location yet" sends someone to the system's settings (see PrayerScreen), so coming back
    // with location allowed has to be enough: the fix is fetched on every return while there is
    // still no place, and on arriving here with access already granted but no fix yet.
    val needsLocation = state is PrayerUiState.NeedsLocation
    LaunchedEffect(needsLocation, lifecycleOwner) {
        if (!needsLocation) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (container.locationRepository.permission() == LocationPermission.GRANTED) useGpsFix()
        }
    }

    // Home's watch card (1.7.0): the watch read each time Home comes to the front, never elsewhere,
    // and never where no card can show: without a place, or in a launch that showed a one-time card.
    FollowWatchCard(watchCard, state)
    val watchCardUi by watchCard.card.collectAsState()

    PrayerScreen(
        state = state,
        onChooseCity = { navigator.push(Screen.CitySearch) },
        onOpenLocationSettings = ::openAppSettings,
        onOpenQibla = { navigator.push(Screen.Qibla) },
        onOpenAdhkar = { navigator.push(Screen.Adhkar()) },
        onOpenTasbeeh = { navigator.push(Screen.Tasbeeh) },
        // Only while there are notifications to be exact about; the flag
        // is re-read on every foreground, so the card leaves by itself.
        exactAlarmsOff = notificationSettings.enabled && !exactAlarmsAllowed,
        onAllowExactAlarms = ::requestExactAlarmAccess,
        onOpenAboutTimes = { navigator.push(Screen.AboutTimes) },
        onMatchMyMosque = { navigator.push(Screen.MatchMyMosque) },
        onAnswerCard = { card -> scope.launch { viewModel.answerOneTimeCard(card) } },
        watchCard = watchCardUi,
        onOpenWatchCard = watchCard::open,
        onDismissWatchCard = watchCard::dismiss,
        onUndoWatchCard = watchCard::undo,
        onHomeTouched = watchCard::touched,
        onHomePressed = watchCard::pressed,
    )
}

@Composable
internal fun QiblaRoute(
    locationState: State<GeoLocation?>,
    navigator: Navigator,
) {
    val location by locationState
    val loc = location
    if (loc == null) {
        // Only reachable from the Prayer screen's Qibla card, which needs
        // a location to exist; if it has gone in between, go back.
        LaunchedEffect(Unit) { navigator.pop() }
    } else {
        val vm = remember(loc) {
            QiblaViewModel(
                location = loc,
                compassSource = createCompassSource(),
                haptics = createHaptics(),
            )
        }
        // Lifecycle-gated for the same reason the Prayer screen's tick is: leaving the
        // screen cancels this through composition, but the activity merely
        // stopping (screen off, Home pressed) does not, and a plain
        // LaunchedEffect kept the magnetometer registered at
        // SENSOR_DELAY_GAME behind the lock screen for the life of the
        // process. repeatOnLifecycle unregisters the sensors on STOP and
        // registers them again on the next START.
        val qiblaLifecycleOwner = LocalLifecycleOwner.current
        LaunchedEffect(vm, qiblaLifecycleOwner) {
            qiblaLifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                vm.collectWhileActive()
            }
        }
        val qiblaState by vm.state.collectAsState()
        // Awake only while the compass is being calibrated or has been given up on. One call
        // site, so going from low accuracy to best effort keeps the one hold rather than releasing
        // and retaking it; here rather than in the screen, as AdhkarRoute's, so QiblaScreen still
        // composes under the iOS UI test, where this effect cannot run.
        if (qiblaState.keepsScreenOn) KeepScreenOn()
        QiblaScreen(qiblaState, onBack = { navigator.pop() })
    }
}

@Composable
internal fun AdhkarRoute(container: AppContainer, navigator: Navigator, set: AdhkarSet?) {
    // A set read with the phone in the hand is minutes without a touch on some pages; the display
    // staying on is what Tasbeeh does, and the compass while it calibrates. Here rather than in the
    // screen, so the screen composes under the iOS UI test, where this effect cannot run.
    val awake = keepScreenOnUntilIdle()

    val format = LocalPlatformFormat.current
    val language = uiLanguage().code
    val scope = rememberCoroutineScope()
    // Rebuilt when the language or the clock format changes, as PrayerRoute's view model is: the
    // phase's time is written by the format, and the du'a translations are the language's. Nothing
    // on screen is lost — every count is already on disk, except a free read's (spec §3.3), which
    // starts again from its first page — and the set the reader had switched to is the one the new
    // view model opens. Keyed on [set]: a new request (a reminder naming the other set) is opened
    // as asked. A plain holder, not state: it is written after every frame and read only when an
    // effect below restarts.
    val shown = remember(set) { ShownAdhkarSet() }
    val viewModel = remember(format, language) {
        AdhkarViewModel(
            catalogue = { AdhkarCatalogue.load() },
            textFor = { AdhkarCatalogue.loadText(it) },
            quran = container.quranRepository,
            store = container.adhkarStore,
            settings = container.settingsRepository,
            engine = container.prayerTimesEngine,
            haptics = createHaptics(),
            now = { Clock.System.now() },
            format = format,
            language = language,
            scope = scope,
            // A set said in full (spec §5): marked, so no later reschedule arms its reminder again,
            // and the day's reminder withdrawn at once, pending or already on screen — withdrawn
            // even if the mark cannot be written (a full disk): the set is said either way. Only
            // the day's set is reported: an evening read before Asr is a free read (spec §3.3)
            // that never reaches here, so its reminder stands.
            onSetCompleted = { finished, date ->
                try {
                    container.adhkarStore.markDone(finished, date)
                } finally {
                    container.notificationScheduler.cancel(setOf(adhkarNotificationId(finished, date)))
                }
            },
        )
    }
    DisposableEffect(viewModel) { onDispose { viewModel.close() } }
    // Read here, in the composition that restarts the effect, not inside it: the SideEffect below
    // runs before the effect does and would hand a new request the old set.
    val reopen = shown.set ?: set
    LaunchedEffect(viewModel, set) { viewModel.open(reopen) }
    // The phase caption moves with the clock, once a minute while the screen is in front, and
    // straight away on coming back to it (the Prayer screen's lifecycle gate, for its reasons).
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                viewModel.tick()
                delay(MINUTE_MS - Clock.System.now().toEpochMilliseconds() % MINUTE_MS)
            }
        }
    }
    val state by viewModel.state.collectAsState()
    SideEffect { if (state.loaded) shown.set = state.set }
    // The "Aa" sheet (spec §3.6). Its size is the reader's own and is written back with the reader's
    // settings whole, so it is given them whole, as stored — never a copy built from defaults, which
    // would overwrite the reader's translation and mode with its first change. Its two switches are
    // the adhkar's own (the transliteration since the Malaysia rule split it from the reader's).
    // Null until read; the sheet waits.
    var readingOpen by remember { mutableStateOf(false) }
    val reading by remember(format) {
        container.settingsRepository.readingSettings(format.languageTag()).distinctUntilChanged()
    }.collectAsState(initial = null)
    // The Quran pages' speaker (spec §3.5): the page's passage in the voice chosen in Settings ›
    // Recitation, through the one player, with the set and the passage on the lock screen. A
    // surah not on the phone is offered on the download sheet, which the app hosts over every
    // screen. The passage stops when the page turns — a swipe, a chevron, a counted page moving
    // on, the other set — and when the screen is left. Nothing it plays is counted.
    val recitation = container.recitationController
    val playing by recitation.adhkarPlaying.collectAsState()
    LaunchedEffect(recitation, state.set, state.currentPage) { recitation.stopAdhkar() }
    DisposableEffect(recitation) { onDispose { recitation.stopAdhkar() } }
    val passage = state.pages.getOrNull(state.currentPage)?.recited
    val surahName = rememberSurahName(passage?.surah) { container.quranRepository.surah(it) }
    val setTitle = stringResource(if (state.set == AdhkarSet.EVENING) Res.string.adhkar_evening else Res.string.adhkar_morning)
    AdhkarScreen(
        state = state,
        onBack = { navigator.pop() },
        onSelectSet = viewModel::selectSet,
        onGoTo = viewModel::goTo,
        onTap = viewModel::tap,
        onPlay = {
            // Pause is stop here: a passage is a few seconds to a minute, and is started again.
            if (recitation.adhkarPlaying.value) {
                recitation.stopAdhkar()
            } else if (passage != null) {
                recitation.requestPlayAyahs(passage.surah, passage.ayahs, setTitle, passage.subtitle(surahName, format))
            }
        },
        playing = playing,
        onOpenReading = { readingOpen = true },
        onTouched = awake::touched,
    )
    val current = reading
    if (readingOpen && current != null) {
        AdhkarReadingSheet(
            settings = current,
            transliteration = state.transliteration,
            showTranslation = state.showTranslation,
            preview = state.readingPreview,
            onChange = { changed -> scope.launch { container.settingsRepository.setReadingSettings(changed) } },
            onTransliteration = viewModel::setTransliteration,
            onTranslation = viewModel::setTranslation,
            onDismiss = { readingOpen = false },
        )
    }
}

private const val MINUTE_MS = 60_000L

/** The set the adhkar screen last showed, for a view model rebuilt under it (see [AdhkarRoute]). */
private class ShownAdhkarSet(var set: AdhkarSet? = null)

@Composable
internal fun TasbeehRoute(
    container: AppContainer,
    navigator: Navigator,
) {
    // Plain `remember`: the counter has no language of its own to be
    // rebuilt for — its phrases are Arabic in both interfaces — and it
    // owns the count on screen, which a swap would drop back to the last
    // written one. It reads the store once on creation and writes back
    // 300 ms after the last tap, or at once through `flush` below.
    val tasbeehVm = remember {
        TasbeehViewModel(
            store = container.tasbeehStore,
            haptics = createHaptics(),
            // The watch carries the reader's own phrases: an edit only asks it (plan 2 Task 4).
            onPhrasesChanged = { container.watchFeedSync.request(WatchSyncReason.PHRASES_CHANGED) },
        )
    }
    val tasbeehState by tasbeehVm.state.collectAsState()
    TasbeehScreen(
        state = tasbeehState,
        onBack = { navigator.pop() },
        onTap = tasbeehVm::tap,
        onSelect = tasbeehVm::select,
        onReset = tasbeehVm::reset,
        onAddCustom = tasbeehVm::addCustom,
        onUpdateCustom = tasbeehVm::updateCustom,
        onRemoveCustom = tasbeehVm::removeCustom,
        onLeave = tasbeehVm::flush,
    )
}
