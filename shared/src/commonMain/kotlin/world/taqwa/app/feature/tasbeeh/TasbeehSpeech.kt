package world.taqwa.app.feature.tasbeeh

/**
 * What a count means for the sentence a screen reader hears (accessibility round 2, spec §1). [ends]
 * is `TasbeehEngine.partEnds(preset)`: the cumulative count each part ends on, the last being the
 * total. The round is named only at a later round's zero, so every other count stays three words.
 */
internal sealed interface CountMoment {
    data object Plain : CountMoment

    /** A part has just ended; [nextPart] is the one the next count belongs to. */
    data class PartDone(val nextPart: Int) : CountMoment

    data object SetDone : CountMoment

    data object NewRound : CountMoment
}

internal fun countMoment(count: Int, round: Int, ends: List<Int>): CountMoment {
    val total = ends.lastOrNull() ?: 0
    val partEnd = ends.dropLast(1).indexOf(count)
    return when {
        total > 0 && count >= total -> CountMoment.SetDone
        count > 0 && partEnd >= 0 -> CountMoment.PartDone(partEnd + 1)
        // Count 0 of a later round only ever follows a completed round with nothing counted since
        // (the hold's rollover, or a stored one), so its sentence opens with the completion: the
        // rollover lands a second after "100 of 100. Round complete" and cuts it (spec §1).
        count == 0 && round > 1 -> CountMoment.NewRound
        else -> CountMoment.Plain
    }
}
