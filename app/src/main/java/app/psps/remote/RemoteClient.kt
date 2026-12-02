package app.psps.remote

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

/** То, что плеер сообщает пульту (сообщение t = "state"). */
data class PlayerState(
    val mode: String = "",
    val has: Boolean = false,
    val title: String = "",
    val sub: String = "",
    val pos: Double = 0.0,
    val dur: Double = 0.0,
    val paused: Boolean = false,
    val live: Boolean = false,
    val fav: Boolean = false,
)

enum class Link { OFF, WAIT, ON }

/**
 * Клиент протокола пульта PsPs. Каждое сообщение — JSON с полями room (4-значный код) и id.
 * Пульт → плеер: hello, btn{b}, toggle, seekby{s}, seek{f 0..1}, digits{n}, search{q}, url{url}, playlist{text}.
 * Плеер → пульт: state{mode,has,title,sub,pos,dur,paused,live,fav}.
 * Мост (relay.py) просто пересылает сообщения всем остальным клиентам /ws.
 */
class RemoteClient {
    private val http = OkHttpClient.Builder()
        .pingInterval(15, TimeUnit.SECONDS)
        .connectTimeout(4, TimeUnit.SECONDS)
        .build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var ws: WebSocket? = null
    @Volatile private var room = ""
    @Volatile private var lastSeen = 0L
    @Volatile private var open = false
    private var loop: Job? = null

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()
    private val _link = MutableStateFlow(Link.OFF)
    val link: StateFlow<Link> = _link.asStateFlow()

    fun connect(host: String, room: String) {
        disconnect()
        this.room = room
        var h = host.trim().removePrefix("http://").removePrefix("ws://").substringBefore('/')
        if (':' !in h) h += ":8765"
        val url = "ws://$h/ws"
        loop = scope.launch {
            while (isActive) {
                if (ws == null) openSocket(url)
                send(JSONObject().put("t", "hello"))
                delay(2500)
                _link.value = when {
                    !open -> Link.OFF
                    System.currentTimeMillis() - lastSeen < 6000 -> Link.ON
                    else -> Link.WAIT
                }
            }
        }
    }

    fun disconnect() {
        loop?.cancel(); loop = null
        ws?.close(1000, null); ws = null
        open = false; lastSeen = 0
        _link.value = Link.OFF
        _state.value = PlayerState()
    }

    private fun openSocket(url: String) {
        val req = try { Request.Builder().url(url).build() } catch (_: IllegalArgumentException) { return }
        var self: WebSocket? = null
        self = http.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                open = true
                send(JSONObject().put("t", "hello"))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val m = try { JSONObject(text) } catch (_: Exception) { return }
                if (m.optString("room") != room) return
                lastSeen = System.currentTimeMillis()
                if (m.optString("t") == "state") {
                    _state.value = PlayerState(
                        mode = m.optString("mode"),
                        has = m.optBoolean("has"),
                        title = m.optString("title"),
                        sub = m.optString("sub"),
                        pos = m.optDouble("pos", 0.0),
                        dur = m.optDouble("dur", 0.0),
                        paused = m.optBoolean("paused"),
                        live = m.optBoolean("live"),
                        fav = m.optBoolean("fav"),
                    )
                    _link.value = Link.ON
                }
            }

            private fun gone(webSocket: WebSocket) {
                if (webSocket === ws) { ws = null; open = false }
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = gone(webSocket)
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = gone(webSocket)
        })
        ws = self
    }

    fun send(o: JSONObject) {
        o.put("room", room).put("id", UUID.randomUUID().toString().take(8))
        ws?.send(o.toString())
    }

    fun btn(b: String) = send(JSONObject().put("t", "btn").put("b", b))
    fun toggle() = send(JSONObject().put("t", "toggle"))
    fun seekBy(s: Int) = send(JSONObject().put("t", "seekby").put("s", s))
    fun seek(f: Double) = send(JSONObject().put("t", "seek").put("f", f))
    fun digits(n: String) = send(JSONObject().put("t", "digits").put("n", n))
    fun search(q: String) = send(JSONObject().put("t", "search").put("q", q))
    fun url(u: String) = send(JSONObject().put("t", "url").put("url", u))
    fun playlist(text: String) = send(JSONObject().put("t", "playlist").put("text", text))
}
