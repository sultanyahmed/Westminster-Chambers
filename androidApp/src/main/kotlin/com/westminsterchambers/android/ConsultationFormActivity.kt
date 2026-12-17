package com.westminsterchambers.android

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import com.westminsterchambers.core.theme.WestminsterTheme

class ConsultationFormActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent.getStringExtra(EXTRA_URL)?.takeIf { isChambersSite(Uri.parse(it)) }
        val script = intent.getStringExtra(EXTRA_REQUIRED_FIELDS)
        if (url == null || script == null) {
            finish()
            return
        }
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val darkMode = getSharedPreferences(APPEARANCE_PREFS, MODE_PRIVATE).getBoolean(DARK_MODE_KEY, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !darkMode
            isAppearanceLightNavigationBars = !darkMode
        }
        setContent {
            var failed by remember { mutableStateOf(false) }
            WestminsterTheme(darkMode) {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().imePadding()) {
                        TextButton(onClick = ::finish) { Text("Back to Chambers") }
                        if (failed) {
                            Text("The Chambers form could not be loaded. Check your connection and try again.")
                            TextButton(onClick = { failed = false }) { Text("Try again") }
                        } else {
                            AndroidView(
                                factory = { createForm(url, script) { failed = true } },
                                modifier = Modifier.fillMaxSize(),
                                onRelease = { it.destroy() },
                            )
                        }
                    }
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createForm(url: String, script: String, onFailure: () -> Unit) = WebView(this).apply {
        // The website needs JavaScript and reCAPTCHA. It has no bridge to the app.
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                request.isForMainFrame && !isChambersSite(request.url)

            override fun onPageFinished(view: WebView, loadedUrl: String) {
                if (isChambersSite(Uri.parse(loadedUrl))) view.evaluateJavascript(script, null)
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) onFailure()
            }
        }
        loadUrl(url)
    }

    companion object {
        private const val EXTRA_URL = "consultationUrl"
        private const val EXTRA_REQUIRED_FIELDS = "requiredFieldsScript"

        internal fun intent(context: Context, url: String, script: String) =
            Intent(context, ConsultationFormActivity::class.java)
                .putExtra(EXTRA_URL, url)
                .putExtra(EXTRA_REQUIRED_FIELDS, script)

        private fun isChambersSite(uri: Uri) =
            uri.scheme == "https" && uri.host == "westminsterchambers.com"
    }
}
