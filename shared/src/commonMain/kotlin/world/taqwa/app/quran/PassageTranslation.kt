package world.taqwa.app.quran

/**
 * A whole passage's translation, as one text: the rows in ayah order joined with a space.
 *
 * Some translations carry one paragraph across a run of ayahs (Diyanet's 113:1-5 and 114:1-6 are
 * each one paragraph, written on every row). A row equal to the one before it is left out, so the
 * page shows the paragraph once. Only a run folds: a text that comes back after another is kept.
 * The Reader shows each ayah's own row and does not use this.
 */
object PassageTranslation {
    /** The folded text, or null when there are no rows (or only empty ones). */
    fun join(rows: Map<Int, String>): String? {
        val texts = rows.entries.sortedBy { it.key }.map { it.value }
        return texts.filterIndexed { index, text -> index == 0 || text != texts[index - 1] }
            .joinToString(" ").ifEmpty { null }
    }
}
