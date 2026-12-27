package pl.mati.carosconnect

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.io.File
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Eventy w CAR OS Connect: ustawienia, pogoda przy telefonie, przebieg z auta, prędkość z jazdy. */
class EventsHost(ctx: Context) : Events.Host {
    private val app = ctx.applicationContext
    private val sp = app.getSharedPreferences("events", Context.MODE_PRIVATE)
    private val cache = File(app.filesDir, "events.json")

    override fun asset(): String? = try { app.assets.open("events.json").bufferedReader().use { it.readText() } } catch (_: Exception) { null }
    override fun cacheRead(): String? = try { if (cache.exists()) cache.readText() else null } catch (_: Exception) { null }
    override fun cacheWrite(s: String) { try { cache.writeText(s) } catch (_: Exception) {} }
    override fun getString(k: String): String? = sp.getString(k, null)
    override fun putString(k: String, v: String?) { sp.edit().apply { if (v == null) remove(k) else putString(k, v) }.apply() }
    override fun weatherCode(): Int? = PhoneWeather.code.value
    override fun outsideTemp(): Int? = Winter.carTemp()
    override fun speedKmh(): Int = if (DriveService.running) DriveService.speedKmh else 0
    override fun odometerKm(): Int? = CarData.status.value?.takeIf { it.odoSet }?.odo
    override fun firstInstall(): Long = try { app.packageManager.getPackageInfo(app.packageName, 0).firstInstallTime } catch (_: Exception) { 0L }
    override fun userName(): String = CarData.status.value?.driver ?: ""
}

// kolory i pogoda dla efektów eventów
@Composable internal fun evIsDay(): Boolean = PhoneWeather.isDay.collectAsState().value
internal fun evDrops() = Sky.showPreview(Sky.Fx.RAIN)
@Composable internal fun EvPanel(): Color = C.Raised
@Composable internal fun EvText(): Color = C.Text
@Composable internal fun EvMuted(): Color = C.Muted

private val PL_DATE = DateTimeFormatter.ofPattern("d MMMM", Locale("pl"))

fun eventWhen(d: Events.Def): String {
    if (Events.isOn(d)) return "Trwa dziś"
    if (d.isTrigger) return d.desc ?: "Sam się włącza"
    val n = Events.next(d) ?: return when (d.date) {
        "birthday", "nameday", "car-birthday", "car-bought" -> "Ustaw datę w „Twoje daty”"
        else -> d.desc ?: "—"
    }
    val days = Events.daysTo(d) ?: 0
    val len = if (d.days > 1) " (${d.days} dni)" else ""
    return n.format(PL_DATE) + len + " · " + when (days) { 0L -> "dziś"; 1L -> "jutro"; else -> "za $days dni" }
}

/** Karta na Starcie: trwający event albo najbliższy z odliczaniem (licznik pączków, prezent…). */
@Composable
fun EventStartCard() {
    val i = eventInfo()
    if (i.def == null) return
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier.fillMaxWidth().snowCap(24.dp).clip(shape).surface(shape, C.Card).clickable { eventTileTap(i) }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(i.emoji, fontSize = 34.sp)
        Column(Modifier.weight(1f)) {
            Text(i.label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
            Text(i.def.let { eventWhen(it) }, fontSize = 13.sp, color = C.Muted)
        }
        if (i.unit.isNotEmpty() || i.value != i.emoji) Column(horizontalAlignment = Alignment.End) {
            Text(i.value, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = C.Accent)
            if (i.unit.isNotEmpty()) Text(i.unit, fontSize = 12.sp, color = C.Muted)
        }
    }
}

@Composable
private fun ToggleLine(title: String, sub: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
            Text(sub, fontSize = 13.sp, color = C.Muted)
        }
        Switch(on, onChange)
    }
}

/** Ustawienia → Wygląd → Eventy. */
@Composable
fun EventChooser() {
    val on by Events.enabledAll.collectAsState()
    val acc by Events.accentOn.collectAsState()
    val all by Events.all.collectAsState()
    val off by Events.off.collectAsState()
    val src by Events.source.collectAsState()
    @Suppress("UNUSED_VARIABLE") val act by Events.active.collectAsState()
    var msg by remember { mutableStateOf("") }
    var showAll by remember { mutableStateOf(false) }
    ToggleLine("Eventy", "Święta, rocznice i niespodzianki – spadające serduszka, pisanki, dynie, kolor, życzenia. Wyłączenie gasi też zimę i Nowy Rok", on) { Events.setEnabledAll(it) }
    if (!on) return
    ToggleLine("Kolor akcentu eventu", "Na czas eventu aplikacja w jego kolorze", acc) { Events.setAccentOn(it) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Plik: $src" + if (msg.isNotEmpty()) " · $msg" else "", fontSize = 13.sp, color = C.Muted, modifier = Modifier.weight(1f))
        Text("Odśwież", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = C.Accent, modifier = Modifier.clip(RoundedCornerShape(12.dp))
            .clickable { msg = "pobieram…"; Events.refresh { ok -> msg = if (ok) "pobrano" else "brak połączenia" } }.padding(8.dp))
    }
    Text("Twoje daty", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
    for ((key, title) in listOf(
        "ev_birthday" to "Urodziny (DD.MM lub DD.MM.RRRR)",
        "ev_nameday" to "Imieniny (DD.MM)",
        "ev_car_birth" to "Pierwsza rejestracja auta (DD.MM.RRRR)",
        "ev_car_bought" to "Zakup auta (DD.MM.RRRR)",
    )) {
        var text by remember(key) { mutableStateOf(Events.showInput(Events.personalGet(key))) }
        var bad by remember(key) { mutableStateOf(false) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontSize = 13.sp, color = if (bad) Color(0xFFFF453A) else C.Muted, modifier = Modifier.weight(1f))
            BasicTextField(
                text,
                { v ->
                    text = v.filter { it.isDigit() || it == '.' }.take(10)
                    val p = Events.parseInput(text)
                    bad = p == null
                    if (p != null) Events.personalSet(key, p.ifEmpty { null })
                },
                singleLine = true,
                textStyle = TextStyle(fontFamily = AppFont, fontSize = 16.sp, color = C.Text, textAlign = TextAlign.Center),
                cursorBrush = SolidColor(C.Accent),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.width(120.dp).clip(RoundedCornerShape(12.dp)).background(C.Raised).padding(horizontal = 10.dp, vertical = 8.dp),
                decorationBox = { inner -> Box(contentAlignment = Alignment.Center) { if (text.isEmpty()) Text("—", color = C.Muted); inner() } },
            )
        }
    }
    val sorted = all.sortedWith(compareBy({ !Events.isOn(it) }, { it.isTrigger }, { Events.daysTo(it) ?: 9999L }))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Wszystkie eventy (${sorted.size})", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = C.Text, modifier = Modifier.weight(1f))
        Text(if (showAll) "Zwiń" else "Pokaż", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = C.Accent,
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { showAll = !showAll }.padding(8.dp))
    }
    for (d in if (showAll) sorted else sorted.take(4)) {
        val en = d.id !in off
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(d.emoji, fontSize = 22.sp, modifier = Modifier.padding(end = 10.dp))
            Column(Modifier.weight(1f)) {
                Text(d.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = C.Text)
                Text(eventWhen(d), fontSize = 12.sp, color = C.Muted)
            }
            Text("Podgląd", fontSize = 13.sp, color = C.Accent, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                when (d.special) {
                    "newyear" -> Winter.showFireworks()
                    "winter" -> Winter.sleighNow.value++
                    else -> Events.preview(d.id)
                }
            }.padding(8.dp))
            Switch(en, { Events.setEnabled(d.id, it) })
        }
    }
}
