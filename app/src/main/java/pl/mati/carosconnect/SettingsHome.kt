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
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
 * Ustawienia 2.0: zamiast jednej długiej listy – wyszukiwarka, karta aktualizacji na samej górze
 * i kategorie (kafelki), każda na swojej stronie z przyciskiem „wstecz”.
 */
object SettingsNav {
    /** Otwarta strona ustawień (null = strona główna z kategoriami). */
    val page = MutableStateFlow<String?>(null)

    data class Cat(val id: String, val icon: ImageVector, val title: String, val color: Color, val keys: String)

    val cats = listOf(
        Cat("conn", Icons.Rounded.DirectionsCar, "Połączenie i auta", Color(0xFF0A84FF), "auto auta połączenie qr kod radio bluetooth autostart xiaomi garaż parowanie rozłącz"),
        Cat("live", Icons.Rounded.Sensors, "Na żywo, CamSam i korki", Color(0xFF30D158), "pozycja na żywo udostępnianie camsam fotoradary korki ruch klucz api"),
        Cat("trips", Icons.Rounded.LocalGasStation, "Trasy i paliwo", Color(0xFFFF9F0A), "trasa planowanie zasięg paliwo stacja ceny diesel benzyna lpg tankerkoenig"),
        Cat("notif", Icons.Rounded.Notifications, "Powiadomienia", Color(0xFFFF453A), "powiadomienia serwis alarm akumulator ceny mróz szron praca grafik wyjazd"),
        Cat("look", Icons.Rounded.Palette, "Wygląd, pogoda i eventy", Color(0xFFBF5AF2), "wygląd motyw kolor akcent ciemny jasny glass mapa styl budynki pogoda śnieg deszcz słońce eventy święta zima urodziny"),
        Cat("widgets", Icons.Rounded.Widgets, "Widżety", Color(0xFF64D2FF), "widżety ekran główny"),
        Cat("backup", Icons.Rounded.CloudDownload, "Kopia ustawień CAR OS", Color(0xFF5E5CE6), "kopia backup przywróć plik raport dane radia"),
        Cat("app", Icons.Rounded.SystemUpdate, "Aplikacja i aktualizacje", Color(0xFF8E8E93), "aktualizacja wersja beta co nowego dziennik zdarzeń błędy"),
    )

    fun title(id: String?) = cats.firstOrNull { it.id == id }?.title ?: "Ustawienia"
}

/** Strona główna ustawień. */
@Composable
fun SettingsHome(sub: (String) -> String) {
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    val st by Updater.state.collectAsState()
    LaunchedEffect(Unit) { Updater.init(ctx) }

    // wyszukiwarka
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().stagger().clip(shape).surface(shape, C.Card).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Rounded.Search, null, tint = C.Muted, modifier = Modifier.size(22.dp))
        BasicTextField(
            q, { q = it }, singleLine = true,
            textStyle = TextStyle(fontSize = 17.sp, color = C.Text),
            cursorBrush = SolidColor(C.Accent),
            modifier = Modifier.weight(1f),
            decorationBox = { inner -> Box { if (q.isEmpty()) Text("Szukaj w ustawieniach", fontSize = 17.sp, color = C.Muted); inner() } },
        )
        if (q.isNotEmpty()) Icon(Icons.Rounded.Close, "Wyczyść", tint = C.Muted, modifier = Modifier.size(22.dp).clip(CircleShape).clickable { q = "" })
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

    val query = q.trim().lowercase()
    val list = if (query.isEmpty()) SettingsNav.cats else SettingsNav.cats.filter { (it.title.lowercase() + " " + it.keys).contains(query) }
    if (list.isEmpty()) Text("Nic nie znaleziono", fontSize = 15.sp, color = C.Muted, modifier = Modifier.padding(8.dp))
    for (c in list) CategoryTile(c, sub(c.id)) { SettingsNav.page.value = c.id }
}

@Composable
private fun CategoryTile(c: SettingsNav.Cat, sub: String, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier.stagger().pressScale(src, 0.98f).fillMaxWidth().clip(shape).surface(shape, C.Card)
            .clickable(src, null) { onClick() }.padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(c.color), contentAlignment = Alignment.Center) {
            Icon(c.icon, null, tint = Color.White, modifier = Modifier.size(24.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(c.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
            if (sub.isNotBlank()) Text(sub, fontSize = 13.sp, color = C.Muted, maxLines = 1)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = C.Muted)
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
