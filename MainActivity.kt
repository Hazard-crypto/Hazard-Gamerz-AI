package com.hazard.ai

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var webView: WebView
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        tts = TextToSpeech(this, this)
        requestRuntimePermissions()

        webView = WebView(this).apply {
            setBackgroundColor(0xFF000000.toInt())
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.allowFileAccess = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            webViewClient = WebViewClient()
            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest?) {
                    request?.grant(request.resources)
                }
            }
            addJavascriptInterface(HazardBridge(), "HazardDevice")
        }

        setContentView(webView)
        webView.loadUrl("file:///android_asset/index.html")
    }

    private fun requestRuntimePermissions() {
        val perms = arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 101)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("hi", "IN")
            ttsReady = true
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }

    inner class HazardBridge {

        @JavascriptInterface
        fun torchOn(): String {
            return try {
                val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
                val id = cm.cameraIdList.firstOrNull() ?: return "No camera found"
                cm.setTorchMode(id, true)
                "Torch ON"
            } catch (e: Exception) {
                "Torch error: ${e.message}"
            }
        }

        @JavascriptInterface
        fun torchOff(): String {
            return try {
                val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
                val id = cm.cameraIdList.firstOrNull() ?: return "No camera found"
                cm.setTorchMode(id, false)
                "Torch OFF"
            } catch (e: Exception) {
                "Torch error: ${e.message}"
            }
        }

        @JavascriptInterface
        fun getBattery(): String {
            val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val charging = bm.isCharging
            return "Battery ${pct}% hai${if (charging) " (charging ON ⚡)" else ""}."
        }

        @JavascriptInterface
        fun volumeUp() {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
        }

        @JavascriptInterface
        fun volumeDown() {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
        }

        @JavascriptInterface
        fun mute() {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
        }

        @JavascriptInterface
        fun brightnessUp() {
            runOnUiThread {
                val lp = window.attributes
                lp.screenBrightness = 1.0f
                window.attributes = lp
            }
        }

        @JavascriptInterface
        fun openSettings(target: String) {
            val action = when (target.lowercase()) {
                "wifi" -> Settings.ACTION_WIFI_SETTINGS
                "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
                else -> Settings.ACTION_SETTINGS
            }
            startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }

        @JavascriptInterface
        fun openApp(appName: String) {
            val lower = appName.lowercase()
            val intent: Intent? = when (lower) {
                "youtube" -> packageManager.getLaunchIntentForPackage("com.google.android.youtube")
                    ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/@HazardGamerzOfficial"))
                "whatsapp" -> packageManager.getLaunchIntentForPackage("com.whatsapp")
                "instagram" -> packageManager.getLaunchIntentForPackage("com.instagram.android")
                "chrome" -> packageManager.getLaunchIntentForPackage("com.android.chrome")
                "camera" -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                "dialer", "call" -> Intent(Intent.ACTION_DIAL)
                "settings" -> Intent(Settings.ACTION_SETTINGS)
                else -> null
            }
            intent?.let {
                try {
                    it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(it)
                } catch (_: Exception) {}
            }
        }

        @JavascriptInterface
        fun speak(text: String, gender: String, voiceName: String) {
            if (!ttsReady) return
            runOnUiThread {
                val engine = tts ?: return@runOnUiThread
                engine.setPitch(
                    when (gender.lowercase()) {
                        "female" -> 1.18f
                        "male" -> 0.88f
                        else -> 1.0f
                    }
                )
                if (voiceName.isNotEmpty()) {
                    val match = engine.voices?.firstOrNull { it.name.equals(voiceName, ignoreCase = true) }
                    if (match != null) engine.voice = match
                }
                engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "hg_utt")
            }
        }

        @JavascriptInterface
        fun searchWeb(query: String): String {
            return try {
                val encoded = URLEncoder.encode(query, "UTF-8")
                // 1. Wikipedia REST Summary
                val wpReq = Request.Builder()
                    .url("https://en.wikipedia.org/api/rest_v1/page/summary/$encoded")
                    .header("User-Agent", "HazardGamerzAI/1.0")
                    .build()
                client.newCall(wpReq).execute().use { res ->
                    if (res.isSuccessful) {
                        val body = res.body?.string() ?: ""
                        val json = JSONObject(body)
                        val extract = json.optString("extract", "")
                        if (extract.isNotEmpty() && json.optString("type") != "disambiguation") {
                            val out = JSONObject()
                            out.put("text", extract.split(Regex("(?<=[.!?])\\s+")).take(3).joinToString(" "))
                            out.put("url", json.optJSONObject("content_urls")?.optJSONObject("mobile")?.optString("page", "") ?: "")
                            return out.toString()
                        }
                    }
                }
                // 2. DuckDuckGo HTML Snippet Fallback (no CORS block in native Kotlin)
                val ddgReq = Request.Builder()
                    .url("https://html.duckduckgo.com/html/?q=$encoded")
                    .header("User-Agent", "Mozilla/5.0")
                    .build()
                client.newCall(ddgReq).execute().use { res ->
                    if (res.isSuccessful) {
                        val doc = Jsoup.parse(res.body?.string() ?: "")
                        val snippet = doc.selectFirst(".result__snippet")?.text()?.trim() ?: ""
                        val link = doc.selectFirst(".result__a")?.attr("href") ?: ""
                        if (snippet.isNotEmpty()) {
                            val out = JSONObject()
                            out.put("text", snippet)
                            out.put("url", link)
                            return out.toString()
                        }
                    }
                }
                ""
            } catch (_: Exception) {
                ""
            }
        }
    }
}
