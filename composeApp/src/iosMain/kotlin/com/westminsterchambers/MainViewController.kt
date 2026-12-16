package com.westminsterchambers

import androidx.compose.ui.window.ComposeUIViewController
import com.westminsterchambers.core.security.SessionVault

fun mainViewController(
    url: String,
    key: String,
    vault: SessionVault,
    screenVault: SessionVault,
    events: MobileEvents,
    notifications: () -> Unit,
    directions: (String) -> Boolean,
    openExternal: (String) -> Boolean,
    privacyPolicyUrl: String,
    versionName: String,
) = ComposeUIViewController {
    WestminsterApp(url, key, vault, screenVault, events, notifications, directions, openExternal,
        privacyPolicyUrl, versionName)
}
