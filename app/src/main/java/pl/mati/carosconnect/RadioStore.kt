package pl.mati.carosconnect

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Sklep CAR OS w telefonie: polecane do auta (ten sam plik co w radiu), dodatki i wyszukiwanie w F-Droid.
 * „Zainstaluj w radiu” wysyła komendę – radio pobiera aplikację i otwiera instalator przy najbliższym włączeniu.
 */
object RadioStore {
    private const val URL_STORE = "https://raw.githubusercontent.com/matixpompayt/Car-lanchuer/beta/app/src/main/assets/store.json"

    data class App(val pkg: String, val name: String, val summary: String, val cat: String, val src: String, val badges: List<String>)
    data class Cat(val id: String, val name: String, val emoji: String)

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", "CarOS")
        try {
            if (c.responseCode !in 200..299) throw java.io.IOException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    suspend fun catalog(): Pair<List<Cat>, List<App>> = withContext(Dispatchers.IO) {
        val o = JSONObject(get(URL_STORE))
        val cats = o.optJSONArray("cats")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { Cat(it.getString("id"), it.optString("name"), it.optString("emoji")) } } ?: emptyList()
        val a = o.getJSONArray("apps")
        cats to (0 until a.length()).map { a.getJSONObject(it) }.filter { !it.optBoolean("disabled") }.map { j ->
            App(
                j.getString("pkg"), j.optString("name"), j.optString("summary"), j.optString("cat"), j.optString("src", "fdroid"),
                j.optJSONArray("badges")?.let { b -> (0 until b.length()).map { b.getString(it) } } ?: emptyList(),
            )
        }
    }

    suspend fun search(q: String): List<App> = withContext(Dispatchers.IO) {
        val s = get("https://search.f-droid.org/api/search_apps?q=" + URLEncoder.encode(q, "UTF-8"))
        val arr = try { JSONObject(s).optJSONArray("apps") } catch (_: Exception) { null } ?: try { JSONArray(s) } catch (_: Exception) { JSONArray() }
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val pkg = o.optString("packageName").ifBlank { o.optString("url").trimEnd('/').substringAfterLast('/') }
            if (!pkg.contains('.')) null else App(pkg, o.optString("name").ifBlank { pkg }, o.optString("summary"), "", "fdroid", emptyList())
        }.distinctBy { it.pkg }
    }

    /** Komenda do radia: zainstaluj. */
    suspend fun sendInstall(a: App): Boolean = withContext(Dispatchers.IO) {
        val p = Store.pairing.value ?: return@withContext false
        try {
            Link.send(p, JSONObject().put("type", "store_install").put("pkg", a.pkg).put("src", a.src).put("name", a.name))
            true
        } catch (_: Exception) {
            false
        }
    }
}

private val BADGE_TEXT = mapOf("landscape" to "w poziomie", "big" to "duże przyciski", "offline" to "bez internetu", "steering" to "kierownica")

@Composable
fun RadioStoreCard(onOpen: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Brush.linearGradient(listOf(C.Accent.copy(alpha = 0.35f), C.Accent.copy(alpha = 0.1f)))).clickable(onClick = onOpen).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(Icons.Rounded.Storefront, null, tint = C.Accent, modifier = Modifier.size(34.dp))
        Column(Modifier.weight(1f)) {
            Text("Sklep z aplikacjami do radia", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
            Text("Wybierz apkę w telefonie – radio zainstaluje ją przy najbliższym włączeniu", fontSize = 13.sp, color = C.Muted)
        }
    }
}

@Composable
private fun StoreRow(a: RadioStore.App, done: Boolean, onSend: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(C.Card).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(a.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(a.summary, fontSize = 13.sp, color = C.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (a.badges.isNotEmpty()) Text(a.badges.mapNotNull { BADGE_TEXT[it] }.joinToString(" · "), fontSize = 12.sp, color = C.Accent)
        }
        Text(
            if (done) "Wysłano ✓" else "Zainstaluj\nw radiu", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            color = if (done) C.Muted else Color.White,
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(if (done) C.Raised else C.Accent)
                .clickable(enabled = !done, onClick = onSend).padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

@Composable
fun RadioStoreSheet(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var cats by remember { mutableStateOf<List<RadioStore.Cat>>(emptyList()) }
    var apps by remember { mutableStateOf<List<RadioStore.App>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var q by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<List<RadioStore.App>>(emptyList()) }
    var sent by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(Unit) {
        try { val (c, a) = RadioStore.catalog(); cats = c; apps = a } catch (_: Exception) { err = "Brak połączenia" }
    }
    LaunchedEffect(q) {
        val t = q.trim()
        if (t.length < 2) { found = emptyList(); return@LaunchedEffect }
        delay(500)
        found = try { RadioStore.search(t) } catch (_: Exception) { emptyList() }
    }
    val send: (RadioStore.App) -> Unit = { a ->
        scope.launch {
            val ok = RadioStore.sendInstall(a)
            if (ok) sent = sent + a.pkg
            Toast.makeText(ctx, if (ok) "Wysłano – radio zainstaluje ${a.name} (potwierdź na ekranie radia)" else "Nie udało się wysłać – czy radio jest połączone?", Toast.LENGTH_LONG).show()
        }
    }
    CarSheet("Sklep CAR OS", onDismiss, "Instalacja w radiu z telefonu", Icons.Rounded.Storefront) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.Raised).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, null, tint = C.Muted, modifier = Modifier.size(20.dp))
            BasicTextField(
                q, { q = it }, singleLine = true, textStyle = TextStyle(fontFamily = AppFont, fontSize = 16.sp, color = C.Text), cursorBrush = SolidColor(C.Accent),
                modifier = Modifier.weight(1f).padding(start = 8.dp),
                decorationBox = { inner -> Box { if (q.isEmpty()) Text("Szukaj w F-Droid i polecanych", color = C.Muted, fontSize = 16.sp); inner() } },
            )
        }
        if (q.trim().length >= 2) {
            val local = apps.orEmpty().filter { it.name.contains(q.trim(), true) || it.summary.contains(q.trim(), true) }
            (local + found.filter { f -> local.none { it.pkg == f.pkg } }).forEach { a -> StoreRow(a, a.pkg in sent) { send(a) } }
        } else {
            err?.let { Text(it, color = C.Orange, fontSize = 14.sp) }
            if (apps == null && err == null) Text("Wczytuję…", color = C.Muted, fontSize = 14.sp)
            for (c in cats) {
                val list = apps.orEmpty().filter { it.cat == c.id }
                if (list.isEmpty()) continue
                Text("${c.emoji}  ${c.name}", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Text, modifier = Modifier.padding(top = 6.dp))
                list.forEach { a -> StoreRow(a, a.pkg in sent) { send(a) } }
            }
        }
    }
}
