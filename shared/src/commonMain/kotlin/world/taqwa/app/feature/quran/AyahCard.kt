package world.taqwa.app.feature.quran

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.stringResource
import world.taqwa.app.design.LocalTaqwaColors
import world.taqwa.app.design.MixedScriptText
import world.taqwa.app.design.TaqwaText
import world.taqwa.app.design.components.CardDivider
import world.taqwa.app.design.components.TaqwaCard
import world.taqwa.app.design.components.drawBookmark
import world.taqwa.app.design.components.drawReadAloudMark
import world.taqwa.app.design.mushafFamily
import world.taqwa.app.design.quran
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.quran.QuranText
import world.taqwa.app.quran.RTL_TRANSLATION_LANGUAGES
import world.taqwa.app.quran.TextKind
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.quran_a11y_read_aloud
import world.taqwa.app.resources.quran_a11y_selected
import world.taqwa.app.resources.quran_action_bookmark
import world.taqwa.app.resources.quran_action_bookmarked
import world.taqwa.app.resources.quran_action_copy
import world.taqwa.app.resources.quran_action_share
import world.taqwa.app.resources.quran_ayah_n
import world.taqwa.app.resources.quran_remove_bookmark
import world.taqwa.app.resources.recitation_a11y_pause
import world.taqwa.app.resources.recitation_play
import world.taqwa.app.widget.HafsSpelling
import world.taqwa.app.widget.QuranPlace

/**
 * The card's translation. It may be in any script whatever the interface's (an Urdu or Bengali
 * translation, the Arabic tafsir, under English): under a Latin-script interface the letters
 * Manrope lacks keep the system face ([MixedScriptText]), as 1.7.0 drew the whole paragraph (spec
 * rule 3). Its own composable so a test can read its layout: the card's row clears its semantics,
 * since the card itself speaks the translation.
 */
@Composable
internal fun AyahTranslationText(translation: String, modifier: Modifier = Modifier) {
    MixedScriptText(
        translation,
        style = TaqwaText.caption,
        color = LocalTaqwaColors.current.textSecondary,
        lineHeight = 21.sp,
        textAlign = TextAlign.Start,
        modifier = modifier,
    )
}

/**
 * One ayah's card (spec §2.3): the Uthmani Arabic with the ayah roundel inline, an optional
 * transliteration line, then the translation. [text] is the ayah's own database row — never
 * retyped — and the roundel is added here at render time via [QuranText.arabicIndic], per spec
 * §5.2, rather than stored in the text itself.
 *
 * [translationLanguage] is [translation]'s own language (spec §5.1) — the transliteration is
 * always Latin script and so always left-to-right, but the translation paragraph must follow
 * whatever language it is actually written in, never the surrounding UI's direction: an Arabic UI
 * showing an English translation still reads that paragraph left-to-right, full stop at the end.
 *
 * A tap toggles a subtle selected background and, through [actions], reveals the ayah's own
 * action row below the content (spec 2b §2.4). The row is passed in rather than built here so the
 * card stays a pure rendering of one ayah: the screen owns the selection and the clipboard, share
 * sheet and bookmark calls those actions make.
 *
 * [bookmarked] draws the badge (spec 2b §2.2) whether or not the card is selected — that is what
 * makes a kept ayah findable by scrolling — while [actions] appears only under the selected one.
 * The badge is an overlay, not a row of its own, so bookmarking an ayah does not make its card
 * taller and the list never shifts under a tap on the bookmark action.
 */
@Composable
fun AyahCard(
    text: String,
    /** What is read straight after the ayah ([world.taqwa.app.quran.Ayah.followedBy]), which its
     * last tanwin's drawing depends on (HafsSpelling R4). */
    followedBy: String?,
    /** The ayah's surah, which with [ayahNumber] is its place for the drawing (HafsSpelling's table). */
    surah: Int,
    ayahNumber: Int,
    transliteration: String?,
    translation: String?,
    translationLanguage: String,
    /** What [translation] is: a translation or the tafsir. The Quran words it may carry, which the
     * card never speaks, depend on it ([spokenAyah]). A translation unless the caller says so. */
    translationKind: TextKind = TextKind.TRANSLATION,
    /** The ayah [translation] belongs to, which with [surah] says which Quran words in it the card
     * never speaks: the first of a run of ayahs that share one text ([firstAyahSharing]), as
     * Diyanet and Muyassar give them. This ayah unless the caller says so. */
    translationAyah: Int = ayahNumber,
    sizeSp: Int,
    selected: Boolean,
    /** True for the ayah being recited (spec 3a §5.3). Kept apart from [selected] on purpose:
     * the voice lights one ayah and the finger selects another, and the action row belongs to
     * the finger. */
    playing: Boolean = false,
    /** True while the voice is going on the [playing] ayah, false while it is paused there (the
     * recitation's own `live`): a paused ayah's Play resumes it, so the screen-reader action says
     * Pause only when pausing is what it would do. */
    live: Boolean = false,
    /** True while the phone's voice reads this card's translation (read-aloud spec §6). */
    speaking: Boolean = false,
    bookmarked: Boolean,
    actions: (@Composable () -> Unit)?,
    onClick: () -> Unit,
    /**
     * The four actions of the row, as screen-reader actions on every card (design §5): the row
     * is drawn under the selected card only, and a blind reader should not have to select a card
     * and then find a row to play, keep, copy or share an ayah. Play starts the chosen reciter
     * from this ayah — the same call the visible button makes.
     */
    onPlay: () -> Unit = {},
    onBookmark: () -> Unit = {},
    onCopy: () -> Unit = {},
    onShare: () -> Unit = {},
) {
    val colors = LocalTaqwaColors.current
    val bookmarkedLabel = stringResource(Res.string.quran_action_bookmarked)
    val format = LocalPlatformFormat.current
    val ayahLabel = stringResource(Res.string.quran_ayah_n, format.localizedDigits(ayahNumber))
    val readAloudLabel = stringResource(Res.string.quran_a11y_read_aloud)
    val selectedLabel = stringResource(Res.string.quran_a11y_selected)
    val playLabel = stringResource(if (playing && live) Res.string.recitation_a11y_pause else Res.string.recitation_play)
    val bookmarkLabel = stringResource(if (bookmarked) Res.string.quran_remove_bookmark else Res.string.quran_action_bookmark)
    val copyLabel = stringResource(Res.string.quran_action_copy)
    val shareLabel = stringResource(Res.string.quran_action_share)
    // The card is one node and this is all of it: the ayah's number, then the translation in its
    // own language (never the Arabic — design §5), its states, and the four actions. The pieces it
    // draws are cleared one by one below, not the card as a whole, so the selected card's row
    // keeps its buttons as nodes of their own: Voice Access and Voice Control users see the row and
    // say "tap Copy", and neither service offers custom actions by name.
    val spoken = remember(ayahLabel, translation, translationLanguage, translationKind, surah, translationAyah) {
        spokenAyah(ayahLabel, translation, translationLanguage, translationKind, surah, translationAyah)
    }
    // Selection is spoken as a state in the card's own words, not through the semantic `selected`:
    // on Android that key makes every unselected card say "Not selected" and each card a checkable
    // toggle, and any state of the card's own takes the place of Android's "Selected". With both,
    // VoiceOver would say the word twice.
    val states = listOfNotNull(
        if (selected) selectedLabel else null,
        if (bookmarked) bookmarkedLabel else null,
        if (speaking) readAloudLabel else null,
    )
    // Selection is a state change, not a page change, so nothing about it snaps: the tint fades in
    // and the action row unfolds from under the translation, and both reverse on deselection.
    // Playing wins over selected: it is the louder claim on the ayah, and the two can be true of
    // different cards at once. Same accent, a shade deeper, so the pair read as one language
    // rather than as two unrelated highlights.
    val selectedTint by animateColorAsState(
        when {
            playing -> colors.accent.copy(alpha = 0.14f)
            selected -> colors.accent.copy(alpha = 0.08f)
            else -> Color.Transparent
        },
        animationSpec = tween(SELECT_MILLIS),
        label = "ayahSelectedTint",
    )
    // The screen hands in a null row the moment the card is deselected (it builds the row for the
    // selected card only), but the row has to stay composed while it shrinks away, so the last
    // non-null one is kept for the exit.
    var lastActions by remember { mutableStateOf(actions) }
    if (actions != null) lastActions = actions
    TaqwaCard(
        Modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            // Not clearAndSetSemantics, which would drop the selected card's row as well.
            // `clickable` merges what is drawn inside into this node, so every drawn piece that
            // would say something is cleared below; each of the row's buttons is a clickable, so
            // it stays a node of its own rather than merging into the card.
            .semantics {
                // `this.`: the card's own [text] parameter shadows the semantics property of the
                // same name, so a bare `text =` would not compile.
                this.text = spoken
                if (states.isNotEmpty()) stateDescription = states.joinToString(", ")
                customActions = listOf(
                    CustomAccessibilityAction(playLabel) { onPlay(); true },
                    CustomAccessibilityAction(bookmarkLabel) { onBookmark(); true },
                    CustomAccessibilityAction(copyLabel) { onCopy(); true },
                    CustomAccessibilityAction(shareLabel) { onShare(); true },
                )
            },
    ) {
        // The selected background belongs to the whole card, so it is this Box — not the padded
        // column inside it — that carries it.
        Box(
            Modifier
                .fillMaxWidth()
                .background(selectedTint),
        ) {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Text(
                        buildAnnotatedString {
                            append(HafsSpelling.forDrawing(text, followedBy, QuranPlace(surah, ayahNumber)))
                            // QuranText.MARKER_SEPARATOR, not a plain space: keeps the ayah number
                            // glued to its text when wrapping, matching QuranText.withMarker's own
                            // separator (spec §5.2) from the one shared definition.
                            append(QuranText.MARKER_SEPARATOR)
                            withStyle(SpanStyle(color = colors.accent)) { append(QuranText.arabicIndic(ayahNumber)) }
                        },
                        style = TaqwaText.quran(sizeSp),
                        fontFamily = mushafFamily(),
                        color = colors.textPrimary,
                        // Quran text: not for a phone voice (design §5).
                        modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
                    )
                }
                if (transliteration != null) {
                    Spacer(Modifier.height(6.dp))
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(
                            transliteration,
                            style = TaqwaText.caption.copy(fontSize = 13.sp, fontStyle = FontStyle.Italic),
                            color = colors.textTertiary,
                            textAlign = TextAlign.Start,
                            // Not spoken either: a phone voice reading it would be a mangled
                            // recitation.
                            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
                        )
                    }
                }
                if (translation != null) {
                    Spacer(Modifier.height(8.dp))
                    val translationDirection =
                        if (translationLanguage in RTL_TRANSLATION_LANGUAGES) LayoutDirection.Rtl else LayoutDirection.Ltr
                    CompositionLocalProvider(LocalLayoutDirection provides translationDirection) {
                        // The card already speaks the translation, tagged with its language, and
                        // Being read aloud is one of its states.
                        Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, verticalAlignment = Alignment.Top) {
                            if (speaking) {
                                // Inside the provider above, so this is the translation's own
                                // direction, not the app's: the wave faces the text it precedes.
                                val forward = LocalLayoutDirection.current == LayoutDirection.Ltr
                                Canvas(
                                    Modifier
                                        .padding(top = 3.dp, end = 6.dp)
                                        .size(14.dp),
                                ) { drawReadAloudMark(colors.accent, pointsForward = forward) }
                            }
                            AyahTranslationText(translation, Modifier.weight(1f))
                        }
                    }
                }
                AnimatedVisibility(
                    visible = selected && actions != null,
                    enter = fadeIn(tween(SELECT_MILLIS)) + expandVertically(tween(SELECT_MILLIS)),
                    exit = fadeOut(tween(SELECT_MILLIS / 2)) + shrinkVertically(tween(SELECT_MILLIS)),
                ) {
                    Column {
                        Spacer(Modifier.height(8.dp))
                        CardDivider()
                        lastActions?.invoke()
                    }
                }
            }
            if (bookmarked) {
                // An overlay inside the card's own 14 dp top padding band rather than an item above
                // the Arabic: no text occupies that band (the Arabic's line box starts at y = 14 dp),
                // so the badge costs the card no height at all and a bookmarked card sits exactly as
                // tall as the same card unbookmarked. Top-*start*, so it follows the UI's direction
                // (right under an Arabic UI) rather than the Arabic text's own.
                // No description of its own: "Bookmarked" is one of the card's states, and a
                // description merged into the card would be read in place of its text.
                Canvas(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 14.dp, top = 1.dp)
                        .size(14.dp),
                ) { drawBookmark(colors.accent, filled = true) }
            }
        }
    }
}

/** One duration for the selection tint and the action row, so the two read as a single motion. */
private const val SELECT_MILLIS = 220
