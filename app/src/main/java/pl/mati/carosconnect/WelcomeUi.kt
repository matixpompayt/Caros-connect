package pl.mati.carosconnect

import android.content.Context
import android.content.SharedPreferences
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Przywitanie krok po kroku. Krok jest zapisany, bo skaner kodu i okna zgód otwierają inne ekrany
 * (system może w tym czasie zamknąć aplikację) – po powrocie idziemy dalej od tego samego miejsca.
 */
object Welcome {
    const val HELLO = 0
    const val ABOUT = 1
    const val CONNECT = 2
    const val PERMS = 3
    const val LOOK = 4
    const val HOME = 5
    const val DONE = 6
    const val LANG = 7
    /** Kolejność na ekranie. */
    val FLOW = listOf(HELLO, LANG, ABOUT, CONNECT, PERMS, LOOK, HOME, DONE)

    /** Otwarty krok, −1 = przywitanie zamknięte. */
    val step = MutableStateFlow(-1)
    /** Przywitanie już kiedyś przeszło – kolejne auto pyta tylko o kod. */
    val done = MutableStateFlow(false)
    private var sp: SharedPreferences? = null

    fun init(ctx: Context) {
        if (sp != null) return
        val p = ctx.applicationContext.getSharedPreferences("welcome", Context.MODE_PRIVATE)
        sp = p
        // kto używał aplikacji przed tą wersją, ma to za sobą
        done.value = p.getBoolean("done", Store.pairing.value != null || Store.skippedPairing.value || Garage.paired(ctx).isNotEmpty())
        p.edit().putBoolean("done", done.value).apply()
        step.value = p.getInt("step", -1)
    }

    fun move(from: Int, d: Int) = go(FLOW[(FLOW.indexOf(from) + d).coerceIn(0, FLOW.lastIndex)])

    fun go(s: Int) {
        step.value = s
        sp?.edit()?.putInt("step", s)?.apply()
    }

    fun finish() {
        if (Store.pairing.value == null) Store.skipPairing()
        done.value = true
        step.value = -1
        sp?.edit()?.putBoolean("done", true)?.putInt("step", -1)?.apply()
    }
}

private val SHOWN_STEPS = listOf(Welcome.LANG, Welcome.ABOUT, Welcome.CONNECT, Welcome.PERMS, Welcome.LOOK, Welcome.HOME)

/** @param onlyConnect kolejne auto albo ponowne parowanie: sam krok z kodem QR. */
@Composable
fun WelcomeScreen(step: Int, onlyConnect: Boolean, perms: Perms, actions: Actions, onPickCar: () -> Unit) {
    val still = LocalInspectionMode.current
    val pairing by Store.pairing.collectAsState()
    val scope = rememberCoroutineScope()
    val go = remember { Animatable(0f) }
    var leaving by remember { mutableStateOf(false) }
    fun drive(then: () -> Unit) {
        if (leaving) return
        leaving = true
        scope.launch {
            go.animateTo(1f, tween(1100, easing = FastOutSlowInEasing))
            then()
            leaving = false
            go.snapTo(0f)
        }
    }
    val again by Welcome.done.collectAsState()
    BackHandler(enabled = !onlyConnect && (step > Welcome.HELLO || again)) { if (step > Welcome.HELLO) Welcome.move(step, -1) else Welcome.finish() }

    Box(Modifier.fillMaxSize().then(if (C.isGlass) Modifier else Modifier.background(C.Bg))) {
        Aurora()
        AnimatedContent(
            step,
            transitionSpec = {
                val d = if (Welcome.FLOW.indexOf(targetState) > Welcome.FLOW.indexOf(initialState)) 1 else -1
                (slideInHorizontally(tween(520, easing = FastOutSlowInEasing)) { it / 2 * d } + fadeIn(tween(420))) togetherWith
                    (slideOutHorizontally(tween(420, easing = FastOutSlowInEasing)) { -it / 4 * d } + fadeOut(tween(220)))
            },
            label = "welcome", modifier = Modifier.fillMaxSize(),
        ) { s ->
            CompositionLocalProvider(LocalStagger provides remember { StaggerCounter() }) {
                when (s) {
                    Welcome.HELLO -> HelloPage(again, { go.value }) { drive { Welcome.go(Welcome.LANG) } }
                    Welcome.DONE -> DonePage(pairing?.driver, { go.value }) { drive { Welcome.finish() } }
                    else -> StepPage(s, onlyConnect, perms, actions, pairing, onPickCar, still)
                }
            }
        }
    }
}

@Composable
private fun HelloPage(again: Boolean, go: () -> Float, onStart: () -> Unit) {
    val t = rememberClock()
    Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClick = onStart)) {
        RoadScene(go = go)
        Column(
            Modifier.fillMaxWidth().statusBarsPadding().padding(top = 92.dp).graphicsLayer { alpha = 1f - (go() * 1.6f).coerceAtMost(1f); translationY = -go() * 60.dp.toPx() },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Greeting(88.sp)
            Text("Tu CAR OS Connect", fontSize = 21.sp, fontWeight = FontWeight.Medium, color = C.Text2, modifier = Modifier.stagger())
        }
        Box(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 28.dp, vertical = 24.dp).graphicsLayer {
                alpha = 1f - (go() * 2f).coerceAtMost(1f)
                val s = 1f + 0.02f * kotlin.math.sin(t.floatValue * 2.6f)
                scaleX = s; scaleY = s
            },
        ) { PrimaryButton("Zaczynamy", Icons.Rounded.ArrowForward, onStart) }
        // obejrzane z ustawień – można zamknąć
        if (again) Box(
            Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(16.dp).size(48.dp).clip(CircleShape).clickable { Welcome.finish() },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Close, "Zamknij", tint = C.Text, modifier = Modifier.size(26.dp)) }
    }
}

@Composable
private fun DonePage(driver: String?, go: () -> Float, onGo: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        RoadScene(go = go)
        Column(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 24.dp).padding(top = 48.dp).graphicsLayer { alpha = 1f - (go() * 1.6f).coerceAtMost(1f); translationY = -go() * 60.dp.toPx() },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DoneHero(150.dp)
            Text(
                "Wszystko gotowe" + (driver?.trim()?.takeIf { it.isNotEmpty() }?.let { ",\n$it" } ?: ""),
                fontSize = 36.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold, color = C.Text, textAlign = TextAlign.Center, modifier = Modifier.stagger(),
            )
        }
        Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 28.dp, vertical = 24.dp).graphicsLayer { alpha = 1f - (go() * 2f).coerceAtMost(1f) }) {
            PrimaryButton("Jedziemy", Icons.Rounded.DirectionsCar, onGo)
        }
    }
}

/** Zgoda do przyznania. */
private class Ask(val icon: ImageVector, val title: String, val sub: String, val ok: Boolean, val run: () -> Unit)

@Composable
private fun StepPage(s: Int, onlyConnect: Boolean, perms: Perms, actions: Actions, pairing: Link.Pairing?, onPickCar: () -> Unit, still: Boolean) {
    val car by Store.carName.collectAsState()
    val asks = listOf(
        Ask(Icons.Rounded.Bluetooth, "Bluetooth", "Rozpoznaje radio w aucie", perms.bt) { actions.requestBt() },
        Ask(Icons.Rounded.DirectionsCar, "Radio w aucie", car ?: "Wybierz z listy sparowanych", car != null) { if (perms.bt) onPickCar() else actions.requestBt() },
        Ask(Icons.Rounded.MyLocation, "Lokalizacja", "Zapisuje, gdzie stoi auto", perms.loc) { actions.requestLoc() },
        Ask(Icons.Rounded.LocationOn, "Lokalizacja zawsze", "Wybierz „Zezwalaj zawsze”, wtedy zapis działa po zgaszeniu auta", perms.bgLoc) { if (perms.loc) actions.requestBgLoc() else actions.requestLoc() },
        Ask(Icons.Rounded.Notifications, "Powiadomienia", "Pokazuje, gdzie zaparkowano", perms.notif) { actions.requestNotif() },
        Ask(Icons.Rounded.BatteryChargingFull, "Bateria bez ograniczeń", "System nie uśpi aplikacji", perms.battery) { actions.requestBattery() },
    )
    var scene by remember { mutableIntStateOf(0) }
    if (s == Welcome.ABOUT && !still) LaunchedEffect(Unit) { while (true) { delay(3600); scene = (scene + 1) % 3 } }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 26.dp).padding(top = 14.dp, bottom = 18.dp)) {
        Row(Modifier.height(48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (!onlyConnect) {
                Box(Modifier.size(44.dp).clip(CircleShape).clickable { Welcome.move(s, -1) }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.ArrowBack, "Wstecz", tint = C.Text, modifier = Modifier.size(26.dp))
                }
                Bars(SHOWN_STEPS.indexOf(s), Modifier.weight(1f))
            }
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (s) {
                Welcome.LANG -> {
                    LangHero()
                    Head("Wybierz język", if (Lang.en) Lang.raw("Wybierz język").orEmpty() else "Choose your language")
                    LangPick()
                }
                Welcome.ABOUT -> AnimatedContent(
                    scene, transitionSpec = { (slideInHorizontally(tween(480, easing = FastOutSlowInEasing)) { it / 2 } + fadeIn(tween(380))) togetherWith (slideOutHorizontally(tween(380)) { -it / 3 } + fadeOut(tween(200))) }, label = "scene",
                ) { n ->
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        when (n) { 0 -> ParkHero(); 1 -> WalkHero(); else -> PhoneHero(false) }
                        Head(
                            when (n) { 0 -> "Pamięta, gdzie stoi auto"; 1 -> "Doprowadzi do auta"; else -> "Rozmawia z radiem" },
                            when (n) { 0 -> "Gasisz silnik i miejsce zapisuje się samo."; 1 -> "Strzałka, odległość i trasa piesza."; else -> "Wyślij cel z telefonu, a CAR OS poprowadzi. Paliwo, trasy i serwis masz pod ręką." },
                        )
                    }
                }
                Welcome.CONNECT -> {
                    val body by CarData.carBody.collectAsState()
                    val paint by CarData.carPaint.collectAsState()
                    AnimatedContent(pairing != null, transitionSpec = { fadeIn(tween(500)) togetherWith fadeOut(tween(200)) }, label = "paired") { ok ->
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            if (ok) {
                                Turntable(body, paint ?: CarIcon.DEFAULT_COLOR)
                                Head("Połączono" + (pairing?.car?.let { " z\n$it" } ?: ""), "Obróć auto palcem.")
                            } else {
                                ScanHero()
                                Head("Połącz z autem", "W radiu otwórz Ustawienia → Telefon i sieci → CAR OS Connect i zeskanuj kod z ekranu.")
                            }
                        }
                    }
                }
                Welcome.PERMS -> {
                    PermHero(asks.count { it.ok }, asks.size)
                    Head("Zgody", "Bez nich telefon nie zapisze miejsca sam.")
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { asks.forEach { AskRow(it) } }
                    if (android.os.Build.MANUFACTURER.equals("xiaomi", true)) AskRow(
                        Ask(Icons.Rounded.PlayCircle, "Autostart (Xiaomi)", "Włącz CAR OS Connect na liście", false) { actions.openAutostart() }, "Otwórz",
                    )
                }
                Welcome.HOME -> {
                    Head("Wybierz ekran główny", "To zobaczysz po otwarciu aplikacji.")
                    HomePick()
                }
                else -> {
                    LookHero()
                    Head("Wybierz wygląd", "Zmienia się od razu.")
                    LookPick()
                }
            }
        }
        // jeden duży przycisk robi następną potrzebną rzecz
        when {
            s == Welcome.LANG -> PrimaryButton("Dalej", Icons.Rounded.ArrowForward) { Welcome.go(Welcome.ABOUT) }
            s == Welcome.ABOUT -> PrimaryButton("Dalej", Icons.Rounded.ArrowForward) { Welcome.go(Welcome.CONNECT) }
            s == Welcome.CONNECT && pairing == null -> {
                PrimaryButton("Skanuj kod", Icons.Rounded.QrCodeScanner) { actions.scanQr() }
                Later(if (onlyConnect) "Pomiń" else "Połączę później") { if (onlyConnect) Welcome.finish() else Welcome.go(Welcome.PERMS) }
            }
            s == Welcome.CONNECT -> if (!onlyConnect) PrimaryButton("Dalej", Icons.Rounded.ArrowForward) { Welcome.go(Welcome.PERMS) }
            s == Welcome.PERMS -> {
                val next = asks.firstOrNull { !it.ok }
                if (next == null) PrimaryButton("Dalej", Icons.Rounded.ArrowForward) { Welcome.go(Welcome.LOOK) }
                else {
                    PrimaryButton("Włącz: ${next.title}", next.icon) { next.run() }
                    Later("Zrobię to później") { Welcome.go(Welcome.LOOK) }
                }
            }
            s == Welcome.LOOK -> PrimaryButton("Dalej", Icons.Rounded.ArrowForward) { Welcome.go(Welcome.HOME) }
            else -> PrimaryButton("Gotowe", Icons.Rounded.Check) { Welcome.go(Welcome.DONE) }
        }
    }
}

@Composable
private fun Head(title: String, sub: String) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, fontSize = 31.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold, color = C.Text, textAlign = TextAlign.Center, modifier = Modifier.stagger())
        Text(sub, fontSize = 17.sp, lineHeight = 24.sp, color = C.Text2, textAlign = TextAlign.Center, modifier = Modifier.stagger())
    }
}

@Composable
private fun Later(text: String, onClick: () -> Unit) = Box(Modifier.fillMaxWidth().padding(top = 6.dp), contentAlignment = Alignment.Center) {
    Text(text, fontSize = 16.sp, color = C.Text2, modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 12.dp))
}

@Composable
private fun AskRow(a: Ask, label: String = "Włącz") {
    val shape = RoundedCornerShape(18.dp)
    val ok by animateFloatAsState(if (a.ok) 1f else 0f, tween(350), label = "ok")
    val green = C.Green
    Row(
        Modifier.stagger().fillMaxWidth().clip(shape).surface(shape, C.Card).background(green.copy(alpha = 0.10f * ok))
            .clickable(enabled = !a.ok, onClick = a.run).padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(a.icon, null, tint = if (a.ok) green else C.Accent, modifier = Modifier.size(25.dp))
        Column(Modifier.weight(1f)) {
            Text(a.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
            Text(a.sub, fontSize = 13.sp, lineHeight = 17.sp, color = C.Muted)
        }
        if (a.ok) Icon(Icons.Rounded.CheckCircle, "Włączone", tint = green, modifier = Modifier.size(26.dp).graphicsLayer { scaleX = 0.4f + 0.6f * ok; scaleY = scaleX })
        else Text(label, fontSize = 15.sp, color = C.Accent, fontWeight = FontWeight.SemiBold)
    }
}

/** Polski / English – zmiana całej aplikacji od razu (przywitanie i ustawienia). */
@Composable
fun LangPick() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(Triple("pl", "Polski", "Cześć"), Triple("en", "English", "Hello")).forEach { (code, name, hello) ->
            val on = Lang.en == (code == "en")
            val f by animateFloatAsState(if (on) 1f else 0f, tween(260), label = "lang")
            val shape = RoundedCornerShape(24.dp)
            val accent = C.Accent
            Row(
                Modifier.stagger().fillMaxWidth().clip(shape).surface(shape, C.Card).background(accent.copy(alpha = 0.14f * f)).border(2.5.dp, accent.copy(alpha = f), shape)
                    .clickable { Lang.set(ctx, code) }.padding(horizontal = 22.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(Lang.raw(name).orEmpty(), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = C.Text)
                    Text(Lang.raw(hello).orEmpty(), fontSize = 15.sp, color = C.Text2)
                }
                Icon(Icons.Rounded.CheckCircle, null, tint = accent, modifier = Modifier.size(32.dp).graphicsLayer { alpha = f; scaleX = 0.5f + 0.5f * f; scaleY = scaleX })
            }
        }
    }
}

/** Cztery wyglądy jako małe telefony. */
@Composable
private fun LookPick() {
    val mode by Store.theme.collectAsState()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf("auto" to "Jak telefon", "light" to "Jasny", "dark" to "Ciemny", "glass" to "Glass").forEach { (k, name) ->
            val on = mode == k
            val shape = RoundedCornerShape(18.dp)
            val accent = C.Accent
            Column(
                Modifier.stagger().weight(1f).clip(shape).background(if (on) accent.copy(alpha = 0.16f) else Color.Transparent)
                    .border(2.dp, if (on) accent else Color.Transparent, shape).clickable { Store.setTheme(k) }.padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val bg = when (k) {
                    "light" -> Brush.verticalGradient(listOf(C.LIGHT.bg, C.LIGHT.bg))
                    "dark" -> Brush.verticalGradient(listOf(C.DARK.bg, C.DARK.bg))
                    "glass" -> Brush.linearGradient(listOf(Glass.Violet, Glass.Sky, Glass.Pink))
                    else -> Brush.verticalGradient(0.499f to C.LIGHT.bg, 0.501f to C.DARK.bg)
                }
                Canvas(Modifier.size(50.dp, 92.dp).clip(RoundedCornerShape(12.dp)).background(bg).border(1.dp, C.Muted.copy(alpha = 0.6f), RoundedCornerShape(12.dp))) {
                    val u = size.width / 50f
                    val card = if (k == "light") Color.White else Color.White.copy(alpha = if (k == "glass") 0.35f else 0.16f)
                    drawRoundRect(card, Offset(7 * u, 12 * u), Size(36 * u, 26 * u), CornerRadius(6 * u))
                    drawRoundRect(card, Offset(7 * u, 43 * u), Size(36 * u, 14 * u), CornerRadius(5 * u))
                    drawRoundRect(accent, Offset(7 * u, 70 * u), Size(36 * u, 10 * u), CornerRadius(5 * u))
                }
                Text(name, fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, color = if (on) accent else C.Text, maxLines = 1)
            }
        }
    }
}

/** Dwa ekrany główne jako duże telefony; wybrany jest większy. */
@Composable
private fun HomePick() {
    val mode by Store.layout.collectAsState()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf(Triple("car", "Auto z przodu", "Duże auto, zasięg i skróty"), Triple("map", "Mapa w tle", "Mapa z autem i panel od dołu")).forEach { (k, name, sub) ->
            val on = mode == k
            val f by animateFloatAsState(if (on) 1f else 0f, androidx.compose.animation.core.spring(0.6f, 300f), label = "home")
            // sprężyna przestrzeliwuje (np. −0,003 albo 1,04), a kolor przyjmuje tylko 0..1 – inaczej aplikacja się wyłącza
            val a = f.coerceIn(0f, 1f)
            val shape = RoundedCornerShape(28.dp)
            val accent = C.Accent
            Column(
                Modifier.stagger().weight(1f).graphicsLayer { val z = 0.93f + 0.07f * f; scaleX = z; scaleY = z }.clip(shape)
                    .background(accent.copy(alpha = 0.16f * a)).border(2.dp, accent.copy(alpha = a), shape)
                    .clickable { Store.setLayout(k) }.padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.clip(RoundedCornerShape(20.dp)).border(2.dp, C.Muted.copy(alpha = 0.5f), RoundedCornerShape(20.dp))) { HomePhone(k) }
                Text(name, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = if (on) accent else C.Text)
                Text(sub, fontSize = 13.sp, lineHeight = 17.sp, color = C.Text2, textAlign = TextAlign.Center, minLines = 2)
            }
        }
    }
}

@Composable
private fun HomePhone(kind: String) {
    val body by CarData.carBody.collectAsState()
    val paint by CarData.carPaint.collectAsState()
    val car = remember(body, paint) {
        try { pl.mati.caros.core.Model3D.carIcon(body, paint ?: CarIcon.DEFAULT_COLOR, if (kind == "map") 35.0 else 128.0, if (kind == "map") 38.0 else 16.0, 260, outline = false).asImageBitmap() } catch (_: Exception) { null }
    }
    val t = rememberClock()
    val accent = C.Accent
    val bg = C.Bg
    val card = C.Raised
    val line = C.Text2
    Box(Modifier.fillMaxWidth().height(250.dp).background(bg)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val r = CornerRadius(w * 0.08f)
            if (kind == "map") {
                drawRect(card.copy(alpha = 0.6f))
                for (i in 0..3) drawLine(bg, Offset(-10f, h * (0.02f + i * 0.17f)), Offset(w + 10f, h * (0.10f + i * 0.17f)), w * (if (i == 1) 0.07f else 0.035f))
                for (i in 0..2) drawLine(bg, Offset(w * (0.25f + i * 0.33f), -10f), Offset(w * (0.12f + i * 0.33f), h * 0.7f), w * 0.04f)
                val q = (t.floatValue * 0.5f) % 1f
                drawCircle(accent.copy(alpha = 0.35f * (1f - q)), w * (0.10f + 0.20f * q), Offset(w * 0.5f, h * 0.30f))
                drawRoundRect(bg, Offset(0f, h * 0.55f), Size(w, h * 0.6f), CornerRadius(w * 0.12f))
                drawRoundRect(line.copy(alpha = 0.4f), Offset(w * 0.42f, h * 0.575f), Size(w * 0.16f, h * 0.012f), r)
                drawRoundRect(line.copy(alpha = 0.8f), Offset(w * 0.1f, h * 0.625f), Size(w * 0.5f, h * 0.032f), r)
                drawRoundRect(card, Offset(w * 0.08f, h * 0.70f), Size(w * 0.40f, h * 0.14f), r)
                drawRoundRect(card, Offset(w * 0.52f, h * 0.70f), Size(w * 0.40f, h * 0.14f), r)
            } else {
                drawRoundRect(line.copy(alpha = 0.8f), Offset(w * 0.1f, h * 0.07f), Size(w * 0.5f, h * 0.035f), r)
                drawOval(accent.copy(alpha = 0.22f), Offset(w * 0.08f, h * 0.36f), Size(w * 0.84f, h * 0.11f))
                drawRoundRect(line, Offset(w * 0.3f, h * 0.54f), Size(w * 0.4f, h * 0.05f), r)
                drawRoundRect(card, Offset(w * 0.1f, h * 0.63f), Size(w * 0.8f, h * 0.025f), r)
                drawRoundRect(accent, Offset(w * 0.1f, h * 0.63f), Size(w * 0.8f * (0.55f + 0.1f * kotlin.math.sin(t.floatValue)), h * 0.025f), r)
                for (i in 0..3) drawCircle(if (i == 0) accent else card, w * 0.075f, Offset(w * (0.17f + i * 0.22f), h * 0.76f))
            }
            drawRoundRect(card, Offset(w * 0.1f, h * 0.885f), Size(w * 0.8f, h * 0.075f), CornerRadius(h * 0.04f))
            for (i in 0..3) drawCircle(if (i == 0) accent else line.copy(alpha = 0.5f), w * 0.025f, Offset(w * (0.2f + i * 0.2f), h * 0.9225f))
        }
        car?.let {
            androidx.compose.foundation.Image(
                it, null, Modifier.align(Alignment.TopCenter).padding(top = if (kind == "map") 40.dp else 42.dp).size(if (kind == "map") 70.dp else 130.dp)
                    .graphicsLayer { translationY = kotlin.math.sin(t.floatValue * 1.3f) * 2.dp.toPx() },
            )
        }
    }
}

/** Postęp: bieżący odcinek dopełnia się po wejściu. */
@Composable
private fun Bars(at: Int, modifier: Modifier) {
    val still = LocalInspectionMode.current
    val p = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(700, delayMillis = 200, easing = FastOutSlowInEasing)) }
    val accent = C.Accent
    val track = C.Raised
    Canvas(modifier.height(6.dp)) {
        val gap = 8.dp.toPx()
        val w = (size.width - gap * (SHOWN_STEPS.size - 1)) / SHOWN_STEPS.size
        val r = CornerRadius(size.height / 2)
        SHOWN_STEPS.indices.forEach { i ->
            val x = i * (w + gap)
            drawRoundRect(track, Offset(x, 0f), Size(w, size.height), r)
            val f = if (i < at) 1f else if (i == at) p.value else 0f
            if (f > 0.02f) drawRoundRect(accent, Offset(x, 0f), Size(w * f, size.height), r)
        }
    }
}
