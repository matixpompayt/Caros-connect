package pl.mati.carosconnect

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.composed
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Traffic
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.roundToInt

/**
 * Ustawienia jak w CAR OS w radiu: wyszukiwarka pojedynczych ustawień, profil i krótkie strony w grupach.
 * Nowe ustawienie: dodaj je na pasującą stronę (SettingsPage w Tabs.kt) i wpis w [INDEX], żeby dało się je znaleźć.
 */
object SettingsNav {
    /** Otwarta strona ustawień (null = lista). */
    val page = MutableStateFlow<String?>(null)
    /** Znalezione ustawienie – wiersz przewija się na ekran i miga ramką ([settingFocus]). */
    val focus = MutableStateFlow<String?>(null)

    data class Cat(val id: String, val icon: ImageVector, val title: String, val color: Color)
    data class Group(val title: String?, val cats: List<Cat>)
    /** [words] – dodatkowe słowa do szukania. */
    data class Entry(val title: String, val words: String, val page: String)

    // te same kolory co w radiu
    private val BLUE = Color(0xFF2F80ED)
    private val GREEN = Color(0xFF27A35A)
    private val ORANGE = Color(0xFFE8801A)
    private val RED = Color(0xFFE0443E)
    private val VIOLET = Color(0xFF8B5CF6)
    private val TEAL = Color(0xFF159A9C)
    private val GREY = Color(0xFF6B7280)

    val GROUPS = listOf(
        Group(null, listOf(
            Cat("lang", Icons.Rounded.Translate, "Język / Language", BLUE),
            Cat("conn", Icons.Rounded.DirectionsCar, "Auto i radio", GREEN),
            Cat("notif", Icons.Rounded.Notifications, "Powiadomienia", RED),
        )),
        Group("Ekran", listOf(
            Cat("look", Icons.Rounded.Palette, "Motyw i kolory", VIOLET),
            Cat("home", Icons.Rounded.Dashboard, "Ekran główny", ORANGE),
            Cat("widgets", Icons.Rounded.Widgets, "Widżety", BLUE),
            Cat("weather", Icons.Rounded.AcUnit, "Pogoda i zima", TEAL),
            Cat("events", Icons.Rounded.Celebration, "Święta i eventy", RED),
        )),
        Group("Jazda", listOfNotNull(
            if (Hotspot.available) Cat("hotspot", Icons.Rounded.WifiTethering, "Hotspot dla radia", TEAL) else null,
            Cat("map", Icons.Rounded.Map, "Mapa", GREEN),
            Cat("fuel", Icons.Rounded.LocalGasStation, "Paliwo i postoje", ORANGE),
            Cat("traffic", Icons.Rounded.Traffic, "Korki", RED),
            Cat("live", Icons.Rounded.Sensors, "Auto na żywo", BLUE),
        )),
        Group("System", listOf(
            Cat("update", Icons.Rounded.SystemUpdate, "Aktualizacje", BLUE),
            Cat("backup", Icons.Rounded.CloudDownload, "Kopia zapasowa", GREEN),
            Cat("sys", Icons.Rounded.Info, "O aplikacji", GREY),
        )),
    )

    fun title(id: String?) = GROUPS.flatMap { it.cats }.firstOrNull { it.id == id }?.title ?: "Ustawienia"

    fun open(e: Entry) {
        focus.value = e.title
        page.value = e.page
    }

    private fun norm(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace('ł', 'l')

    /** Bez polskich znaków też znajdzie („jasnosc”). Najpierw trafienia w nazwie. */
    fun search(q: String): List<Entry> {
        val w = norm(q).split(' ').filter { it.isNotBlank() }
        if (w.isEmpty()) return emptyList()
        return INDEX.filter { e -> val all = norm(listOf(e.title, e.words, title(e.page)).joinToString(" ") { "$it " + Lang.tr(it) }); w.all { it in all } }
            .sortedBy { e -> val t = norm(e.title + " " + Lang.tr(e.title)); if (t.startsWith(w[0])) 0 else if (w[0] in t) 1 else 2 }
    }

    val INDEX = listOfNotNull(
        if (Hotspot.available) Entry("Hotspot włącza się sam", "internet dla radia wifi udostępnianie tethering", "hotspot") else null,
        if (Hotspot.available) Entry("Nie przy słabej baterii", "hotspot ładowarka", "hotspot") else null,
        if (Hotspot.available) Entry("Nazwa i hasło hotspotu", "wifi sieć radio", "hotspot") else null,
        Entry("Język / Language", "polski angielski english polish zmiana języka", "lang"),
        Entry("Połączenie z CAR OS", "qr kod radio parowanie rozłącz skanuj", "conn"),
        Entry("Auto (Bluetooth radia)", "wybierz radio", "conn"),
        Entry("Autostart (Xiaomi)", "tło budzenie", "conn"),
        Entry("Auta", "garaż drugie auto dodaj", "conn"),
        Entry("Przypomnienia serwisowe", "olej przegląd ubezpieczenie", "notif"),
        Entry("Alarm: auto jedzie bez Ciebie", "kradzież czuwanie", "notif"),
        Entry("Alarmy auta", "awaria silnik przegrzanie ładowanie doładowanie turbo obd", "notif"),
        Entry("Słaby akumulator", "napięcie ładowanie", "notif"),
        Entry("Ceny paliw na jutro", "obwieszczenie", "notif"),
        Entry("Ostrzeżenie o mrozie", "szron rano", "notif"),
        Entry("Przypomnienie przed pracą", "grafik zmiana", "notif"),
        Entry("Czas wyjeżdżać", "praca dojazd", "notif"),
        Entry("Motyw", "jasny ciemny glass jak telefon wygląd", "look"),
        Entry("Kolor akcentu", "barwa", "look"),
        Entry("Ten sam wygląd co w radiu", "wspólny synchronizacja", "look"),
        Entry("Tło Glass", "zdjęcie tapeta ai kolory", "look"),
        Entry("Ekran główny", "auto na pierwszym planie mapa w tle układ", "home"),
        Entry("Widżety", "pulpit krycie zasięg ceny", "widgets"),
        Entry("Pogoda na ekranie", "śnieg deszcz burza efekty", "weather"),
        Entry("Zima", "lampki sanie szron śnieg", "weather"),
        Entry("Ostrzeżenie „Uwaga, ślisko”", "mróz lód", "weather"),
        Entry("Dźwięk petard i fajerwerków", "nowy rok huki", "weather"),
        Entry("Wibracje przy wybuchach", "petardy", "weather"),
        Entry("Eventy", "święta walentynki halloween", "events"),
        Entry("Twoje daty", "urodziny imieniny zakup auta", "events"),
        Entry("Styl mapy", "miami standardowy", "map"),
        Entry("Realistyczne budynki", "3d domy", "map"),
        Entry("Numery domów na mapie", "ulice", "map"),
        Entry("Minimalny zasięg paliwa", "bak stacja postój", "fuel"),
        Entry("Paliwo w aucie", "diesel benzyna lpg", "fuel"),
        Entry("Ceny na stacjach w Niemczech", "tankerkönig tankerkoenig klucz", "fuel"),
        Entry("Korki w CAR OS", "tomtom klucz ruch", "traffic"),
        Entry("Pozycja auta na żywo", "firebase udostępnianie śledzenie", "live"),
        Entry("Aktualizacja", "nowa wersja beta pobierz", "update"),
        Entry("Co nowego", "lista zmian nowości", "update"),
        Entry("Kopia ustawień", "przywróć backup plik", "backup"),
        Entry("Raport danych z radia", "can dziennik", "backup"),
        Entry("Przywitanie", "kreator od nowa", "sys"),
        Entry("Zgody aplikacji", "bluetooth lokalizacja powiadomienia bateria uprawnienia", "sys"),
        Entry("Dziennik zdarzeń", "historia błędy statystyki", "sys"),
        Entry("Polityka prywatności", "dane rodo privacy", "sys"),
        Entry("Wersja", "", "sys"),
    )
}

/** Wiersz znaleziony w wyszukiwarce: przewija się na ekran i miga ramką. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Modifier.settingFocus(title: String): Modifier = composed {
    val f by SettingsNav.focus.collectAsState()
    if (f == null || f != title) return@composed Modifier
    val req = remember { BringIntoViewRequester() }
    val glow = remember { Animatable(0f) }
    LaunchedEffect(f) {
        kotlinx.coroutines.delay(420)
        try { req.bringIntoView() } catch (_: Exception) {}
        repeat(3) { glow.animateTo(1f, tween(280)); glow.animateTo(0.25f, tween(380)) }
        glow.animateTo(0f, tween(300))
    }
    Modifier.bringIntoViewRequester(req).border(3.dp, C.Accent.copy(alpha = glow.value), RoundedCornerShape(20.dp))
}

/** Lista ustawień. */
@Composable
fun SettingsHome(query: String = "") {
    val ctx = LocalContext.current
    var q by remember { mutableStateOf(query) }
    val st by Updater.state.collectAsState()
    LaunchedEffect(Unit) { Updater.init(ctx) }

    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().stagger().clip(shape).surface(shape, C.Card).padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Rounded.Search, null, tint = C.Muted, modifier = Modifier.size(22.dp))
        BasicTextField(
            q, { q = it.take(40) }, singleLine = true,
            textStyle = TextStyle(fontFamily = AppFont, fontSize = 17.sp, color = C.Text),
            cursorBrush = SolidColor(C.Accent),
            modifier = Modifier.weight(1f),
            decorationBox = { inner -> Box { if (q.isEmpty()) Text("Szukaj ustawienia", fontSize = 17.sp, color = C.Muted); inner() } },
        )
        if (q.isNotEmpty()) Icon(Icons.Rounded.Close, "Wyczyść", tint = C.Muted, modifier = Modifier.size(22.dp).clip(CircleShape).clickable { q = "" })
    }

    if (q.isNotBlank()) {
        val hits = remember(q) { SettingsNav.search(q) }
        if (hits.isEmpty()) Text("Nic nie znaleziono", fontSize = 16.sp, color = C.Muted, modifier = Modifier.padding(8.dp))
        else Group { hits.forEachIndexed { i, e ->
            if (i > 0) Line(16)
            Column(Modifier.fillMaxWidth().clickable { SettingsNav.open(e) }.padding(horizontal = 16.dp, vertical = 11.dp)) {
                Text(e.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
                Text(SettingsNav.title(e.page), fontSize = 13.sp, color = C.Accent)
            }
        } }
        return
    }

    // aktualizacja zawsze na górze, gdy jest nowa wersja
    val upd = st
    AnimatedVisibility(upd is Updater.State.Available || upd is Updater.State.Downloading) {
        val cardShape = RoundedCornerShape(22.dp)
        Column(
            Modifier.fillMaxWidth().clip(cardShape)
                .background(Brush.linearGradient(listOf(C.Accent, C.Accent.copy(alpha = 0.7f))))
                .clickable { if (upd is Updater.State.Available) Updater.downloadAndInstall(ctx) }
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Rounded.SystemUpdate, null, tint = Color.White, modifier = Modifier.size(30.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        when (upd) {
                            is Updater.State.Available -> "Nowa wersja ${upd.name}"
                            is Updater.State.Downloading -> "Pobieranie ${(upd.progress * 100).roundToInt()} %"
                            else -> ""
                        },
                        fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    )
                    Text(if (upd is Updater.State.Available) "Dotknij, aby zainstalować" else "Za chwilę instalator", fontSize = 14.sp, color = Color.White.copy(alpha = 0.85f))
                }
                if (upd is Updater.State.Available) Text(
                    "Zainstaluj", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = C.Accent,
                    modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Color.White).padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
            (upd as? Updater.State.Downloading)?.let {
                LinearProgressIndicator(progress = { it.progress }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape), color = Color.White, trackColor = Color.White.copy(alpha = 0.3f))
            }
        }
    }

    ProfileRow()
    SettingsNav.GROUPS.forEach { g ->
        Column(Modifier.stagger(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (g.title != null) Text(g.title.uppercase(), fontSize = 13.sp, letterSpacing = 1.1.sp, fontWeight = FontWeight.Medium, color = C.Muted, modifier = Modifier.padding(start = 16.dp, top = 4.dp))
            Group {
                g.cats.forEachIndexed { i, c ->
                    if (i > 0) Line(62)
                    Row(
                        Modifier.fillMaxWidth().clickable { SettingsNav.focus.value = null; SettingsNav.page.value = c.id }.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(c.color), contentAlignment = Alignment.Center) {
                            Icon(c.icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                        Text(c.title, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = C.Text, modifier = Modifier.weight(1f))
                        if (c.id == "update" && st is Updater.State.Available) Box(Modifier.size(10.dp).clip(CircleShape).background(C.Accent))
                        Icon(Icons.Rounded.ChevronRight, null, tint = C.Muted, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
    }
}

/** Jedna karta na całą grupę pozycji. */
@Composable
private fun Group(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(Modifier.fillMaxWidth().clip(shape).surface(shape, C.Card)) { content() }
}

@Composable
private fun Line(start: Int) = Box(Modifier.fillMaxWidth().padding(start = start.dp).height(1.dp).background(C.Muted.copy(alpha = 0.18f)))

/** Kierowca i auto – jak karta profilu w radiu; otwiera stronę połączenia. */
@Composable
private fun ProfileRow() {
    val p by Store.pairing.collectAsState()
    val car by Store.carName.collectAsState()
    val name = p?.driver?.trim().orEmpty()
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier.stagger().fillMaxWidth().clip(shape).surface(shape, C.Card).clickable { SettingsNav.focus.value = null; SettingsNav.page.value = "conn" }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(C.Accent), contentAlignment = Alignment.Center) {
            if (name.isEmpty()) Icon(Icons.Rounded.Person, null, tint = C.Bg, modifier = Modifier.size(28.dp))
            else Text(name.take(1).uppercase(), fontSize = 25.sp, fontWeight = FontWeight.Bold, color = C.Bg)
        }
        Column(Modifier.weight(1f)) {
            Text(name.ifEmpty { p?.car ?: car ?: "Moje auto" }, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = C.Text, maxLines = 1)
            Text(if (p == null) "Niepołączono z radiem" else "Połączono z ${p?.car ?: "CAR OS"}", fontSize = 14.sp, color = C.Muted, maxLines = 1)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = C.Muted, modifier = Modifier.size(22.dp))
    }
}

/** Nagłówek podstrony: wstecz + tytuł. */
@Composable
fun SettingsPageHeader(title: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.stagger()) {
        Box(
            Modifier.size(42.dp).clip(CircleShape).surface(CircleShape, C.Card).clickable { SettingsNav.page.value = null },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.ArrowBack, "Wstecz", tint = C.Text) }
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = C.Text)
    }
}
