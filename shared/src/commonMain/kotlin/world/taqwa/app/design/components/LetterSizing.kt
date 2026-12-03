package world.taqwa.app.design.components

import androidx.compose.ui.unit.Dp

/**
 * A letter drawn inside a drawing sized in dp (a reciter's monogram, the compass letters, the mini
 * dial's N; accessibility round 2, spec §7). [nominal] is its size at the phone's default text size,
 * [scaled] its size at the phone's text size now (its sp in dp, so Android's own curve applies), and
 * [cap] the largest size whose ink still lies inside the drawing, characterized on the ink itself.
 * It is today's letter at 100 %, grows exactly as today until its ink would leave the drawing, and
 * stops there; it is never smaller than today's 100 % letter, so a drawing too small for even that
 * keeps it. Converting the letter to dp instead would shrink it for every large-text user from 101 %.
 */
internal fun drawnLetterSize(nominal: Dp, scaled: Dp, cap: Dp): Dp = minOf(scaled, maxOf(nominal, cap))

/**
 * The largest share of its disc a reciter's monogram letter is drawn at: 0.7, set by «أ», whose
 * hamza is the first ink to leave the top, on the 44 dp disc (the picker's and the download sheet's).
 * Characterized on the ink at density 3 (Taqwa-work/a11y-round-2/task6, inkscale-before.txt): each
 * of the four initials the ten reciters have (م ع س أ) drawn alone, as ReciterMonogram draws it, on
 * the 32, 40 and 44 dp discs, at shares rising from today's half the disc in 1.25 % steps, at each
 * text size from 100 to 200 % in 5 % steps; the largest share whose ink (alpha above 25 %) stays
 * inside the circle and is not cut by the Text's own clip, at every size where the letter's line box
 * fits its disc and the cap is reached (from 140 %). Today's half the disc fits every disc, so the cap
 * only ever stops a letter that has grown.
 */
internal const val MONOGRAM_LETTER_CAP: Float = 0.7f
