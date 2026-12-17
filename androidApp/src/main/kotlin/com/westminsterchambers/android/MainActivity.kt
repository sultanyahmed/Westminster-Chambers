package com.westminsterchambers.android

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.westminsterchambers.MobileEvents
import com.westminsterchambers.WestminsterApp

private val mobileEvents = MobileEvents()
private const val CHANNEL = "chambers_updates"
internal const val APPEARANCE_PREFS = "appearance"
internal const val DARK_MODE_KEY = "dark_mode"

class MainActivity : ComponentActivity() {
    // ComponentActivity receives permission results directly. There is no FragmentActivity in this app.
    @SuppressLint("InvalidFragmentVersionForActivityResult")
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) fetchToken()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val appearance = getSharedPreferences(APPEARANCE_PREFS, MODE_PRIVATE)
        val darkMode = appearance.getBoolean(DARK_MODE_KEY, false)
        applySystemBarAppearance(darkMode)
        if (savedInstanceState == null) intent.dataString?.let(mobileEvents::openLink)
        setContent {
            val environment = BuildConfig.SUPABASE_URL.hashCode().toUInt().toString()
            val vault = androidx.compose.runtime.remember { AndroidSessionVault(applicationContext, environment) }
            val screenVault = androidx.compose.runtime.remember { AndroidSessionVault(applicationContext, "navigation-$environment") }
            val deletionVault = androidx.compose.runtime.remember {
                AndroidSessionVault(applicationContext, "guest-deletion-$environment")
            }
            WestminsterApp(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_PUBLISHABLE_KEY, vault,
                screenVault, deletionVault, mobileEvents, ::requestNotifications, ::openDirections, ::openExternal,
                ::copyEmailAddress, ::openConsultationForm,
                BuildConfig.APP_PRIVACY_POLICY_URL, BuildConfig.VERSION_NAME, darkMode, { enabled ->
                    appearance.edit().putBoolean(DARK_MODE_KEY, enabled).apply()
                    applySystemBarAppearance(enabled)
                })
        }
        if (getSystemService(NotificationManager::class.java).areNotificationsEnabled()) fetchToken()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.dataString?.let(mobileEvents::openLink)
    }

    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else fetchToken()
    }

    private fun fetchToken() {
        if (listOf(BuildConfig.FCM_APP_ID, BuildConfig.FCM_PROJECT_ID, BuildConfig.FCM_SENDER_ID, BuildConfig.FCM_API_KEY).any(String::isBlank)) return
        if (FirebaseApp.getApps(this).isEmpty()) {
            FirebaseApp.initializeApp(applicationContext, FirebaseOptions.Builder()
                .setApplicationId(BuildConfig.FCM_APP_ID).setProjectId(BuildConfig.FCM_PROJECT_ID)
                .setGcmSenderId(BuildConfig.FCM_SENDER_ID).setApiKey(BuildConfig.FCM_API_KEY).build())
        }
        FirebaseMessaging.getInstance().token.addOnSuccessListener { mobileEvents.registerToken("ANDROID", it) }
    }

    private fun openExternal(value: String): Boolean {
        val uri = Uri.parse(value)
        val action = when (uri.scheme) {
            "tel" -> Intent.ACTION_DIAL
            "mailto" -> Intent.ACTION_SENDTO
            "https" -> Intent.ACTION_VIEW
            else -> return false
        }
        return startExternal(Intent(action, uri))
    }

    private fun copyEmailAddress(address: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Email address", address))
    }

    private fun openConsultationForm(url: String, requiredFieldsScript: String): Boolean =
        startExternal(ConsultationFormActivity.intent(this, url, requiredFieldsScript))

    private fun applySystemBarAppearance(darkMode: Boolean) {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !darkMode
            isAppearanceLightNavigationBars = !darkMode
        }
    }

    private fun openDirections(address: String): Boolean {
        val query = Uri.encode(address)
        return startExternal(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$query"))) ||
            openExternal("https://www.openstreetmap.org/search?query=$query")
    }

    private fun startExternal(intent: Intent): Boolean = try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

class ChambersMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) { mobileEvents.registerToken("ANDROID", token) }

    override fun onMessageReceived(message: RemoteMessage) {
        val manager = getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return
        val kind = message.data["kind"]
        val id = message.data["conversation_id"]?.takeIf {
            it.matches(Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}"))
        }
        val destination = when {
            kind == "APPOINTMENT" -> "westminster://consultations"
            id != null && kind in setOf("ASSIGNED", "MESSAGE") -> "westminster://conversation/$id"
            else -> return
        }
        val notificationId = message.messageId?.hashCode() ?: destination.hashCode()
        val tap = PendingIntent.getActivity(this, notificationId,
            Intent(this, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(Uri.parse(destination)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Chambers updates", NotificationManager.IMPORTANCE_DEFAULT))
        manager.notify(notificationId, Notification.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Westminster Chambers").setContentText("You have a new update.")
            .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(tap).setAutoCancel(true).build())
    }
}
