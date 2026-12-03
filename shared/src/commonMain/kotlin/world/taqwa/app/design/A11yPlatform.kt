package world.taqwa.app.design

/**
 * Whether a screen reader speaks a focused node's new state without being told (accessibility
 * round 2, spec §1). Android: yes — Compose sends CONTENT_CHANGE_TYPE_STATE_DESCRIPTION for the node
 * (AndroidComposeViewAccessibilityDelegateCompat.android.kt:2551-2565, ui-android 1.12.1) and
 * TalkBack speaks a focused node's state change. iOS: no — CMP 1.12.1 posts no notification for a
 * focused element whose value changes (Accessibility.ios.kt:1735-1741); only a live region is
 * announced (:1570-1603). Where this is false, a screen that must be heard after each activation
 * adds a live-region node of its own.
 */
internal expect val focusedStateChangesAreSpoken: Boolean
