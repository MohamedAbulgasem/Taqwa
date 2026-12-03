package world.taqwa.app.crash

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.edit
import kotlin.time.Clock
import kotlin.time.Instant
import world.taqwa.app.settings.appContext
import world.taqwa.app.widget.KeyValueStore
import world.taqwa.app.widget.androidPlacedWidgetsHook

/**
 * The widgets from `androidApp`, which alone knows its receivers and the cards they draw, through
 * [androidPlacedWidgetsHook]; then the home screen app and the last error Glance caught, each read
 * on its own, so one the phone refuses costs only its own part of the line. No hook, or one that
 * cannot tell, is no line at all. Nothing here needs a permission.
 */
actual suspend fun widgetState(): WidgetState? {
    val hook = androidPlacedWidgetsHook ?: return null
    val widgets = read { hook() } ?: return null
    val context = appContext
    return WidgetState(
        widgets = widgets,
        home = read { homeScreenApp(context) },
        lastError = read { AndroidWidgetErrors.last(context) },
    )
}

/**
 * The default home screen app's package: the activity a press of Home opens. The manifest declares
 * the HOME intent among its queries, which Android 11 asks before it shows an app another; no
 * other app is looked at. Null with no default chosen, where Android answers with its own chooser.
 */
private fun homeScreenApp(context: Context): String? {
    val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    val packageName = context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    return packageName?.takeIf { it != "android" }
}

/**
 * Android's note of the last error Glance caught drawing a Taqwa widget ([WidgetErrorLog]), which
 * each widget's `onCompositionError` writes before Glance draws its error card: one small
 * preference file of its own, overwritten in place, so it never grows, and not backed up, as no
 * preference file of the app's is. Read against this build's install or update, as the notification
 * lines' "app updated" is.
 */
object AndroidWidgetErrors {
    private const val PREFS = "taqwa_widget_log"

    fun record(context: Context, error: Throwable) =
        WidgetErrorLog.record(store(context), Clock.System.now(), error.javaClass.simpleName)

    /** The note, unless it is from before this build was installed or last updated ([WidgetErrorLog.last]). */
    fun last(context: Context): RecordedWidgetError? = WidgetErrorLog.last(store(context), since = read { updatedAt(context) })

    private fun updatedAt(context: Context): Instant =
        Instant.fromEpochMilliseconds(context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime)

    private fun store(context: Context): KeyValueStore {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return object : KeyValueStore {
            override fun putString(key: String, value: String) {
                prefs.edit { putString(key, value) }
            }
            override fun getString(key: String): String? = prefs.getString(key, null)
        }
    }
}

private inline fun <T> read(block: () -> T): T? = runCatching(block).getOrNull()
