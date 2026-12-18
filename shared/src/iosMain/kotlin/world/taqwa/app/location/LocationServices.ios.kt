package world.taqwa.app.location

import world.taqwa.app.notifications.openAppSettings

/** Location Services off reads as the app's DENIED here (permission()), so the denied note covers it. */
actual fun locationServicesOn(): Boolean = true

/** Never reached ([locationServicesOn]); Taqwa's own page in Settings, should it ever be. */
actual fun openLocationServicesSettings() = openAppSettings()
