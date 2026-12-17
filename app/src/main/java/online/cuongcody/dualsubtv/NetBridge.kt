package online.cuongcody.dualsubtv

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object NetBridge {
    private const val INNERTUBE_URL = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false"
    private const val ANDROID_UA = "com.google.android.youtube/20.10.38 (Linux; U; Android 14)"
    private const val CLOUD_BASE_URL = "https://cuongcody.online/dual-subtitle-studio/api/ai"

    @Volatile
    private var msToken: String = ""

    @Volatile
    private var msTokenExpiresAt: Long = 0L

    private fun httpRequest(
        urlStr: String,
        method: String = "GET",
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
        timeoutMs: Int = 25000
    ): Pair<Int, String> {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12000
            readTimeout = timeoutMs
            instanceFollowRedirects = true
            for ((k, v) in headers) {
                setRequestProperty(k, v)
            }
            if (body != null) {
                doOutput = true
            }
        }
        return try {
            if (body != null) {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else {
                ""
            }
            Pair(code, text)
        } finally {
            conn.disconnect()
        }
    }

    fun fetchYouTubeVideo(videoId: String, preferredLang: String = "en"): String {
        val payload = JSONObject().apply {
            put("videoId", videoId)
            put(
                "context",
                JSONObject().put(
                    "client",
                    JSONObject()
                        .put("clientName", "ANDROID")
                        .put("clientVersion", "20.10.38")
                        .put("hl", "en")
                        .put("gl", "US")
                )
            )
        }

        val (code, resp) = httpRequest(
            urlStr = INNERTUBE_URL,
            method = "POST",
            headers = mapOf(
                "Content-Type" to "application/json",
                "User-Agent" to ANDROID_UA
            ),
            body = payload.toString()
        )
        if (code !in 200..299) {
            return JSONObject().put("ok", false).put("error", "YouTube HTTP $code").toString()
        }

        val data = JSONObject(resp)
        val details = data.optJSONObject("videoDetails")
        val title = details?.optString("title", "") ?: ""
        val author = details?.optString("author", "") ?: ""

        val tracksArr = data.optJSONObject("captions")
            ?.optJSONObject("playerCaptionsTracklistRenderer")
            ?.optJSONArray("captionTracks")

        if (tracksArr == null || tracksArr.length() == 0) {
            val status = data.optJSONObject("playabilityStatus")?.optString("status", "") ?: ""
            val reason = data.optJSONObject("playabilityStatus")?.optString("reason", "") ?: ""
            return JSONObject()
                .put("ok", true)
                .put("title", title)
                .put("author", author)
                .put("tracks", JSONArray())
                .put("timedText", "")
                .put("error", if (reason.isNotEmpty()) "$status: $reason" else "No captions found")
                .toString()
        }

        val tracksOut = JSONArray()
        var chosenBaseUrl = ""
        var chosenLang = ""
        val pref = preferredLang.lowercase()

        for (i in 0 until tracksArr.length()) {
            val t = tracksArr.getJSONObject(i)
            val lang = t.optString("languageCode", "")
            val kind = t.optString("kind", "")
            val isAuto = kind == "asr"
            val name = t.optJSONObject("name")?.optString("simpleText", "")?.ifEmpty { lang } ?: lang
            val baseUrl = t.optString("baseUrl", "")

            tracksOut.put(
                JSONObject()
                    .put("languageCode", lang)
                    .put("name", name)
                    .put("isAuto", isAuto)
            )

            val langLower = lang.lowercase()
            if (chosenBaseUrl.isEmpty()) {
                chosenBaseUrl = baseUrl
                chosenLang = lang
            } else if (langLower == pref && !isAuto) {
                chosenBaseUrl = baseUrl
                chosenLang = lang
            } else if (langLower.startsWith(pref) && chosenLang.lowercase() != pref) {
                chosenBaseUrl = baseUrl
                chosenLang = lang
            }
        }

        // Request json3 format first (includes per-word tOffsetMs for Karaoke!)
        // Note: InnerTube ANDROID baseUrl already contains "fmt=srv3", so replace it with "fmt=json3".
        val fmtRegex = Regex("([?&])fmt=[^&]+")
        val json3Url = if (fmtRegex.containsMatchIn(chosenBaseUrl)) {
            chosenBaseUrl.replace(fmtRegex, "$1fmt=json3")
        } else {
            "$chosenBaseUrl&fmt=json3"
        }
        val (capCode, capBody) = httpRequest(json3Url, headers = mapOf("User-Agent" to ANDROID_UA))
        val finalBody = if (capCode in 200..299 && capBody.trimStart().startsWith("{")) {
            capBody
        } else {
            val (xmlCode, xmlBody) = httpRequest(chosenBaseUrl, headers = mapOf("User-Agent" to ANDROID_UA))
            if (xmlCode in 200..299 && xmlBody.isNotBlank()) xmlBody else capBody
        }

        return JSONObject()
            .put("ok", true)
            .put("videoId", videoId)
            .put("title", title)
            .put("author", author)
            .put("selectedLang", chosenLang)
            .put("tracks", tracksOut)
            .put("timedText", finalBody)
            .toString()
    }

    @Synchronized
    private fun getMicrosoftToken(): String {
        val now = System.currentTimeMillis()
        if (msToken.isNotEmpty() && now < msTokenExpiresAt) {
            return msToken
        }
        val (code, token) = httpRequest("https://edge.microsoft.com/translate/auth")
        if (code !in 200..299 || token.isBlank()) {
            throw IllegalStateException("Microsoft auth HTTP $code")
        }
        msToken = token.trim()
        msTokenExpiresAt = now + 7 * 60 * 1000L
        return msToken
    }

    fun translateMicrosoftBatch(textsJson: String, targetLang: String): String {
        val input = JSONArray(textsJson)
        val bodyArr = JSONArray()
        for (i in 0 until input.length()) {
            bodyArr.put(JSONObject().put("Text", input.optString(i, "")))
        }

        val msLang = when (targetLang) {
            "zh-CN" -> "zh-Hans"
            "zh-TW" -> "zh-Hant"
            else -> targetLang.ifBlank { "vi" }
        }
        val token = getMicrosoftToken()
        val url = "https://api-edge.cognitive.microsofttranslator.com/translate?api-version=3.0&to=${
            URLEncoder.encode(msLang, "UTF-8")
        }"

        val (code, resp) = httpRequest(
            urlStr = url,
            method = "POST",
            headers = mapOf(
                "Authorization" to "Bearer $token",
                "Content-Type" to "application/json"
            ),
            body = bodyArr.toString()
        )
        if (code !in 200..299) {
            throw IllegalStateException("Microsoft Translate HTTP $code")
        }

        val parsed = JSONArray(resp)
        val out = JSONArray()
        for (i in 0 until parsed.length()) {
            val tr = parsed.optJSONObject(i)
                ?.optJSONArray("translations")
                ?.optJSONObject(0)
                ?.optString("text", "") ?: ""
            out.put(tr.trim())
        }
        return JSONObject().put("ok", true).put("translations", out).toString()
    }

    fun translateGoogle(text: String, targetLang: String): String {
        val q = URLEncoder.encode(text, "UTF-8")
        val tl = URLEncoder.encode(targetLang.ifBlank { "vi" }, "UTF-8")
        val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$tl&dt=t&q=$q"
        val (code, resp) = httpRequest(url)
        if (code !in 200..299) {
            throw IllegalStateException("Google Translate HTTP $code")
        }
        val arr = JSONArray(resp)
        val segs = arr.optJSONArray(0)
        val sb = StringBuilder()
        if (segs != null) {
            for (i in 0 until segs.length()) {
                val seg = segs.optJSONArray(i)
                if (seg != null) sb.append(seg.optString(0, ""))
            }
        }
        return JSONObject().put("ok", true).put("translatedText", sb.toString().trim()).toString()
    }

    fun callCloudAi(endpoint: String, bodyJson: String, password: String): String {
        val cleanEp = endpoint.trim().trimStart('/')
        val (code, resp) = httpRequest(
            urlStr = "$CLOUD_BASE_URL/$cleanEp",
            method = "POST",
            headers = mapOf(
                "Content-Type" to "application/json",
                "Authorization" to "Bearer ${password.trim()}"
            ),
            body = bodyJson,
            timeoutMs = 40000
        )
        if (code !in 200..299) {
            val errMsg = try {
                JSONObject(resp).optString("error", "Cloud AI HTTP $code")
            } catch (_: Exception) {
                "Cloud AI HTTP $code"
            }
            return JSONObject().put("ok", false).put("error", errMsg).toString()
        }
        return resp
    }

    fun fetchDatamuseIpaBatch(wordsJson: String): String {
        val words = JSONArray(wordsJson)
        val result = JSONObject()
        val limit = minOf(words.length(), 40)
        for (i in 0 until limit) {
            val w = words.optString(i, "").trim().lowercase()
            if (w.isEmpty()) continue
            try {
                val url = "https://api.datamuse.com/words?sp=${URLEncoder.encode(w, "UTF-8")}&md=r&qe=sp&max=1&ipa=1"
                val (code, resp) = httpRequest(url, timeoutMs = 8000)
                if (code in 200..299) {
                    val arr = JSONArray(resp)
                    val tags = arr.optJSONObject(0)?.optJSONArray("tags")
                    if (tags != null) {
                        for (j in 0 until tags.length()) {
                            val tag = tags.optString(j, "")
                            if (tag.startsWith("ipa_pron:")) {
                                val raw = tag.removePrefix("ipa_pron:").trim()
                                if (raw.isNotEmpty()) {
                                    result.put(w, "/$raw/")
                                }
                                break
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                // Skip failed word
            }
        }
        return JSONObject().put("ok", true).put("data", result).toString()
    }
}
