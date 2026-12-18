package world.taqwa.app.location

/**
 * Whether the phone's own Location switch is on. On Android, with it off, a grant stands but no fix ever comes, and
 * nothing else says so (WP30). The iPhone reports Location Services off as the app's refusal, so there it is always on.
 */
expect fun locationServicesOn(): Boolean

/** The phone's own Location page, where Location is turned back on. Never reached on the iPhone ([locationServicesOn]). */
expect fun openLocationServicesSettings()
