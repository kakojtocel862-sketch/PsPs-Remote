package app.psps.remote

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel

class RemoteViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("psps", 0)
    val client = RemoteClient()

    var host by mutableStateOf(prefs.getString("host", "") ?: "")
    var code by mutableStateOf(prefs.getString("code", "") ?: "")
    var paired by mutableStateOf(host.isNotBlank() && code.length == 4)
        private set

    init { if (paired) client.connect(host, code) }

    fun pair(h: String, c: String) {
        host = h.trim(); code = c.trim()
        prefs.edit().putString("host", host).putString("code", code).apply()
        paired = true
        client.connect(host, code)
    }

    fun unpair() {
        client.disconnect()
        prefs.edit().remove("code").apply()
        code = ""; paired = false
    }

    override fun onCleared() = client.disconnect()
}
