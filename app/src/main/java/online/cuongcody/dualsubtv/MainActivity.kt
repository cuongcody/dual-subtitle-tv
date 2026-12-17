package online.cuongcody.dualsubtv

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private var lanServer: LanRemoteServer? = null
    private val ioExecutor = Executors.newCachedThreadPool()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.textZoom = 100
            isFocusable = true
            isFocusableInTouchMode = true
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            addJavascriptInterface(TvJsBridge(), "AndroidBridge")
        }
        setContentView(webView)
        webView.requestFocus()

        lanServer = LanRemoteServer(8765) { action, payload ->
            runOnUiThread {
                val safePayload = JSONObject.quote(payload.toString())
                webView.evaluateJavascript(
                    "window.onLanRemoteCommand && window.onLanRemoteCommand('$action', JSON.parse($safePayload));",
                    null
                )
            }
        }.also { it.start() }

        val html = assets.open("tv-ui/index.html").bufferedReader(Charsets.UTF_8).use { it.readText() }
        // Use a real HTTPS origin so YouTube IFrame Player embeds without Error 150/153
        webView.loadDataWithBaseURL(
            "https://cuongcody.online/",
            html,
            "text/html",
            "UTF-8",
            null
        )
    }

    override fun onDestroy() {
        lanServer?.stop()
        ioExecutor.shutdownNow()
        webView.destroy()
        super.onDestroy()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val mapped = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> "OK"
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> "LEFT"
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> "RIGHT"
            KeyEvent.KEYCODE_DPAD_UP -> "UP"
            KeyEvent.KEYCODE_DPAD_DOWN -> "DOWN"
            KeyEvent.KEYCODE_MENU -> "MENU"
            KeyEvent.KEYCODE_BACK -> "BACK"
            else -> null
        }
        if (mapped != null) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                webView.evaluateJavascript("window.onTvKey && window.onTvKey('$mapped');", null)
            }
            // Consume both ACTION_DOWN and ACTION_UP so Android/WebView doesn't double-trigger or steal focus
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun resolveCallback(callbackId: String, jsonResult: String) {
        runOnUiThread {
            val quoted = JSONObject.quote(jsonResult)
            webView.evaluateJavascript(
                "window.__resolveAndroidCall && window.__resolveAndroidCall('$callbackId', $quoted);",
                null
            )
        }
    }

    inner class TvJsBridge {
        @JavascriptInterface
        fun exitApp() {
            runOnUiThread { finish() }
        }

        @JavascriptInterface
        fun getRemoteUrl(): String {
            return "http://${LanRemoteServer.getLocalIpv4Address()}:8765"
        }

        @JavascriptInterface
        fun fetchYouTubeVideo(callbackId: String, videoId: String, lang: String) {
            ioExecutor.execute {
                val res = try {
                    NetBridge.fetchYouTubeVideo(videoId, lang)
                } catch (e: Exception) {
                    JSONObject().put("ok", false).put("error", e.message ?: "Fetch failed").toString()
                }
                resolveCallback(callbackId, res)
            }
        }

        @JavascriptInterface
        fun translateMicrosoftBatch(callbackId: String, textsJson: String, targetLang: String) {
            ioExecutor.execute {
                val res = try {
                    NetBridge.translateMicrosoftBatch(textsJson, targetLang)
                } catch (e: Exception) {
                    JSONObject().put("ok", false).put("error", e.message ?: "Microsoft failed").toString()
                }
                resolveCallback(callbackId, res)
            }
        }

        @JavascriptInterface
        fun translateGoogle(callbackId: String, text: String, targetLang: String) {
            ioExecutor.execute {
                val res = try {
                    NetBridge.translateGoogle(text, targetLang)
                } catch (e: Exception) {
                    JSONObject().put("ok", false).put("error", e.message ?: "Google failed").toString()
                }
                resolveCallback(callbackId, res)
            }
        }

        @JavascriptInterface
        fun callCloudAi(callbackId: String, endpoint: String, bodyJson: String, password: String) {
            ioExecutor.execute {
                val res = try {
                    NetBridge.callCloudAi(endpoint, bodyJson, password)
                } catch (e: Exception) {
                    JSONObject().put("ok", false).put("error", e.message ?: "Cloud AI failed").toString()
                }
                resolveCallback(callbackId, res)
            }
        }

        @JavascriptInterface
        fun fetchDatamuseIpaBatch(callbackId: String, wordsJson: String) {
            ioExecutor.execute {
                val res = try {
                    NetBridge.fetchDatamuseIpaBatch(wordsJson)
                } catch (e: Exception) {
                    JSONObject().put("ok", false).put("error", e.message ?: "IPA failed").toString()
                }
                resolveCallback(callbackId, res)
            }
        }
    }
}
