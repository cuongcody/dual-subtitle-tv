package online.cuongcody.dualsubtv

import org.json.JSONArray
import org.json.JSONObject

/**
 * Fetches YouTube caption tracks through the InnerTube player API.
 *
 * YouTube answers differently per network/device: one client may get a bot check, no tracks,
 * or a caption URL that returns an empty 200 body. We therefore try several clients in order
 * and report a classified error code so the TV UI can explain what went wrong.
 */
object YouTubeCaptionFetcher {
    private const val INNERTUBE_URL = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false"

    private val CLIENTS = listOf(
        InnertubeClient(
            name = "ANDROID",
            version = "20.10.38",
            clientId = 3,
            userAgent = "com.google.android.youtube/20.10.38 (Linux; U; Android 14)",
            deviceFields = mapOf("androidSdkVersion" to 34, "osName" to "Android", "osVersion" to "14")
        ),
        InnertubeClient(
            name = "IOS",
            version = "20.10.4",
            clientId = 5,
            userAgent = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
            deviceFields = mapOf(
                "deviceMake" to "Apple",
                "deviceModel" to "iPhone16,2",
                "osName" to "iPhone",
                "osVersion" to "18.3.2.22D82"
            )
        )
    )

    private val FMT_REGEX = Regex("([?&])fmt=[^&]+")

    private class InnertubeClient(
        val name: String,
        val version: String,
        val clientId: Int,
        val userAgent: String,
        val deviceFields: Map<String, Any>
    )

    private class CaptionTrack(
        val languageCode: String,
        val name: String,
        val isAuto: Boolean,
        val baseUrl: String
    )

    private class PlayerResult(
        val title: String,
        val author: String,
        val playabilityStatus: String,
        val playabilityReason: String,
        val tracks: List<CaptionTrack>
    )

    private class AttemptFailure(val clientName: String, val code: String, val message: String)

    fun fetch(videoId: String, preferredLang: String): String {
        val failures = mutableListOf<AttemptFailure>()
        var title = ""
        var author = ""

        for (client in CLIENTS) {
            val player = try {
                requestPlayer(client, videoId)
            } catch (e: Exception) {
                failures.add(AttemptFailure(client.name, "NETWORK", e.message ?: e.javaClass.simpleName))
                continue
            }
            if (title.isEmpty()) title = player.title
            if (author.isEmpty()) author = player.author

            if (player.tracks.isEmpty()) {
                failures.add(classifyMissingTracks(client.name, player))
                continue
            }

            val track = selectTrack(player.tracks, preferredLang)
            val timedText = try {
                downloadTimedText(track.baseUrl, client.userAgent)
            } catch (e: Exception) {
                failures.add(AttemptFailure(client.name, "NETWORK", e.message ?: e.javaClass.simpleName))
                continue
            }
            if (timedText == null) {
                failures.add(AttemptFailure(client.name, "EMPTY", "Caption file was empty"))
                continue
            }

            return JSONObject()
                .put("ok", true)
                .put("videoId", videoId)
                .put("title", title)
                .put("author", author)
                .put("selectedLang", track.languageCode)
                .put("selectedName", track.name)
                .put("isAuto", track.isAuto)
                .put("client", client.name)
                .put("tracks", tracksToJson(player.tracks))
                .put("timedText", timedText)
                .toString()
        }

        return buildFailureJson(videoId, title, failures)
    }

    private fun requestPlayer(client: InnertubeClient, videoId: String): PlayerResult {
        val clientJson = JSONObject()
            .put("clientName", client.name)
            .put("clientVersion", client.version)
            .put("hl", "en")
            .put("gl", "US")
        for ((key, value) in client.deviceFields) clientJson.put(key, value)

        val payload = JSONObject()
            .put("videoId", videoId)
            .put("context", JSONObject().put("client", clientJson))
            .put("contentCheckOk", true)
            .put("racyCheckOk", true)

        val (code, resp) = NetBridge.httpRequest(
            urlStr = INNERTUBE_URL,
            method = "POST",
            headers = mapOf(
                "Content-Type" to "application/json",
                "User-Agent" to client.userAgent,
                "X-YouTube-Client-Name" to client.clientId.toString(),
                "X-YouTube-Client-Version" to client.version
            ),
            body = payload.toString()
        )
        if (code !in 200..299) throw IllegalStateException("YouTube HTTP $code")

        val data = JSONObject(resp)
        val details = data.optJSONObject("videoDetails")
        val playability = data.optJSONObject("playabilityStatus")
        val tracksArr = data.optJSONObject("captions")
            ?.optJSONObject("playerCaptionsTracklistRenderer")
            ?.optJSONArray("captionTracks")

        return PlayerResult(
            title = details?.optString("title", "") ?: "",
            author = details?.optString("author", "") ?: "",
            playabilityStatus = playability?.optString("status", "") ?: "",
            playabilityReason = playability?.optString("reason", "") ?: "",
            tracks = parseTracks(tracksArr)
        )
    }

    private fun parseTracks(tracksArr: JSONArray?): List<CaptionTrack> {
        if (tracksArr == null) return emptyList()
        val out = ArrayList<CaptionTrack>(tracksArr.length())
        for (i in 0 until tracksArr.length()) {
            val t = tracksArr.optJSONObject(i) ?: continue
            val baseUrl = t.optString("baseUrl", "")
            if (baseUrl.isEmpty()) continue
            val lang = t.optString("languageCode", "")
            val nameObj = t.optJSONObject("name")
            val name = nameObj?.optString("simpleText", "")?.ifEmpty { null }
                ?: nameObj?.optJSONArray("runs")?.optJSONObject(0)?.optString("text", "")?.ifEmpty { null }
                ?: lang
            out.add(CaptionTrack(lang, name, t.optString("kind", "") == "asr", baseUrl))
        }
        return out
    }

    /** Preference: manual exact → manual regional (en-GB) → auto exact/regional → any manual → first. */
    private fun selectTrack(tracks: List<CaptionTrack>, preferredLang: String): CaptionTrack {
        val pref = preferredLang.lowercase()
        val matchesPref = { t: CaptionTrack ->
            val lang = t.languageCode.lowercase()
            lang == pref || lang.startsWith("$pref-")
        }
        return tracks.firstOrNull { !it.isAuto && it.languageCode.lowercase() == pref }
            ?: tracks.firstOrNull { !it.isAuto && matchesPref(it) }
            ?: tracks.firstOrNull { it.isAuto && matchesPref(it) }
            ?: tracks.firstOrNull { !it.isAuto }
            ?: tracks.first()
    }

    /** Returns json3 (has per-word timing for karaoke), falling back to srv3 XML; null when both are empty. */
    private fun downloadTimedText(baseUrl: String, userAgent: String): String? {
        val headers = mapOf("User-Agent" to userAgent)
        val json3Url = if (FMT_REGEX.containsMatchIn(baseUrl)) {
            baseUrl.replace(FMT_REGEX, "$1fmt=json3")
        } else {
            "$baseUrl&fmt=json3"
        }

        val (jsonCode, jsonBody) = NetBridge.httpRequest(json3Url, headers = headers)
        if (jsonCode in 200..299 && isUsableJson3(jsonBody)) return jsonBody

        val xmlUrl = if (FMT_REGEX.containsMatchIn(baseUrl)) {
            baseUrl.replace(FMT_REGEX, "$1fmt=srv3")
        } else {
            "$baseUrl&fmt=srv3"
        }
        val (xmlCode, xmlBody) = NetBridge.httpRequest(xmlUrl, headers = headers)
        if (xmlCode in 200..299 && xmlBody.contains("<p ")) return xmlBody

        if (jsonCode !in 200..299 && xmlCode !in 200..299) {
            throw IllegalStateException("Caption HTTP $jsonCode/$xmlCode")
        }
        return null
    }

    private fun isUsableJson3(body: String): Boolean {
        val trimmed = body.trimStart()
        return trimmed.startsWith("{") && trimmed.contains("\"events\"")
    }

    private fun classifyMissingTracks(clientName: String, player: PlayerResult): AttemptFailure {
        val status = player.playabilityStatus
        val reason = player.playabilityReason
        return when {
            status == "OK" -> AttemptFailure(clientName, "NO_CAPTIONS", "This video has no subtitles")
            status == "LOGIN_REQUIRED" && reason.contains("bot", ignoreCase = true) ->
                AttemptFailure(clientName, "BLOCKED", reason)
            status == "LOGIN_REQUIRED" ->
                AttemptFailure(clientName, "LOGIN_REQUIRED", reason.ifEmpty { "Sign-in required (age or members-only)" })
            status.isNotEmpty() ->
                AttemptFailure(clientName, "UNAVAILABLE", reason.ifEmpty { "Video unavailable ($status)" })
            else -> AttemptFailure(clientName, "NO_CAPTIONS", "No caption tracks returned")
        }
    }

    private fun buildFailureJson(videoId: String, title: String, failures: List<AttemptFailure>): String {
        val primary = pickPrimaryFailure(failures)
        val details = JSONArray()
        for (f in failures) details.put("${f.clientName}: ${f.code} — ${f.message}")
        return JSONObject()
            .put("ok", false)
            .put("videoId", videoId)
            .put("title", title)
            .put("errorCode", primary?.code ?: "UNKNOWN")
            .put("error", describeFailure(primary))
            .put("details", details)
            .toString()
    }

    /** A definitive answer (video truly has no captions / is unavailable) outranks transient ones. */
    private fun pickPrimaryFailure(failures: List<AttemptFailure>): AttemptFailure? {
        val priority = listOf("NO_CAPTIONS", "UNAVAILABLE", "LOGIN_REQUIRED", "BLOCKED", "EMPTY", "NETWORK")
        return failures.minByOrNull { f -> priority.indexOf(f.code).let { if (it < 0) priority.size else it } }
    }

    private fun describeFailure(failure: AttemptFailure?): String {
        if (failure == null) return "Could not load subtitles"
        return when (failure.code) {
            "NO_CAPTIONS" -> "This video has no subtitles. Try another video."
            "UNAVAILABLE" -> "Video unavailable: ${failure.message}"
            "LOGIN_REQUIRED" -> "YouTube requires sign-in for this video: ${failure.message}"
            "BLOCKED" -> "YouTube is temporarily limiting this network. Wait a minute and retry."
            "EMPTY" -> "YouTube returned an empty subtitle file. Retry in a moment."
            "NETWORK" -> "Network error while loading subtitles (${failure.message}). Check the TV's internet."
            else -> failure.message
        }
    }

    private fun tracksToJson(tracks: List<CaptionTrack>): JSONArray {
        val arr = JSONArray()
        for (t in tracks) {
            arr.put(
                JSONObject()
                    .put("languageCode", t.languageCode)
                    .put("name", t.name)
                    .put("isAuto", t.isAuto)
            )
        }
        return arr
    }
}
