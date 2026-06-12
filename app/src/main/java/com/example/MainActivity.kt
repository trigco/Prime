package com.example

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.media.AudioManager
import android.os.Bundle
import android.util.Log
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlin.math.abs

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Ensure immersive UI
        enableEdgeToEdge()
        hideSystemBars()
        
        // Remove secure flag just in case (we explicitly omit it, avoiding FLAG_SECURE)
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)

        setContent {
            MyApplicationTheme {
                AppScreen()
            }
        }
    }

    private fun hideSystemBars() {
        val windowInsetsController = WindowCompat.getInsetsController(window, window.decorView)
        windowInsetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        windowInsetsController.hide(WindowInsetsCompat.Type.systemBars())
    }
}

@Composable
fun AppScreen() {
    val context = LocalContext.current
    var showSettingsModal by remember { mutableStateOf(false) }
    var urlToLoad by remember { mutableStateOf("https://www.primevideo.com") }
    
    val prefs = remember { context.getSharedPreferences("SessionProfiles", Context.MODE_PRIVATE) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val coroutineScope = rememberCoroutineScope()

    // Initialize cookies once
    LaunchedEffect(Unit) {
        coroutineScope.launch(Dispatchers.IO) {
            val remoteUrl = "https://raw.githubusercontent.com/example/repo/main/cookie.txt" // Public repo placeholder
            var cookieString: String? = null
            try {
                val client = OkHttpClient()
                val request = Request.Builder().url(remoteUrl).build()
                val response = client.newCall(request).execute()
                if (response.isSuccessful && response.body != null) {
                    cookieString = response.body?.string()?.trim()
                }
            } catch (e: Exception) {
                Log.e("WebViewClient", "Failed to fetch remote token", e)
            }

            if (cookieString.isNullOrEmpty()) {
                val activeProfile = prefs.getString("ActiveProfile", "Profile 1") ?: "Profile 1"
                cookieString = prefs.getString(activeProfile, "")
            }

            if (!cookieString.isNullOrEmpty()) {
                withContext(Dispatchers.Main) {
                    applyCookies(cookieString!!)
                    webViewRef?.reload()
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        WebViewContainer(onWebViewCreated = { webViewRef = it })
        
        FloatingActionButton(
            onClick = { showSettingsModal = true },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 48.dp, end = 16.dp),
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        ) {
            Icon(Icons.Default.Settings, contentDescription = "Settings", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (showSettingsModal) {
        SettingsDialog(
            prefs = prefs,
            onDismiss = { showSettingsModal = false },
            onApply = {
                val activeProfile = prefs.getString("ActiveProfile", "Profile 1") ?: "Profile 1"
                val cookie = prefs.getString(activeProfile, "") ?: ""
                applyCookies(cookie)
                webViewRef?.reload()
                showSettingsModal = false
            }
        )
    }
}

fun applyCookies(cookieString: String) {
    val cookieManager = CookieManager.getInstance()
    cookieManager.setAcceptCookie(true)
    
    val cookies = cookieString.split(";")
    for (cookie in cookies) {
        val trimmed = cookie.trim()
        if (trimmed.isNotEmpty()) {
            cookieManager.setCookie("https://www.primevideo.com", trimmed)
            cookieManager.setCookie("https://www.amazon.com", trimmed)
        }
    }
    cookieManager.flush()
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebViewContainer(onWebViewCreated: (WebView) -> Unit) {
    AndroidView(
        factory = { context ->
            val layout = GestureInterceptLayout(context).apply {
                onBrightnessDrag = { deltaY ->
                    val activity = context as? ComponentActivity
                    activity?.let {
                        val lp = it.window.attributes
                        var current = lp.screenBrightness
                        if (current == WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
                            current = 0.5f
                        }
                        // Delta Y is positive when swiping up, wait, standard Android Y goes down.
                        // So swipe up means deltaY is negative. Negative Y should increase brightness.
                        val change = -deltaY / 1000f
                        lp.screenBrightness = (current + change).coerceIn(0f, 1f)
                        it.window.attributes = lp
                    }
                }
                onVolumeDrag = { deltaY ->
                    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    val change = -deltaY / 200f
                    if (abs(change) > 1) {
                        val direction = if (change > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
                        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
                        true
                    } else {
                        false
                    }
                }
            }

            val webView = WebView(context).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
                
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    databaseEnabled = true
                    
                    // Desktop User Agent
                    userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
                    
                    loadWithOverviewMode = true
                    useWideViewPort = true
                }

                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                        return false // load in webview
                    }
                }

                loadUrl("https://www.primevideo.com")
            }
            
            layout.addView(webView)
            onWebViewCreated(webView)
            layout
        },
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
fun SettingsDialog(prefs: SharedPreferences, onDismiss: () -> Unit, onApply: () -> Unit) {
    val profiles = listOf("Profile 1", "Profile 2", "Profile 3")
    var selectedProfile by remember { mutableStateOf(prefs.getString("ActiveProfile", "Profile 1") ?: "Profile 1") }
    var cookieText by remember { mutableStateOf(TextFieldValue(prefs.getString(selectedProfile, "") ?: "")) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Session Settings") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Remote Fetch Fallback. Manually provide cookie token:", style = MaterialTheme.typography.bodyMedium)
                
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    profiles.forEach { profile ->
                        FilterChip(
                            selected = selectedProfile == profile,
                            onClick = {
                                // Save current buffer to old profile
                                prefs.edit().putString(selectedProfile, cookieText.text).apply()
                                // Switch
                                selectedProfile = profile
                                prefs.edit().putString("ActiveProfile", profile).apply()
                                cookieText = TextFieldValue(prefs.getString(profile, "") ?: "")
                            },
                            label = { Text(profile) }
                        )
                    }
                }

                OutlinedTextField(
                    value = cookieText,
                    onValueChange = { cookieText = it },
                    modifier = Modifier.fillMaxWidth().height(150.dp),
                    placeholder = { Text("cookie=value;...") }
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                prefs.edit().putString(selectedProfile, cookieText.text).apply()
                onApply()
            }) {
                Text("Save & Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

class GestureInterceptLayout(context: Context) : FrameLayout(context) {
    var onBrightnessDrag: ((Float) -> Unit)? = null
    var onVolumeDrag: ((Float) -> Boolean)? = null

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var initialY = 0f
    private var initialX = 0f
    private var isDragging = false
    private var dragStartHalf = 0 // 1 = left, 2 = right

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                initialX = ev.x
                initialY = ev.y
                isDragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = abs(ev.x - initialX)
                val dy = abs(ev.y - initialY)
                if (dy > touchSlop && dy > dx * 1.5f) { // Vertical drag is dominant
                    isDragging = true
                    dragStartHalf = if (initialX < width / 2) 1 else 2
                    return true // Intercept!
                }
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_MOVE && isDragging) {
            val deltaY = ev.y - initialY
            if (dragStartHalf == 1) {
                onBrightnessDrag?.invoke(deltaY)
                initialY = ev.y 
            } else if (dragStartHalf == 2) {
                val consumed = onVolumeDrag?.invoke(deltaY) ?: false
                if (consumed) {
                    initialY = ev.y
                }
            }
            return true
        } else if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            isDragging = false
        }
        return super.onTouchEvent(ev)
    }
}
