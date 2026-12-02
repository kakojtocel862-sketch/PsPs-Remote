package app.psps.remote

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Mint = Color(0xFF7EE0C0)
private val Pink = Color(0xFFF5A8D8)

fun hms(sec: Double): String {
    val s = sec.toInt().coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

/** Читает текстовый файл (плейлист), но не больше ~1.5 МБ; иначе null. */
private fun readLimited(ctx: Context, uri: Uri): String? =
    ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { r ->
        val sb = StringBuilder()
        val buf = CharArray(8192)
        while (true) {
            val n = r.read(buf)
            if (n < 0) break
            sb.append(buf, 0, n)
            if (sb.length > 1_500_000) return@use null
        }
        sb.toString()
    }

@Composable
fun PairScreen(vm: RemoteViewModel) {
    var host by remember { mutableStateOf(vm.host) }
    var code by remember { mutableStateOf(vm.code) }
    val ok = host.isNotBlank() && code.length == 4
    Box(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Пульт PsPs", fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Text(
                "Запустите relay.py на компьютере (он напечатает адрес вида 192.168.1.5:8765), " +
                    "откройте плеер и найдите код в «Настройки → Пульт на телефоне».",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .7f),
            )
            OutlinedTextField(
                host, { host = it }, label = { Text("Адрес моста") }, singleLine = true,
                placeholder = { Text("192.168.1.5:8765") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
            )
            OutlinedTextField(
                code, { code = it.filter(Char::isDigit).take(4) }, label = { Text("Код (4 цифры)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (ok) vm.pair(host, code) }),
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
            )
            Button(
                onClick = { vm.pair(host, code) }, enabled = ok,
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text("Подключить", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
fun RemoteScreen(vm: RemoteViewModel) {
    val c = vm.client
    val st by c.state.collectAsStateWithLifecycle()
    val link by c.link.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    val toast = { msg: String -> Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show() }

    var drag by remember { mutableStateOf<Float?>(null) }
    var lastSent by remember { mutableLongStateOf(0L) }
    var showNum by remember { mutableStateOf(false) }
    var digits by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }

    val mic = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val t = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (t != null) { query = t; c.search(t) }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { readLimited(ctx, uri) }.getOrNull() }
            if (text == null) toast("Файл не прочитан или слишком большой") else { c.playlist(text); toast("Плейлист отправлен") }
        }
    }

    val mode = if (st.has) (if (st.paused) "Пауза" else if (st.live) "В эфире" else "Играет")
    else when (st.mode) { "home" -> "Главная"; "video" -> "Видео"; "iptv" -> "IPTV"; else -> "Меню" }
    val frac = if (st.dur > 0) (st.pos / st.dur).toFloat().coerceIn(0f, 1f) else 0f

    Box(Modifier.fillMaxSize().systemBarsPadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 520.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // --- шапка ---
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Пульт PsPs", fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (link == Link.ON) cs.primaryContainer else cs.surfaceContainerHigh,
                ) {
                    Text(
                        when (link) { Link.ON -> "подключено · ${vm.code}"; Link.WAIT -> "ждём плеер…"; Link.OFF -> "нет связи" },
                        Modifier.padding(horizontal = 14.dp, vertical = 7.dp), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        color = if (link == Link.ON) cs.onPrimaryContainer else cs.onSurface,
                    )
                }
                TextButton({ vm.unpair() }) { Text("Сменить") }
            }

            // --- что играет ---
            Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer)) {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Text(mode.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                        color = cs.onSurface.copy(alpha = .6f))
                    Text(st.title.ifBlank { "Ничего не выбрано" }, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (st.sub.isNotBlank()) Text(st.sub, color = cs.onSurface.copy(alpha = .6f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Slider(
                        value = drag ?: frac, enabled = st.has && st.dur > 0,
                        onValueChange = {
                            drag = it
                            val n = System.currentTimeMillis()
                            if (n - lastSent > 120) { lastSent = n; c.seek(it.toDouble()) }
                        },
                        onValueChangeFinished = { drag?.let { c.seek(it.toDouble()) }; drag = null },
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (st.has) hms(st.pos) else "", fontSize = 13.sp, color = cs.onSurface.copy(alpha = .6f))
                        Text(if (st.has) (if (st.live) "буфер 30 мин" else hms(st.dur)) else "", fontSize = 13.sp,
                            color = cs.onSurface.copy(alpha = .6f))
                    }
                }
            }

            // --- транспорт ---
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                PressButton({ c.btn("l1") }, Modifier.weight(1f), description = "Предыдущий") { Text("⏮") }
                PressButton({ c.seekBy(-15) }, Modifier.weight(1f), description = "Назад 15 секунд") { Text("−15", fontSize = 18.sp) }
                PressButton({ c.toggle() }, Modifier.weight(1.6f), description = "Пауза или воспроизведение",
                    container = cs.primary, content = cs.onPrimary) { Text(if (st.has && !st.paused) "❚❚" else "▶", fontSize = 28.sp) }
                PressButton({ c.seekBy(15) }, Modifier.weight(1f), description = "Вперёд 15 секунд") { Text("+15", fontSize = 18.sp) }
                PressButton({ c.btn("r1") }, Modifier.weight(1f), description = "Следующий") { Text("⏭") }
            }

            // --- крестовина и кнопки ---
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Pad3(
                    Modifier.weight(1f),
                    up = { PressButton({ c.btn("up") }, Modifier.fillMaxSize(), "Вверх", repeat = true, round = true) { Text("▲") } },
                    left = { PressButton({ c.btn("left") }, Modifier.fillMaxSize(), "Влево", repeat = true, round = true) { Text("◀") } },
                    center = { PressButton({ c.btn("cross") }, Modifier.fillMaxSize(), "OK", round = true,
                        container = cs.primaryContainer, content = cs.onPrimaryContainer) { Text("OK", fontSize = 16.sp) } },
                    right = { PressButton({ c.btn("right") }, Modifier.fillMaxSize(), "Вправо", repeat = true, round = true) { Text("▶") } },
                    down = { PressButton({ c.btn("down") }, Modifier.fillMaxSize(), "Вниз", repeat = true, round = true) { Text("▼") } },
                )
                Pad3(
                    Modifier.weight(1f),
                    up = { PressButton({ c.btn("tri") }, Modifier.fillMaxSize(), "Треугольник", round = true, content = Mint) { Text("△") } },
                    left = { PressButton({ c.btn("sq") }, Modifier.fillMaxSize(), "Квадрат", round = true, content = Pink) { Text("□") } },
                    right = { PressButton({ c.btn("circle") }, Modifier.fillMaxSize(), "Круг, назад", round = true, content = cs.error) { Text("○") } },
                    down = { PressButton({ c.btn("cross") }, Modifier.fillMaxSize(), "Крест, выбрать", round = true,
                        container = cs.primary, content = cs.onPrimary) { Text("✕") } },
                )
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (b in listOf("l2", "l1", "r1", "r2"))
                    PressButton({ c.btn(b) }, Modifier.weight(1f)) { Text(b.uppercase(), fontSize = 18.sp) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PressButton({ c.btn("opt") }, Modifier.weight(1f)) { Text("≡ Меню", fontSize = 17.sp) }
                PressButton({ showNum = !showNum }, Modifier.weight(1f)) { Text("123", fontSize = 17.sp) }
                PressButton({ c.btn("sq") }, Modifier.weight(1f)) { Text(if (st.fav) "★ Избр." else "☆ Избр.", fontSize = 17.sp) }
            }

            // --- номер канала ---
            AnimatedVisibility(showNum) {
                Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("НОМЕР КАНАЛА", fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                            color = cs.onSurface.copy(alpha = .6f))
                        Text(digits.ifEmpty { " " }, fontSize = 34.sp, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth())
                        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "OK")
                        for (row in keys.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (k in row) PressButton({
                                when (k) {
                                    "⌫" -> digits = digits.dropLast(1)
                                    "OK" -> { if (digits.isNotEmpty()) c.digits(digits); digits = "" }
                                    else -> digits = (digits + k).take(3)
                                }
                            }, Modifier.weight(1f), container = if (k == "OK") cs.primary else cs.secondaryContainer,
                                content = if (k == "OK") cs.onPrimary else cs.onSecondaryContainer) { Text(k) }
                        }
                    }
                }
            }

            // --- поиск ---
            Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ПОИСК", fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = cs.onSurface.copy(alpha = .6f))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            query, { query = it }, Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(20.dp),
                            placeholder = { Text("Название канала или видео") },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { c.search(query) }),
                        )
                        PressButton({ c.search(query) }, Modifier.width(52.dp), "Искать", round = true) { Text("⌕") }
                        PressButton({
                            try {
                                mic.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU"))
                            } catch (_: ActivityNotFoundException) { toast("Голосовой ввод недоступен") }
                        }, Modifier.width(52.dp), "Голосовой поиск", round = true) { Text("🎤", fontSize = 18.sp) }
                    }
                }
            }

            // --- отправить на приставку ---
            Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ОТПРАВИТЬ НА ПРИСТАВКУ", fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                        color = cs.onSurface.copy(alpha = .6f))
                    val send = { if (url.isNotBlank()) { c.url(url.trim()); url = ""; toast("Ссылка отправлена") } }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            url, { url = it }, Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(20.dp),
                            placeholder = { Text("Ссылка на поток или видео") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { send() }),
                        )
                        PressButton({ send() }, Modifier.width(52.dp), "Отправить ссылку", round = true) { Text("＋") }
                    }
                    PressButton({ pick.launch("*/*") }, Modifier.fillMaxWidth()) { Text("Загрузить M3U из файла", fontSize = 17.sp) }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
