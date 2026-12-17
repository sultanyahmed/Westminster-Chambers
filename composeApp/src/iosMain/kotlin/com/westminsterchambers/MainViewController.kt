package com.westminsterchambers

import androidx.compose.ui.window.ComposeUIViewController
import com.westminsterchambers.core.security.SessionVault

fun mainViewController(
    url: String,
    key: String,
    vault: SessionVault,
    screenVault: SessionVault,
    deletionVault: SessionVault,
    events: MobileEvents,
    notifications: () -> Unit,
    directions: (String) -> Boolean,
    openExternal: (String) -> Boolean,
    copyEmailAddress: (String) -> Unit,
    openConsultationForm: (String, String) -> Boolean,
    privacyPolicyUrl: String,
    versionName: String,
    initialDarkMode: Boolean,
    saveDarkMode: (Boolean) -> Unit,
) = ComposeUIViewController {
    WestminsterApp(url, key, vault, screenVault, deletionVault, events, notifications, directions, openExternal,
        copyEmailAddress, openConsultationForm, privacyPolicyUrl, versionName, initialDarkMode, saveDarkMode)
}
