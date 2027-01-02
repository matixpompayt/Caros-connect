package pl.mati.carosconnect

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sin

/**
 * Najważniejsze nowości – karty z przyciskiem po aktualizacji, tak jak w CAR OS (najnowsze na górze).
 * [code] = versionCode wydania na GitHubie, w którym weszły, [ver] = wersja w Google Play. Dodawaj tylko rzeczy, które kierowca zobaczy;
 * reszta zostaje w changelog.txt.
 */
object Highlights {
    data class Item(val id: String, val code: Int, val title: String, val text: String, val action: String? = null, val ver: String = "2.0")

    private val HOTSPOT = Item("hotspot", 100149, "Hotspot włącza się sam", "Wsiadasz do auta, a radio od razu dostaje internet z telefonu.", "Ustaw", "2.2")

    private val EVERY = listOf(
        Item("parking", 100148, "Parkingi przy celu", "Przy „Wyślij do auta” wybierz parking, a dalej telefon poprowadzi pieszo.", null, "2.1"),
        Item("abroad", 100148, "Za granicą", "Winiety, limity i strefy ekologiczne na trasie, wspólne z CAR OS w aucie.", null, "2.1"),
        Item("lang", 100138, "Wersja angielska", "Cała aplikacja po polsku albo angielsku.", "Zmień język"),
        Item("settings", 100136, "Ustawienia jak w radiu", "Te same grupy i wyszukiwarka, która znajduje pojedyncze ustawienia.", "Otwórz"),
        Item("welcome", 100133, "Nowe przywitanie", "„Cześć” nad drogą, zgody jednym przyciskiem i Twoje auto 3D.", "Zobacz"),
        Item("store", 100130, "Sklep do radia", "Wybierz aplikację w telefonie, a radio samo ją pobierze.", "Otwórz"),
        Item("events", 100126, "Święta i eventy", "39 niespodzianek w ciągu roku i Twoje daty.", "Ustaw"),
        Item("weather", 100123, "Pogoda na ekranie", "Śnieg, krople na szybie i burza, gdy naprawdę tak jest.", "Ustaw"),
    )

    /** Karty tylko dla wersji z Google Play. */
    private val PLAY_ONLY = listOf(
        Item("history", 0, "Cała historia zmian", "Wszystkie wersje od pierwszej w jednym miejscu.", "Pokaż", "2.0.5"),
        Item("edge", 0, "Na całym ekranie", "Aplikacja sięga teraz także pod pasek gestów.", null, "2.0.5"),
    )

    private val NEWEST = listOf(
        Item("alarms", 100146, "Alarmy auta", "Przegrzanie, brak ładowania albo doładowania. Telefon da znać od razu.", "Ustaw", "2.0.6"),
    )

    /** Sklepu do radia nie ma w wersji z Google Play. */
    val ALL = listOf(HOTSPOT) + NEWEST + if (BuildConfig.PLAY) PLAY_ONLY + EVERY.filter { it.id != "store" } else EVERY

    fun since(seen: Int): List<Item> = ALL.filter { it.code in (seen + 1)..BuildConfig.VERSION_CODE }

    /** Google Play: karty z wersji nowszych niż [ver]. */
    fun sinceVersion(ver: String): List<Item> = ALL.filter { Changelog.newer(it.ver, ver) && !Changelog.newer(it.ver, BuildConfig.VERSION_NAME) }
}

/** Po aktualizacji i z Ustawień: karty nowości na całym ekranie, nad wszystkim. */
@Composable
fun NewsOverlay(hold: Boolean) {
    val now by Changelog.whatsNew.collectAsState()
    var last by remember { mutableStateOf(now) }
    if (now != null) last = now
    var store by remember { mutableStateOf(false) }
    AnimatedVisibility(now != null && !hold, enter = fadeIn(tween(280)) + scaleIn(tween(360, easing = FastOutSlowInEasing), 0.96f), exit = fadeOut(tween(220))) {
        last?.let { n -> NewsScreen(n) { store = true } }
    }
    if (store) RadioStoreSheet { store = false }
}

@Composable
internal fun NewsScreen(news: Changelog.News, startList: Boolean = false, onStore: () -> Unit) {
    val cards = news.highlights.take(3)
    var list by remember { mutableStateOf(startList || cards.isEmpty()) }
    BackHandler { if (list && cards.isNotEmpty()) list = false else Changelog.markSeen() }
    fun act(id: String) {
        if (id == "history") { list = true; return }
        Changelog.markSeen()
        when (id) {
            "welcome" -> Welcome.go(Welcome.HELLO)
            "store" -> onStore()
            "lang" -> { SettingsNav.page.value = "lang"; OpenTab.value = 3 }
            "settings" -> { SettingsNav.page.value = null; OpenTab.value = 3 }
            "alarms" -> { SettingsNav.page.value = "notif"; OpenTab.value = 3 }
            "events", "weather" -> { SettingsNav.page.value = id; OpenTab.value = 3 }
            // od razu z opisem zgody, a nie dopiero po znalezieniu przełącznika
            "hotspot" -> { SettingsNav.page.value = id; OpenTab.value = 3; if (!Hotspot.enabled.value) Hotspot.ask.value = true }
        }
    }
    Box(
        Modifier.fillMaxSize().background(if (C.isGlass) (if (C.isLight) Color(0xFFE9EEF8) else Color(0xFF0B1024)) else C.Bg)
            .clickable(remember { MutableInteractionSource() }, null) {},
    ) {
        if (C.isGlass) GlassBackdrop() else Aurora()
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp).padding(top = 18.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            CompositionLocalProvider(LocalStagger provides remember { StaggerCounter() }) {
                Column(Modifier.stagger().padding(start = 4.dp)) {
                    Text("Co nowego", fontSize = 38.sp, lineHeight = 44.sp, fontWeight = FontWeight.Bold, color = C.Text)
                    Text(
                        "CAR OS Connect ${BuildConfig.VERSION_NAME}" + if (news.fresh > 1) ", zmiany z ${news.fresh} wersji" else "",
                        fontSize = 15.sp, color = C.Text2,
                    )
                }
            }
            AnimatedContent(
                list, modifier = Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = { (fadeIn(tween(260, delayMillis = 60)) + slideInVertically(tween(360, easing = FastOutSlowInEasing)) { it / 10 }) togetherWith fadeOut(tween(140)) },
                label = "news",
            ) { all ->
                CompositionLocalProvider(LocalStagger provides remember { StaggerCounter() }) {
                    if (all) NewsList(news) { act(it) }
                    else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        BigCard(cards[0], Modifier.weight(1f)) { act(cards[0].id) }
                        cards.drop(1).forEach { h -> SmallCard(h) { act(h.id) } }
                    }
                }
            }
            if (cards.isNotEmpty()) SecondaryButton(
                if (list) "Wróć do nowości" else "Drobne zmiany i poprawki", if (list) Icons.Rounded.AutoAwesome else Icons.Rounded.FormatListBulleted, Modifier.fillMaxWidth(),
            ) { list = !list }
            PrimaryButton("Jedziemy", Icons.Rounded.DirectionsCar) { Changelog.markSeen() }
        }
    }
}

@Composable
private fun NewsList(news: Changelog.News, onAct: (String) -> Unit) {
    val upd by Updater.state.collectAsState()
    val next = (upd as? Updater.State.Available)?.notes
    val fresh = news.fresh.coerceIn(0, news.entries.size)
    fun badge(e: Changelog.Entry) = if (e.version == BuildConfig.VERSION_NAME) "zainstalowana" else null
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!news.browse) items(news.highlights.drop(3)) { h -> SmallCard(h) { onAct(h.id) } }
        if (next != null && news.entries.none { it.version == next.version }) item { VersionCard(next, "do pobrania", C.Orange) }
        // na górze to, co doszło od ostatniej aktualizacji, niżej cała historia
        if (fresh > 0) {
            item { ListLabel("Nowe w tej aktualizacji") }
            items(news.entries.take(fresh)) { e -> VersionCard(e, badge(e), C.Accent, fresh = true) }
            if (fresh < news.entries.size) item { ListLabel("Wcześniejsze wersje") }
        }
        items(news.entries.drop(fresh)) { e -> VersionCard(e, badge(e), C.Accent) }
    }
}

@Composable
private fun ListLabel(text: String) {
    Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = C.Text2, modifier = Modifier.padding(start = 6.dp, top = 6.dp))
}

private fun icon(id: String) = when (id) {
    "history" -> Icons.Rounded.History
    "edge" -> Icons.Rounded.Fullscreen
    "alarms" -> Icons.Rounded.CarCrash
    "welcome" -> Icons.Rounded.WavingHand
    "store" -> Icons.Rounded.Storefront
    "lang" -> Icons.Rounded.Translate
    "hotspot" -> Icons.Rounded.WifiTethering
    "parking" -> Icons.Rounded.LocalParking
    "abroad" -> Icons.Rounded.Public
    "settings" -> Icons.Rounded.Search
    "events" -> Icons.Rounded.Celebration
    "weather" -> Icons.Rounded.AcUnit
    else -> Icons.Rounded.AutoAwesome
}

@Composable
private fun BigCard(h: Highlights.Item, modifier: Modifier, onAct: () -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    Column(modifier.stagger().fillMaxWidth().clip(shape).surface(shape, C.Card, border = C.Border)) {
        Box(Modifier.weight(1f).fillMaxWidth().background(C.Accent.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
            when (h.id) {
                "welcome" -> {
                    val body by CarData.carBody.collectAsState()
                    val paint by CarData.carPaint.collectAsState()
                    Turntable(body, paint ?: CarIcon.DEFAULT_COLOR)
                }
                "store" -> PhoneHero(false)
                else -> IconArt(h.id)
            }
        }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(h.title, fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, color = C.Text)
            Text(h.text, fontSize = 16.sp, lineHeight = 22.sp, color = C.Text2)
            if (h.action != null) ActButton(h.action, Modifier.fillMaxWidth().padding(top = 10.dp), onAct)
        }
    }
}

@Composable
private fun SmallCard(h: Highlights.Item, onAct: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier.stagger().fillMaxWidth().clip(shape).surface(shape, C.Card, border = C.Border).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        Box(Modifier.size(50.dp).clip(RoundedCornerShape(15.dp)).background(C.Accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(icon(h.id), null, tint = C.Accent, modifier = Modifier.size(28.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(h.title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Text)
            Text(h.text, fontSize = 14.sp, lineHeight = 18.sp, color = C.Text2)
        }
        if (h.action != null) ActButton(h.action, Modifier, onAct)
    }
}

@Composable
private fun ActButton(text: String, modifier: Modifier, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(16.dp)
    Text(
        text, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Text, textAlign = TextAlign.Center, maxLines = 1,
        modifier = modifier.pressScale(src).clip(shape).background(C.Accent.copy(alpha = 0.22f)).clickable(src, null, onClick = onClick).padding(horizontal = 16.dp, vertical = 13.dp),
    )
}

/** Duża ikona, od której rozchodzą się fale. */
@Composable
private fun IconArt(id: String) {
    val t = rememberClock()
    val accent = C.Accent
    Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            for (i in 0..2) {
                val q = (t.floatValue * 0.3f + i / 3f) % 1f
                drawCircle(accent.copy(alpha = 0.35f * (1f - q)), size.minDimension / 2 * (0.4f + 0.6f * q), style = Stroke(3.dp.toPx()))
            }
        }
        Icon(icon(id), null, tint = accent, modifier = Modifier.size(96.dp).graphicsLayer { rotationZ = sin(t.floatValue * 1.8f) * 7f; translationY = sin(t.floatValue * 1.3f) * 5.dp.toPx() })
    }
}
