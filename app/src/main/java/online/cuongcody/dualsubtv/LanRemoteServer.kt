package online.cuongcody.dualsubtv

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors

/**
 * Ultra-lightweight HTTP server running on the TV (port 8765) so the user can scan a QR code
 * from their iPhone/laptop on the same Wi-Fi to paste YouTube links, configure Cloud AI password,
 * and control playback without typing on the TV remote.
 */
class LanRemoteServer(
    private val port: Int = 8765,
    private val onCommand: (action: String, payload: JSONObject) -> Unit
) {
    private var serverSocket: ServerSocket? = null
    private val executor = Executors.newCachedThreadPool()

    @Volatile
    private var running = false

    fun start() {
        if (running) return
        running = true
        executor.execute {
            try {
                val socket = ServerSocket(port)
                serverSocket = socket
                while (running) {
                    val client = socket.accept()
                    executor.execute { handleClient(client) }
                }
            } catch (_: Exception) {
                // Socket closed on stop
            }
        }
    }

    fun stop() {
        running = false
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 8000
            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0]
            val path = parts[1].substringBefore("?")

            var contentLength = 0
            while (true) {
                val header = reader.readLine() ?: break
                if (header.isEmpty()) break
                if (header.lowercase().startsWith("content-length:")) {
                    contentLength = header.substringAfter(":").trim().toIntOrNull() ?: 0
                }
            }

            val body = if (contentLength in 1..65536) {
                val buf = CharArray(contentLength)
                var read = 0
                while (read < contentLength) {
                    val n = reader.read(buf, read, contentLength - read)
                    if (n <= 0) break
                    read += n
                }
                String(buf, 0, read)
            } else {
                ""
            }

            val out = s.getOutputStream()
            when {
                method == "GET" && path == "/" -> {
                    sendResponse(out, 200, "text/html; charset=utf-8", MOBILE_REMOTE_HTML)
                }
                method == "POST" && path == "/api/play" -> {
                    val json = parseJson(body)
                    onCommand("play", json)
                    sendResponse(out, 200, "application/json", """{"ok":true}""")
                }
                method == "POST" && path == "/api/settings" -> {
                    val json = parseJson(body)
                    onCommand("settings", json)
                    sendResponse(out, 200, "application/json", """{"ok":true}""")
                }
                method == "POST" && path == "/api/control" -> {
                    val json = parseJson(body)
                    onCommand("control", json)
                    sendResponse(out, 200, "application/json", """{"ok":true}""")
                }
                else -> {
                    sendResponse(out, 404, "text/plain", "Not Found")
                }
            }
        }
    }

    private fun parseJson(raw: String): JSONObject {
        return try {
            if (raw.isBlank()) JSONObject() else JSONObject(raw)
        } catch (_: Exception) {
            JSONObject()
        }
    }

    private fun sendResponse(out: OutputStream, status: Int, contentType: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val statusText = if (status == 200) "OK" else "Not Found"
        val headers = buildString {
            append("HTTP/1.1 $status $statusText\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(headers.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    companion object {
        fun getLocalIpv4Address(): String {
            try {
                val interfaces = NetworkInterface.getNetworkInterfaces()
                while (interfaces.hasMoreElements()) {
                    val nif = interfaces.nextElement()
                    if (!nif.isUp || nif.isLoopback) continue
                    val addrs = nif.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            return addr.hostAddress ?: continue
                        }
                    }
                }
            } catch (_: Exception) {
            }
            return "127.0.0.1"
        }

        private val MOBILE_REMOTE_HTML = """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<title>Dual Subtitle TV Remote</title>
<style>
  :root { color-scheme: dark; }
  * { box-sizing: border-box; }
  body { margin: 0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; background: #0b1120; color: #f8fafc; padding: 18px; }
  .wrap { max-width: 480px; margin: 0 auto; display: flex; flex-direction: column; gap: 14px; }
  h1 { margin: 0; font-size: 20px; }
  .sub { margin: 2px 0 0; font-size: 13px; color: #94a3b8; }
  .card { background: #111827; border: 1px solid #1f2937; border-radius: 14px; padding: 14px; display: flex; flex-direction: column; gap: 10px; }
  label { font-size: 12px; font-weight: 600; color: #94a3b8; display: block; margin-bottom: 4px; }
  input, select { width: 100%; padding: 11px 12px; border-radius: 10px; border: 1px solid #334155; background: #0f172a; color: #f8fafc; font-size: 15px; }
  button { appearance: none; border: none; border-radius: 10px; padding: 12px 14px; font-size: 15px; font-weight: 700; cursor: pointer; }
  .btn-primary { background: #4f46e5; color: #fff; }
  .btn-ctrl { background: #1e293b; color: #f8fafc; border: 1px solid #334155; }
  .grid-4 { display: grid; grid-template-columns: repeat(2, 1fr); gap: 8px; }
  .row { display: flex; align-items: center; justify-content: space-between; font-size: 14px; }
  .row input[type="checkbox"] { width: 20px; height: 20px; }
  .msg { font-size: 13px; color: #34d399; min-height: 18px; }
</style>
</head>
<body>
<div class="wrap">
  <div>
    <h1>📺 Dual Subtitle TV Remote</h1>
    <p class="sub">Paste a YouTube link to play directly on your TCL TV</p>
  </div>

  <div class="card">
    <div>
      <label for="yt-url">YouTube URL or Video ID</label>
      <input id="yt-url" type="text" placeholder="https://www.youtube.com/watch?v=..." autocomplete="off">
    </div>
    <button class="btn-primary" id="btn-play">▶ Play on TV</button>
    <div class="msg" id="play-msg"></div>
  </div>

  <div class="card">
    <label>Playback &amp; Sentence Controls</label>
    <div class="grid-4">
      <button class="btn-ctrl" data-cmd="prev">⏮ Prev Line</button>
      <button class="btn-ctrl" data-cmd="next">⏭ Next Line</button>
      <button class="btn-ctrl" data-cmd="repeat">↻ Repeat Line</button>
      <button class="btn-ctrl" data-cmd="toggle">⏯ Play / Pause</button>
      <button class="btn-ctrl" data-cmd="blur">👁 Toggle Blur</button>
      <button class="btn-ctrl" data-cmd="menu">⚙ TV Menu</button>
    </div>
  </div>

  <div class="card">
    <div>
      <label for="provider">Translation Engine</label>
      <select id="provider">
        <optgroup label="Free (No API Key)">
          <option value="microsoft">Microsoft Translate (Natural — Default)</option>
          <option value="google">Google Translate</option>
        </optgroup>
        <optgroup label="Private Cloud AI (Password)">
          <option value="vps_claude">Cloud · Claude AI</option>
          <option value="vps_gemini">Cloud · Gemini AI</option>
        </optgroup>
      </select>
    </div>
    <div>
      <label for="target-lang">Target Language</label>
      <select id="target-lang">
        <option value="vi">Vietnamese</option>
        <option value="en">English</option>
        <option value="ja">Japanese</option>
        <option value="ko">Korean</option>
        <option value="zh-CN">Chinese (Simplified)</option>
        <option value="fr">French</option>
        <option value="es">Spanish</option>
      </select>
    </div>
    <div>
      <label for="cloud-pass">Cloud AI Access Password (optional)</label>
      <input id="cloud-pass" type="password" placeholder="Enter password for Cloud AI…">
    </div>
    <label class="row"><span>Show IPA Phonetics</span><input id="opt-ipa" type="checkbox" checked></label>
    <label class="row"><span>Karaoke Word Highlight</span><input id="opt-karaoke" type="checkbox" checked></label>
    <label class="row"><span>Blur Translation</span><input id="opt-blur" type="checkbox"></label>
    <button class="btn-primary" id="btn-save">Save Settings to TV</button>
    <div class="msg" id="save-msg"></div>
  </div>
</div>
<script>
  const post = (url, data) => fetch(url, { method: 'POST', headers: {'Content-Type':'application/json'}, body: JSON.stringify(data) });
  document.getElementById('btn-play').onclick = async () => {
    const url = document.getElementById('yt-url').value.trim();
    if (!url) return;
    await post('/api/play', { url });
    document.getElementById('play-msg').textContent = '✓ Sent to TV!';
  };
  for (const btn of document.querySelectorAll('[data-cmd]')) {
    btn.onclick = () => post('/api/control', { command: btn.dataset.cmd });
  }
  document.getElementById('btn-save').onclick = async () => {
    await post('/api/settings', {
      provider: document.getElementById('provider').value,
      targetLang: document.getElementById('target-lang').value,
      cloudPassword: document.getElementById('cloud-pass').value.trim(),
      showPhonetics: document.getElementById('opt-ipa').checked,
      karaokeHighlight: document.getElementById('opt-karaoke').checked,
      blurTranslation: document.getElementById('opt-blur').checked
    });
    document.getElementById('save-msg').textContent = '✓ Settings applied on TV!';
  };
</script>
</body>
</html>
        """.trimIndent()
    }
}
