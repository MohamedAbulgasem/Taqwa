package world.taqwa.app.location

import android.content.Intent
import android.location.LocationManager
import android.provider.Settings
import androidx.core.location.LocationManagerCompat
import world.taqwa.app.settings.appContext

/** True when it cannot tell, so that nothing changes from before. */
actual fun locationServicesOn(): Boolean {
    val lm = appContext.getSystemService(LocationManager::class.java) ?: return true
    return LocationManagerCompat.isLocationEnabled(lm)
}

actual fun openLocationServicesSettings() {
    val context = appContext
    val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}
