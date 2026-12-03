package world.taqwa.app.feature.settings

/**
 * What one settings stop says for the texts it stands for (accessibility round 2, spec §5): a
 * downloaded surah's "36, Ya-Sin, 6.1 MB", an adjustment's "+5 min, 5:17", each as drawn. Joined
 * by the comma of the interface's script, "، " under Arabic and Urdu ([rtl]), as the prayer rows,
 * the player bar's place and a search hit's reference are; a part that is not there (an
 * adjustment's time, without a location) is left out.
 */
internal fun spokenParts(vararg parts: String?, rtl: Boolean): String =
    parts.filterNotNull().joinToString(if (rtl) "، " else ", ")
