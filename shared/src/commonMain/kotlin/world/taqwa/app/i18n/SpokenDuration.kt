package world.taqwa.app.i18n

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.a11y_hours
import world.taqwa.app.resources.a11y_minutes
import world.taqwa.app.resources.duration_hours_minutes

/**
 * "4 hours 10 minutes", "45 minutes", "2 hours", "0 minutes": round 1's spoken durations, in the
 * interface's digits. One helper for the Prayer ring's countdown and the player bar's seek line
 * (accessibility round 2, spec §3), so the two say a length of time in the same words.
 */
@Composable
internal fun spokenDuration(totalMinutes: Int): String {
    val format = LocalPlatformFormat.current
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    val h = pluralStringResource(Res.plurals.a11y_hours, hours, format.localizedDigits(hours))
    val m = pluralStringResource(Res.plurals.a11y_minutes, minutes, format.localizedDigits(minutes))
    return when {
        hours == 0 -> m
        minutes == 0 -> h
        else -> stringResource(Res.string.duration_hours_minutes, h, m)
    }
}
