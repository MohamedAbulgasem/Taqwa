package world.taqwa.app.feature.quran

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import world.taqwa.app.i18n.lineSeparator
import world.taqwa.app.i18n.separated
import world.taqwa.app.i18n.uiLanguage
import world.taqwa.app.i18n.uppercaseIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import world.taqwa.app.design.LocalTaqwaColors
import world.taqwa.app.design.TaqwaText
import world.taqwa.app.design.mixed
import world.taqwa.app.design.mixedTyping
import world.taqwa.app.design.components.CardDivider
import world.taqwa.app.design.components.TaqwaCard
import world.taqwa.app.design.components.TaqwaSegmented
import world.taqwa.app.design.components.drawBookmark
import world.taqwa.app.design.contentWidth
import world.taqwa.app.design.mushafFamily
import world.taqwa.app.design.quran
import world.taqwa.app.design.systemFaceWhereManropeLacks
import world.taqwa.app.feature.settings.SectionLabel
import world.taqwa.app.feature.settings.SettingsGutter
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.isLatinScriptUi
import world.taqwa.app.i18n.isRtlLocale
import world.taqwa.app.quran.QuranText
import world.taqwa.app.quran.ReadingMode
import world.taqwa.app.quran.RTL_TRANSLATION_LANGUAGES
import world.taqwa.app.quran.Revelation
import world.taqwa.app.quran.SearchHit
import world.taqwa.app.quran.Surah
import world.taqwa.app.quran.TextKind
import world.taqwa.app.quran.displayName
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.quran_a11y_ayah_count
import world.taqwa.app.resources.quran_ayah_n
import world.taqwa.app.resources.quran_bookmarks_empty
import world.taqwa.app.resources.quran_continue
import world.taqwa.app.resources.quran_continue_detail
import world.taqwa.app.resources.quran_juz_n
import world.taqwa.app.resources.quran_juz_page
import world.taqwa.app.resources.quran_juz_range
import world.taqwa.app.resources.quran_madani
import world.taqwa.app.resources.quran_makki
import world.taqwa.app.resources.quran_remove_bookmark
import world.taqwa.app.resources.quran_search_empty
import world.taqwa.app.resources.quran_search_hint
import world.taqwa.app.resources.quran_section_ayahs
import world.taqwa.app.resources.quran_section_surahs
import world.taqwa.app.resources.quran_surah_subtitle
import world.taqwa.app.resources.quran_surah_subtitle_arabic_ui
import world.taqwa.app.resources.quran_tab_bookmarks
import world.taqwa.app.resources.quran_tab_juz
import world.taqwa.app.resources.quran_tab_surah
import world.taqwa.app.resources.quran_title
import world.taqwa.app.widget.HafsSpelling
import world.taqwa.app.widget.QuranPlace

/** The card frame's own corner radius (spec §2.1) — [TaqwaCard]'s, kept in one place here since
 * the list section below rebuilds that frame by hand out of two cap items rather than a single
 * [TaqwaCard], see [CardTopCap] and [CardBottomCap]. */
private val CardCorner = 18.dp

/** How many surah rows the search's Surahs section keeps (spec 2b §2.1). A query of two letters or
 * more is aimed at the ayahs; the surah matches stay as a short shortcut above them. */
private const val SURAH_RESULTS = 5

/** U+2066 LEFT-TO-RIGHT ISOLATE and U+2069 POP DIRECTIONAL ISOLATE: a number with a trailing "+"
 * put between them keeps its own left-to-right order inside an Arabic sentence. */
private const val LRI = "\u2066"
private const val PDI = "\u2069"

/**
 * The Quran tab root (spec §2.1, "Root A"): a filter field, an optional continue-reading card, a
 * Surah | Juz | Bookmarks switch, then the matching list — or, while a query is being searched
 * (spec 2b §2.1), the Surahs and Ayahs result sections in place of all three. [pageFor] resolves
 * the Mushaf page a tap should open; it is suspend because
 * [world.taqwa.app.quran.QuranSource.pageOf] hits the database, so a tap in Mushaf mode launches
 * its own short-lived coroutine rather than blocking composition.
 *
 * [query] is the field's text, owned by the caller rather than by this screen: pushing the reader
 * disposes the whole root, and spec 2b §2.1 wants the query still in the field on the way back.
 *
 * The whole screen is one [LazyColumn] (rather than a [SettingsScaffold]-style scrolling `Column`)
 * so the up-to-114 surah rows are only ever composed near the viewport, not all at once — the
 * screen otherwise reproduces [world.taqwa.app.feature.settings.SettingsScaffold]'s own tab-root
 * layout (the 20 dp top spacer a tab root uses in place of a back chevron, the title, the 20 dp
 * gap) by hand,
 * since that helper is built on `verticalScroll` rather than a lazy list.
 */
@Composable
fun QuranRootScreen(
    state: QuranRootUiState,
    query: TextFieldValue,
    onQueryChange: (TextFieldValue) -> Unit,
    onTabChange: (RootTab) -> Unit,
    pageFor: suspend (surah: Int, ayah: Int) -> Int,
    onOpenReader: (surah: Int, ayah: Int) -> Unit,
    onOpenMushaf: (page: Int) -> Unit,
    onRemoveBookmark: (surah: Int, ayah: Int) -> Unit,
    /** The player bar's room at the foot of the list ([world.taqwa.app.feature.recitation.playerBarSpace]):
     * the bar is laid over the list, so without it the last surah, juz, bookmark or hit sat
     * under the bar and could not be scrolled out from beneath it. Zero while there is no bar. */
    barSpace: Dp = 0.dp,
) {
    val colors = LocalTaqwaColors.current
    val format = LocalPlatformFormat.current
    val ready = state as? QuranRootUiState.Ready
    val scope = rememberCoroutineScope()

    // A search hit carries its surah's number, not the surah itself, so the rows are named through
    // one map built when the surah list changes — never per row, and never once per keystroke.
    val surahsByNumber = remember(ready?.surahs) { ready?.surahs.orEmpty().associateBy { it.number } }

    // Translation mode opens the reader directly; Mushaf mode needs the page number first,
    // which only the database — through pageFor — knows.
    fun open(surah: Int, ayah: Int) {
        if (ready?.mode == ReadingMode.TRANSLATION) {
            onOpenReader(surah, ayah)
        } else {
            scope.launch { onOpenMushaf(pageFor(surah, ayah)) }
        }
    }

    LazyColumn(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            // safeDrawing, not systemBars: sideways the navigation bar and the camera cutout sit
            // at the left and right edges, which only safeDrawing reports.
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        // A tab root has no back chevron, so it no longer reserves the chevron's 52 dp either:
        // with the title's own 4 dp on top of this, the title lands `TabRootTitleTop` below the
        // status bar, level with the Prayer and Settings titles, so switching tabs no longer
        // moves it. Same value as SettingsScaffold's own tab-root spacer.
        item(key = "top-spacer") { Spacer(Modifier.height(20.dp)) }
        item(key = "title") {
            Text(
                stringResource(Res.string.quran_title),
                style = TaqwaText.screenTitle,
                color = colors.textPrimary,
                // Capped like every item below it, so the title stays over its own cards
                // instead of drifting to the far edge of a landscape screen.
                modifier = Modifier.contentWidth().padding(start = SettingsGutter, end = SettingsGutter, top = 4.dp),
            )
        }
        item(key = "title-gap") { Spacer(Modifier.height(20.dp)) }

        if (ready == null) return@LazyColumn

        item(key = "filter") {
            // What a screen reader hears when ayah results arrive (spec §5): the count, as the
            // Ayahs section's label counts it, "100+" when capped and isolated the same way; "No
            // ayahs match"; and nothing while there is no query or it is still out.
            val resultsSummary = (ready.search as? SearchState.Results)?.let { results ->
                if (results.hits.isEmpty()) {
                    stringResource(Res.string.quran_search_empty)
                } else {
                    pluralStringResource(
                        Res.plurals.quran_a11y_ayah_count,
                        results.hits.size,
                        LRI + format.localizedDigits(results.hits.size) + (if (results.capped) "+" else "") + PDI,
                    )
                }
            }
            QuranSearchFilter(query, onQueryChange, resultsSummary)
        }
        item(key = "filter-gap") { Spacer(Modifier.height(12.dp)) }

        if (ready.search is SearchState.Idle) {
            ready.continueCard?.let { card ->
                item(key = "continue") {
                    Box(Modifier.contentWidth().padding(horizontal = SettingsGutter)) {
                        ContinueReadingCard(card) { open(card.surah.number, card.ayah) }
                    }
                }
                item(key = "continue-gap") { Spacer(Modifier.height(12.dp)) }
            }

            item(key = "tabs") {
                Box(Modifier.contentWidth().padding(horizontal = SettingsGutter)) {
                    TaqwaSegmented(
                        options = listOf(
                            stringResource(Res.string.quran_tab_surah),
                            stringResource(Res.string.quran_tab_juz),
                            stringResource(Res.string.quran_tab_bookmarks),
                        ),
                        // The options are listed in RootTab's own order, so the switch's index is
                        // the enum's ordinal both ways round (spec 2b §2.2: Surah | Juz | Bookmarks).
                        selectedIndex = ready.tab.ordinal,
                        onSelect = { onTabChange(RootTab.entries[it]) },
                    )
                }
            }
            item(key = "tabs-gap") { Spacer(Modifier.height(12.dp)) }

            when (ready.tab) {
                RootTab.SURAH -> surahListItems(ready.filteredSurahs) { surah -> open(surah.number, 1) }
                RootTab.JUZ -> juzListItems(ready.juzs) { juz -> open(juz.startSurah.number, juz.startAyah) }
                RootTab.BOOKMARKS -> bookmarkListItems(
                    rows = ready.bookmarks,
                    onOpen = { row -> open(row.surah.number, row.bookmark.ayah) },
                    onRemove = onRemoveBookmark,
                )
            }
        } else {
            // A query is out (spec 2b §2.1): the two result sections take the place of the
            // continue card, the switch and whichever list it was showing, so everything under the
            // field answers what was typed and nothing else.
            val matches = ready.filteredSurahs
            if (matches.isNotEmpty()) {
                item(key = "surah-section") { SearchSectionLabel(stringResource(Res.string.quran_section_surahs)) }
                surahListItems(matches.take(SURAH_RESULTS)) { surah -> open(surah.number, 1) }
                item(key = "surah-section-gap") { Spacer(Modifier.height(16.dp)) }
            }
            // Nothing at all for the ayah section while the search is still out — a label with no
            // count, or an empty card, would each read as "no results" for the half-second the
            // debounce and the query take.
            (ready.search as? SearchState.Results)?.let { results ->
                item(key = "ayah-section") {
                    // "100+" when capped: the hit list itself is cut at the cap, so its size is
                    // the cap, and the plus is what says there are more. Isolated in LRI…PDI: the
                    // plus is neutral, so under an Arabic UI the paragraph's right-to-left run
                    // would otherwise place it before the digits and the label would read "+١٠٠".
                    val count = LRI + format.localizedDigits(results.hits.size) +
                        (if (results.capped) "+" else "") + PDI
                    SearchSectionLabel(separated(stringResource(Res.string.quran_section_ayahs, count)))
                }
                searchHitItems(
                    hits = results.hits,
                    surahsByNumber = surahsByNumber,
                    query = results.query,
                    translationLanguage = ready.translationLanguage,
                    translationKind = ready.translationKind,
                ) { hit -> open(hit.surah, hit.ayah) }
            }
        }

        // The usual 40 dp below the last row, with the bar's own height on top while it is shown.
        item(key = "bottom-spacer") { Spacer(Modifier.height(40.dp + barSpace)) }
    }
}

/**
 * The card-shaped list of surahs, laid out as plain [LazyListScope] items instead of one
 * [TaqwaCard] (spec §2.1 point 4): [CardTopCap] and [CardBottomCap] draw the rounded corners a
 * `TaqwaCard` would have drawn as a single border, each row draws its own hairline sides via
 * [CardRow], and [CardDivider] sits between rows exactly as it did inside the old `TaqwaCard`
 * column — the result is pixel-for-pixel the same card at rest, just no longer one composable
 * that has to lay out all of its children before anything scrolls.
 */
private fun LazyListScope.surahListItems(surahs: List<Surah>, onOpen: (Surah) -> Unit) {
    if (surahs.isEmpty()) return
    item(key = "surah-cap-top") {
        Box(Modifier.contentWidth().padding(horizontal = SettingsGutter)) { CardTopCap() }
    }
    itemsIndexed(surahs, key = { _, surah -> "surah-${surah.number}" }) { index, surah ->
        Box(Modifier.contentWidth().padding(horizontal = SettingsGutter)) {
            Column {
                CardRow { SurahRow(surah) { onOpen(surah) } }
                if (index != surahs.lastIndex) CardDivider()
            }
        }
    }
    item(key = "surah-cap-bottom") {
        Box(Modifier.contentWidth().padding(horizontal = SettingsGutter)) { CardBottomCap() }
    }
}

private fun LazyListScope.juzListItems(juzs: List<JuzRow>, onOpen: (JuzRow) -> Unit) {
    if (juzs.isEmpty()) return
    item(key = "juz-cap-top") {
        Box(Modifier.contentWidth().padding(horizontal = SettingsGutter)) { CardTopCap() }
    }
    itemsIndexed(juzs, key = { _, juz -> "juz-${juz.number}" }) { index, juz ->
        Box(Modifier.contentWidth().padding(horizontal = SettingsGutter)) {
            Column {
                CardRow { JuzListRow(juz) { onOpen(juz) } }
                if (index != juzs.lastIndex) CardDivider()
            }
        }
    }
    item(key = "juz-cap-bottom") {
        Box(Modifier.contentWidth().padding(horizontal = SettingsGutter)) { CardBottomCap() }
    }
}

/**
 * The ayah results (spec 2b §2.1), in [surahListItems]' own card shape. Unlike the surah and juz
 * lists this one still draws its card when it is empty: "no ayahs match" is an answer to the
 * query, and an answer belongs inside the card the results would have filled.
 */
private fun LazyListScope.searchHitItems(
    hits: List<SearchHit>,
    surahsByNumber: Map<Int, Surah>,
    query: String,
    translationLanguage: String,
    translationKind: TextKind,
    onOpen: (SearchHit) -> Unit,
) {
    item(key = "hit-cap-top") {
        Box(Modifier.contentWidth().padding(horizontal = SettingsGutter)) { CardTopCap() }
    }
    if (hits.isEmpty()) {
        item(key = "hit-empty") {
            Box(Modifier.contentWidth().padding(horizontal = SettingsGutter)) {
                CardRow { CardMessageRow(stringResource(Res.string.quran_search_empty)) }
            }
        }
    } else {
        itemsIndexed(hits, key = { _, hit -> "hit-${hit.surah}-${hit.ayah}" }) { index, hit ->
            Box(Modifier.contentWidth().padding(horizontal = SettingsGutter)) {
                Column {
                    CardRow {
                        SearchHitRow(hit, surahsByNumber[hit.surah], query, translationLanguage, translationKind) { onOpen(hit) }
                    }
                    if (index != hits.lastIndex) CardDivider()
                }
            }
        }
    }
    item(key = "hit-cap-bottom") {
        Box(Modifier.contentWidth().padding(horizontal = SettingsGutter)) { CardBottomCap() }
    }
}

/** The Bookmarks tab's list (spec 2b §2.2), in the same card shape as the two lists above it, and
 * likewise keeping its card when empty so the "how to make one" line has somewhere to sit. */
private fun LazyListScope.bookmarkListItems(
    rows: List<BookmarkRow>,
    onOpen: (BookmarkRow) -> Unit,
    onRemove: (surah: Int, ayah: Int) -> Unit,
) {
    item(key = "bookmark-cap-top") {
        Box(Modifier.contentWidth().padding(horizontal = SettingsGutter)) { CardTopCap() }
    }
    if (rows.isEmpty()) {
        item(key = "bookmark-empty") {
            Box(Modifier.contentWidth().padding(horizontal = SettingsGutter)) {
                CardRow { CardMessageRow(stringResource(Res.string.quran_bookmarks_empty)) }
            }
        }
    } else {
        itemsIndexed(rows, key = { _, row -> "bookmark-${row.bookmark.surah}-${row.bookmark.ayah}" }) { index, row ->
            Box(Modifier.contentWidth().padding(horizontal = SettingsGutter)) {
                Column {
                    CardRow {
                        BookmarkRowView(
                            row = row,
                            onClick = { onOpen(row) },
                            onRemove = { onRemove(row.bookmark.surah, row.bookmark.ayah) },
                        )
                    }
                    if (index != rows.lastIndex) CardDivider()
                }
            }
        }
    }
    item(key = "bookmark-cap-bottom") {
        Box(Modifier.contentWidth().padding(horizontal = SettingsGutter)) { CardBottomCap() }
    }
}

/** The rounded top edge a [TaqwaCard] would have drawn as part of its own single border — the top
 * slice of one whole rounded rectangle, so it reads as the top of the same card once it sits
 * directly above the first row's own [CardRow] sides.
 *
 * A `border` on a shape rounded at two corners also strokes that shape's straight *inner* edge,
 * which drew a hairline all the way across the card just above the first row. So the rect is drawn
 * a full [CardCorner] taller than the cap and clipped to the cap's bounds: its bottom edge lands
 * outside and is never painted, leaving only the rounded top and the two sides, which continue
 * into the rows' own sides. */
@Composable
private fun CardTopCap() {
    val colors = LocalTaqwaColors.current
    Box(
        Modifier
            .fillMaxWidth()
            .height(CardCorner)
            .clipToBounds()
            .drawBehind {
                val stroke = 1.dp.toPx()
                val radius = CornerRadius(CardCorner.toPx())
                val height = size.height + CardCorner.toPx()
                drawRoundRect(colors.surface, size = Size(size.width, height), cornerRadius = radius)
                // Inset by half the stroke: a stroked outline straddles the path it follows, so an
                // uninset rect would spend the outer half of each side line on the clipped-away
                // pixel column and read as a lighter hairline than the rows' own sides.
                drawRoundRect(
                    colors.hairline,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = Size(size.width - stroke, height - stroke),
                    cornerRadius = radius,
                    style = Stroke(stroke),
                )
            },
    )
}

/** [CardTopCap]'s mirror for the card's bottom edge: the same oversized rect, shifted up by
 * [CardCorner] so it is the straight *top* edge that falls outside the clip. */
@Composable
private fun CardBottomCap() {
    val colors = LocalTaqwaColors.current
    Box(
        Modifier
            .fillMaxWidth()
            .height(CardCorner)
            .clipToBounds()
            .drawBehind {
                val stroke = 1.dp.toPx()
                val corner = CardCorner.toPx()
                val radius = CornerRadius(corner)
                val height = size.height + corner
                drawRoundRect(
                    colors.surface,
                    topLeft = Offset(0f, -corner),
                    size = Size(size.width, height),
                    cornerRadius = radius,
                )
                drawRoundRect(
                    colors.hairline,
                    topLeft = Offset(stroke / 2, -corner + stroke / 2),
                    size = Size(size.width - stroke, height - stroke),
                    cornerRadius = radius,
                    style = Stroke(stroke),
                )
            },
    )
}

/** One row's own share of the card's frame: the surface fill and the two side hairlines, which —
 * unlike the top and bottom edges — never overlap another item's own line, so every row can draw
 * them independently without doubling any line up with its neighbour. */
@Composable
private fun CardRow(content: @Composable () -> Unit) {
    val colors = LocalTaqwaColors.current
    Box(
        Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .drawBehind {
                val stroke = 1.dp.toPx()
                drawLine(colors.hairline, Offset(stroke / 2, 0f), Offset(stroke / 2, size.height), stroke)
                drawLine(colors.hairline, Offset(size.width - stroke / 2, 0f), Offset(size.width - stroke / 2, size.height), stroke)
            },
    ) { content() }
}

/** A search section's heading (spec 2b §2.1), the same label the settings screens draw above their
 * cards — same style, same colour, same gutter + 4 dp start inset — capped to the content width so
 * it stays over its own card on a wide screen. Uppercased here rather than in the string so the
 * Arabic labels keep the words as written (`uppercase()` is a no-op in Arabic script). */
@Composable
private fun SearchSectionLabel(text: String) {
    Box(Modifier.contentWidth()) { SectionLabel(text.uppercaseIn(uiLanguage())) }
}

/** A card's one-line answer when it has no rows: "no ayahs match", "no bookmarks yet". Caption on
 * secondary, padded like a row's own content so the text sits where a row's first line would. */
@Composable
private fun CardMessageRow(text: String) {
    Text(
        text,
        style = TaqwaText.caption,
        color = LocalTaqwaColors.current.textSecondary,
        modifier = Modifier.fillMaxWidth().padding(14.dp),
    )
}

/**
 * The filter item: the field, and beside it the results' summary node (accessibility round 2, spec
 * §5). The node is a childless 1 dp box at the field's bottom-end corner, which the field's 14 dp
 * rounded corner leaves undrawn; it draws nothing, takes no touch, and the Box is the field's size
 * with or without it. It is not on the field's Row: once that Row spoke, CMP would make it one
 * VoiceOver element inside the LazyColumn's traversal group (SemanticsNodeUtils.ios.kt:295-329),
 * and the field inside it could no longer be reached. Always composed, so a count is a change to a
 * node Android already has: it sends no change events for a node that appears
 * (…DelegateCompat.android.kt:2518). Only the description comes and goes; with none, the node says
 * nothing and is no stop.
 *
 * It is a live region only once the field has been typed into here (the owner's answer to A20). A
 * search kept in the field fills in silently, its count still a stop to swipe to: the route runs it
 * again when the root comes back from a hit, perhaps under a reciter, and it fills in again when the
 * list brings this item back after scrolling it away. The flag is read in composition, so the node
 * turns live at the same recomposition that takes a kept count away: by that frame the typed change
 * has sent the search out (Searching, or Idle under two letters). Read inside the semantics block, it
 * reached the node as soon as it changed (ui 1.12.1 OwnerSnapshotObserver.kt:44-48,
 * LayoutNode.kt:430-446), while the description was still the kept count, and Android's delegate
 * posted its check at once (…DelegateCompat.android.kt:2295-2305): TalkBack said the kept count
 * before the letter's own echo. The typed query's count comes after the search's debounce, to a node
 * already live: Android sends it as a content-description change whatever the node is (:2661-2667),
 * and TalkBack reads the live region from the node info built from the node as it is then (:814);
 * CMP announces a live node whose label changed at the sync that carries it
 * (Accessibility.ios.kt:1570-1601).
 */
@Composable
internal fun QuranSearchFilter(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    resultsSummary: String?,
) {
    // Remembered with the item, so it goes with it: back from a hit, or scrolled away and back, the
    // filter starts untyped again. A plain remember: rememberSaveable would keep it in the list's
    // saveable state across a scroll away and back.
    var typed by remember { mutableStateOf(false) }
    // Read here, in composition, never in the semantics block below: there it reached the node before
    // the frame that takes a kept count away, and the node was live with that count.
    val live = typed
    Box(Modifier.contentWidth().padding(horizontal = SettingsGutter)) {
        QuranSearchField(value) { changed ->
            // A change to the text, as the route counts one: a caret move or a selection is no typing.
            if (changed.text != value.text) typed = true
            onValueChange(changed)
        }
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .size(1.dp)
                .semantics {
                    if (live) liveRegion = LiveRegionMode.Polite
                    if (resultsSummary != null) contentDescription = resultsSummary
                },
        )
    }
}

/** The filter field (spec §2.1 point 1): a hairline card, a hand-drawn magnifier, and a placeholder.
 * [value] is a [TextFieldValue], not a bare [String] — see [QuranRootScreen]'s [query] — so the
 * field's cursor position and IME composing state survive the list beneath it changing, and the
 * caret lands after the restored text rather than before it when the screen comes back. */
@Composable
internal fun QuranSearchField(value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit) {
    val colors = LocalTaqwaColors.current
    val hint = stringResource(Res.string.quran_search_hint)
    Row(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surface)
            .border(1.dp, colors.hairline, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Canvas(Modifier.size(16.dp)) {
            val stroke = size.minDimension * 0.13f
            val lensRadius = size.minDimension * 0.30f
            val lensCenter = Offset(size.width * 0.42f, size.height * 0.42f)
            drawCircle(color = colors.textTertiary, radius = lensRadius, center = lensCenter, style = Stroke(width = stroke))
            drawLine(
                color = colors.textTertiary,
                start = Offset(size.width * 0.64f, size.height * 0.64f),
                end = Offset(size.width * 0.92f, size.height * 0.92f),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
        Box(Modifier.weight(1f)) {
            if (value.text.isEmpty()) {
                // Not a stop of its own: the empty field below is named by these words.
                Text(hint, style = TaqwaText.caption, color = colors.textTertiary, modifier = Modifier.clearAndSetSemantics {})
            }
            // face: the interface's: what is typed follows the interface like the hint above it (spec rule 4).
            // TaqwaText.caption is Manrope under a Latin interface, and an Arabic search in it draws in the
            // system face, run by run (TaqwaText.mixedTyping), as the whole field did in 1.7.0.
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TaqwaText.caption.copy(color = colors.textPrimary),
                visualTransformation = TaqwaText.mixedTyping(),
                cursorBrush = SolidColor(colors.accent),
                modifier = Modifier
                    .fillMaxWidth()
                    // The field was an edit box with no name (audit sr-search); while it is empty it
                    // is named by the placeholder's words, and once something is typed it is read by
                    // what is typed, as a placeholder goes. Not by moving the placeholder into the
                    // decoration, as city search has it: the decoration is the field's touch area,
                    // and in Bengali, Arabic and Urdu the placeholder is taller than the field's own
                    // line (21 dp against 16 in Bengali), so a tap below the line would begin to
                    // focus the field. The field merges its line, whose clip is a semantics child, so
                    // Android hands TalkBack this description as the first of its children
                    // (SemanticsNode.emitFakeNodes), as it does for any merging node that has both.
                    .semantics { if (value.text.isEmpty()) contentDescription = hint },
            )
        }
    }
}

/** The continue-reading card (spec §2.1 point 2). */
@Composable
private fun ContinueReadingCard(card: ContinueCard, onClick: () -> Unit) {
    val colors = LocalTaqwaColors.current
    val format = LocalPlatformFormat.current
    val arabic = isRtlLocale()
    TaqwaCard(
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick,
        ),
    ) {
        Column(Modifier.padding(18.dp)) {
            Text(
                stringResource(Res.string.quran_continue),
                style = TaqwaText.sectionLabel,
                color = colors.textTertiary,
            )
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    if (arabic) {
                        // The Arabic name stands in for the Latin one under an Arabic UI (spec
                        // §5.3); the trailing badge below is then dropped rather than repeating it.
                        Text(
                            card.surah.nameArabic,
                            style = TaqwaText.quran(20).copy(fontFamily = mushafFamily(), lineHeight = TextUnit.Unspecified),
                            color = colors.textPrimary,
                            maxLines = 1,
                        )
                    } else {
                        Text(card.surah.nameLatin, style = TaqwaText.rowLabel, color = colors.textPrimary)
                    }
                    // Neither name above carries leading of its own — the Arabic one has its line
                    // height stripped for the badge, the Latin one is a snug row label — so the
                    // detail line sits on top of it unless the gap is drawn explicitly.
                    Spacer(Modifier.height(4.dp))
                    Text(
                        separated(stringResource(
                            Res.string.quran_continue_detail,
                            format.localizedDigits(card.ayah),
                            format.localizedDigits(card.surah.ayahCount),
                            format.localizedDigits(card.juz),
                        )),
                        style = TaqwaText.caption.copy(fontSize = 13.sp),
                        color = colors.textSecondary,
                    )
                }
                if (!arabic) {
                    // A single-line badge, so the 2.0x line height meant for wrapped ayah text is
                    // dropped — kept, it would double this row's height for no visible reason.
                    Text(
                        card.surah.nameArabic,
                        style = TaqwaText.quran(26).copy(fontFamily = mushafFamily(), lineHeight = TextUnit.Unspecified),
                        color = colors.textPrimary,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            val fraction = (card.ayah.toFloat() / card.surah.ayahCount).coerceIn(0f, 1f)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.track),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(fraction)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.accent),
                )
            }
        }
    }
}

@Composable
internal fun SurahRow(surah: Surah, onClick: () -> Unit) {
    val colors = LocalTaqwaColors.current
    val format = LocalPlatformFormat.current
    val arabic = isRtlLocale()
    Row(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            if (LocalDensity.current.fontScale > 1f) {
                Modifier.border(1.dp, colors.hairline, CircleShape).surahNumberCircle()
            } else {
                Modifier.size(30.dp).border(1.dp, colors.hairline, CircleShape)
            },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                format.localizedDigits(surah.number),
                fontSize = 12.sp,
                color = colors.textSecondary,
            )
        }
        Column(Modifier.weight(1f)) {
            if (arabic) {
                // The Mushaf font, per spec — this is the surah's real name from the database
                // (surah.name_ar), never retyped, so mushafFamily() is the only face allowed to
                // draw it. It stands in for the Latin label under an Arabic UI (spec §5.3), so the
                // trailing badge this row otherwise shows is dropped instead of repeating it.
                Text(
                    surah.nameArabic,
                    style = TaqwaText.quran(20).copy(fontFamily = mushafFamily(), lineHeight = TextUnit.Unspecified),
                    color = colors.textPrimary,
                    maxLines = 1,
                )
                Text(
                    separated(stringResource(
                        Res.string.quran_surah_subtitle_arabic_ui,
                        format.localizedDigits(surah.ayahCount),
                        revelationName(surah.revelation),
                    )),
                    style = TaqwaText.caption.copy(fontSize = 12.sp),
                    color = colors.textSecondary,
                )
            } else {
                Text(surah.nameLatin, style = TaqwaText.rowLabel, color = colors.textPrimary)
                Text(
                    separated(stringResource(
                        Res.string.quran_surah_subtitle,
                        surah.meaning,
                        format.localizedDigits(surah.ayahCount),
                        revelationName(surah.revelation),
                    )),
                    style = TaqwaText.caption.copy(fontSize = 12.sp),
                    color = colors.textSecondary,
                )
            }
        }
        if (!arabic) {
            Text(
                surah.nameArabic,
                style = TaqwaText.quran(20).copy(fontFamily = mushafFamily(), lineHeight = TextUnit.Unspecified),
                color = colors.textPrimary,
                maxLines = 1,
            )
        }
    }
}

/**
 * The surah number's circle above the default text size (accessibility round 2, spec §7). Today's
 * 30 dp box for as long as the number, on one line, is no wider than the circle's inside, 28 dp (30
 * less the border on both sides), with the number centred as the box centres it, so nothing moves:
 * "114" runs onto the border from 150 % in Arabic and Bengali digits and from 160 % in English, and
 * wraps inside the box onto a second line from 160 % and 170 %. Past that a square, so still a
 * circle, whose inside holds the number's width and its 12 sp font size,
 * `max(30 dp, hypot(width, font size) + 2 dp)`. Not the number's line box: it inherits bodyLarge's
 * 24 sp line height, and its corners would leave the circle long before a digit reaches the border.
 */
private fun Modifier.surahNumberCircle(): Modifier = layout { measurable, _ ->
    val box = 30.dp.roundToPx()
    if (measurable.maxIntrinsicWidth(Constraints.Infinity) <= 28.dp.roundToPx()) {
        val number = measurable.measure(Constraints(maxWidth = box, maxHeight = box))
        layout(box, box) {
            number.place(((box - number.width) / 2f).roundToInt(), ((box - number.height) / 2f).roundToInt())
        }
    } else {
        val number = measurable.measure(Constraints())
        val side = max(box, ceil(hypot(number.width.toFloat(), 12.sp.toPx())).toInt() + 2.dp.roundToPx())
        layout(side, side) {
            number.place(((side - number.width) / 2f).roundToInt(), ((side - number.height) / 2f).roundToInt())
        }
    }
}

@Composable
private fun JuzListRow(juz: JuzRow, onClick: () -> Unit) {
    val colors = LocalTaqwaColors.current
    val format = LocalPlatformFormat.current
    val arabic = isRtlLocale()
    Row(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(Res.string.quran_juz_n, format.localizedDigits(juz.number)),
                style = TaqwaText.rowLabel,
                color = colors.textPrimary,
            )
            Text(
                stringResource(
                    Res.string.quran_juz_range,
                    juz.startSurah.displayName(arabic),
                    format.localizedDigits(juz.startAyah),
                    juz.endSurah.displayName(arabic),
                    format.localizedDigits(juz.endAyah),
                ),
                style = TaqwaText.caption.copy(fontSize = 12.sp),
                color = colors.textSecondary,
            )
        }
        // "Juz N" in Arabic script beside an English title — the same dual-script badge the surah
        // rows show, and dropped for the same reason under an Arabic UI, where the title beside it
        // already reads "الجزء N" and the badge would only say it twice.
        if (!arabic) JuzArabicBadge(juz.number)
    }
}

/**
 * The Juz row's "الجزء N" badge under a Latin-script interface. This label is ours, not the
 * Quran's, so it is drawn in the ordinary Arabic UI face rather than mushafFamily(), which spec §5
 * reserves for actual Quran text: the system face, through [mixed], as in 1.7.0, and not the face
 * the iPhone's CoreText would fill in from Manrope.
 */
@Composable
internal fun JuzArabicBadge(number: Int) {
    Text(
        TaqwaText.mixed(juzArabicLabel(number)),
        fontSize = 20.sp,
        color = LocalTaqwaColors.current.textPrimary,
        textAlign = TextAlign.Right,
        maxLines = 1,
    )
}

/**
 * One ayah result (spec 2b §2.1): its reference, the ayah itself on one line, and — for a
 * translation hit — the translation with the query picked out of it.
 *
 * [surah] is nullable only because the row is named through a map: the database never returns a
 * hit for a surah it does not have, so a missing one simply leaves the reference to stand alone
 * rather than failing the list.
 *
 * [translationLanguage] is the translation's own language, not the UI's (spec §5.1) — the snippet
 * reads in the direction it is written in, whichever way the surrounding screen runs.
 *
 * A screen reader is told which ayah it is, then its translation as the reader's card for that ayah
 * speaks it ([spokenTranslation], by [translationKind]): never the Quran's words, neither the line
 * of the ayah nor the ones the translation holds.
 */
@Composable
private fun SearchHitRow(
    hit: SearchHit,
    surah: Surah?,
    query: String,
    translationLanguage: String,
    translationKind: TextKind,
    onClick: () -> Unit,
) {
    val colors = LocalTaqwaColors.current
    val format = LocalPlatformFormat.current
    val arabic = isRtlLocale()
    val reference = "${format.localizedDigits(hit.surah)}:${format.localizedDigits(hit.ayah)}"
    // "Al-Baqarah, Ayah 255" for a screen reader, which read the drawn "·" as a word and "2:255" as
    // a clock time (audit sr-speech).
    val spokenReference = hitSpokenReference(
        surah?.displayName(arabic),
        stringResource(Res.string.quran_ayah_n, format.localizedDigits(hit.ayah)),
        rtl = arabic,
    )
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(
            if (surah != null) "${surah.displayName(arabic)}${lineSeparator()}$reference" else reference,
            style = TaqwaText.caption,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clearAndSetSemantics { contentDescription = spokenReference },
        )
        // The ayah in the Mushaf face, right-to-left whatever the UI's direction is, cut at the
        // end of the first line: a result row is a pointer to the ayah, not the ayah itself.
        // The words an Arabic query found, in the accent and nothing else: colour alone, on
        // whole words, so the Mushaf face shapes the line exactly as it would unlit (spec §17.4).
        val arabicLine = remember(hit.arabic, hit.followedBy, hit.matchedWords, colors.accent) {
            // The drawn spelling keeps every word, but joins a sakta's seen written apart to the word
            // before it, so matchedWords, counted in the stored text, is moved to the drawn words.
            highlightArabicWords(
                HafsSpelling.forDrawing(hit.arabic, hit.followedBy, QuranPlace(hit.surah, hit.ayah)),
                HafsSpelling.drawnWordPositions(hit.arabic, hit.matchedWords),
                SpanStyle(color = colors.accent),
            )
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Text(
                arabicLine,
                fontFamily = mushafFamily(),
                fontSize = 18.sp,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                // Quran text: not for a phone voice (design §5).
                modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
            )
        }
        hit.translation?.let { translation ->
            val direction =
                if (translationLanguage in RTL_TRANSLATION_LANGUAGES) LayoutDirection.Rtl else LayoutDirection.Ltr
            // Scanning the snippet for the query builds a whole AnnotatedString; remembered on its
            // inputs so it happens once per row rather than on every recomposition of every row in
            // the results list. The scan folds as the search did in the translation's own language,
            // so a hit the fold found (a Hindi word typed without its nukta) shows its words lit.
            // The translation may be in any script (an Urdu one under English): under a Latin-script
            // interface the letters Manrope lacks keep the system face, laid over the highlight.
            val latin = isLatinScriptUi()
            val highlighted = remember(translation, query, translationLanguage, colors.textPrimary, latin) {
                highlightMatches(
                    translation,
                    query,
                    translationLanguage,
                    SpanStyle(color = colors.textPrimary, fontWeight = FontWeight.SemiBold),
                ).let { if (latin) systemFaceWhereManropeLacks(it) else it }
            }
            val spoken = remember(hit, translationLanguage, translationKind) {
                spokenTranslation(translation, translationLanguage, translationKind, hit.surah, hit.translationAyah)
            }
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                Text(
                    highlighted,
                    style = TaqwaText.caption,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Start,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().clearAndSetSemantics { spoken?.let { text = it } },
                )
            }
        }
    }
}

/**
 * What a search hit's reference says to a screen reader (accessibility round 2, spec §5): the
 * surah's name as drawn, then [ayahCaption] ("Ayah 255"), where the row draws "Al-Baqarah · 2:255".
 * Joined by the comma of the interface's script, "، " under Arabic and Urdu ([rtl]), as the player
 * bar's place and the prayer rows are. A hit whose surah is not known says its ayah alone.
 */
internal fun hitSpokenReference(surahName: String?, ayahCaption: String, rtl: Boolean): String =
    listOfNotNull(surahName, ayahCaption).joinToString(if (rtl) "، " else ", ")

/**
 * One bookmark (spec 2b §2.2): the surah and ayah, where in the Mushaf it falls, the ayah's first
 * line, and the filled glyph that takes the bookmark away again. The glyph's own tap must not open
 * the ayah, so it sits in its own 44 dp clickable inside the row's.
 */
@Composable
private fun BookmarkRowView(row: BookmarkRow, onClick: () -> Unit, onRemove: () -> Unit) {
    val colors = LocalTaqwaColors.current
    val format = LocalPlatformFormat.current
    val arabic = isRtlLocale()
    Row(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            // 2 dp at the end, not the rows' usual 14: the glyph is centred in a 44 dp target that
            // already carries 12 dp of its own on each side, so this is what lands it level with
            // the surah rows' trailing badge.
            .padding(start = 14.dp, end = 2.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    row.surah.displayName(arabic),
                    style = TaqwaText.rowLabel,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Text(
                    stringResource(Res.string.quran_ayah_n, format.localizedDigits(row.bookmark.ayah)),
                    style = TaqwaText.caption.copy(fontSize = 12.sp),
                    color = colors.textSecondary,
                    maxLines = 1,
                )
            }
            Text(
                // The juz-and-page line the reader's own header already uses, one string for both
                // numbers rather than two glued together here.
                separated(stringResource(
                    Res.string.quran_juz_page,
                    format.localizedDigits(row.juz),
                    format.localizedDigits(row.page),
                )),
                style = TaqwaText.caption.copy(fontSize = 12.sp),
                color = colors.textSecondary,
                maxLines = 1,
            )
            Spacer(Modifier.height(2.dp))
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Text(
                    // The bare text, no roundel: the line is cut at its first line, so the marker
                    // only survived on the shortest ayahs — and the search hits above show none —
                    // which made the roundel read as a property of the ayah rather than of the row.
                    // The reference above the line already says which ayah this is.
                    HafsSpelling.forDrawing(row.arabic, row.followedBy, QuranPlace(row.bookmark.surah, row.bookmark.ayah)),
                    fontFamily = mushafFamily(),
                    fontSize = 18.sp,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // Quran text: not for a phone voice (design §5).
                    modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
                )
            }
        }
        // The target is a bare Canvas glyph, so it has no text of its own for a screen reader to
        // announce — the same contentDescription the reader header's icon buttons carry.
        val removeDescription = stringResource(Res.string.quran_remove_bookmark)
        Box(
            Modifier
                .size(44.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onRemove,
                )
                .semantics { contentDescription = removeDescription },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(20.dp)) { drawBookmark(colors.accent, filled = true) }
        }
    }
}

/** "Juz" is not Quran text and has no database row of its own, so — like the hardcoded Arabic
 * copy in [world.taqwa.app.hijri.HijriFormatter] — this is a plain literal, not a resource: it
 * must always render in Arabic script as a decorative pair to the Latin "Juz N" label, regardless
 * of which language the rest of the UI is in. */
private fun juzArabicLabel(number: Int): String = "الجزء ${QuranText.arabicIndic(number)}"

@Composable
private fun revelationName(revelation: Revelation): String = stringResource(
    if (revelation == Revelation.MAKKI) Res.string.quran_makki else Res.string.quran_madani,
)
