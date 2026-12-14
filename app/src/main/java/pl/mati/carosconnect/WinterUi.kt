package pl.mati.carosconnect

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import android.media.AudioAttributes
import android.media.SoundPool
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.tanh

/**
 * Zima w telefonie – to samo co w radiu: śnieg w całej aplikacji (w jeździe leci jak na szybę), zaśnieżona
 * mapa i auto, czapy śniegu, szron przy mrozie (do starcia palcem), lampki, sanie nad mapą, odliczanie,
 * petardy i fajerwerki w Nowy Rok i „Uwaga, ślisko”. Auto = 1 grudnia – 6 stycznia.
 */
object Winter {
    val active = MutableStateFlow(false)
    /** Pokaz fajerwerków: do kiedy (ms). */
    val fireworksUntil = MutableStateFlow(0L)
    /** Sanie nad mapą: zwiększ, żeby puścić od razu. */
    val sleighNow = MutableStateFlow(0)

    fun inSeason(c: Calendar = Calendar.getInstance()): Boolean {
        val m = c.get(Calendar.MONTH)
        return m == Calendar.DECEMBER || (m == Calendar.JANUARY && c.get(Calendar.DAY_OF_MONTH) <= 6)
    }

    /**
     * Co minutę (równo z pełną minutą) i przy każdym otwarciu aplikacji: stan eventu i noworoczny pokaz.
     * Pokaz raz w roku: o północy 1 stycznia, a jeśli aplikacja była wtedy zamknięta – przy pierwszym
     * otwarciu po tej chwili (do końca stycznia). W czasie jazdy czeka na postój.
     */
    fun tick() {
        val c = Calendar.getInstance()
        active.value = if (!Events.enabled("zima")) false else when (Store.winter.value) {
            "on" -> true
            "off" -> false
            else -> inSeason(c)
        }
        val y = c.get(Calendar.YEAR)
        if (Store.winter.value != "off" && Events.enabled("nowy-rok") && y >= 2027 && c.get(Calendar.MONTH) == Calendar.JANUARY &&
            Store.newYearShown.value < y && (!DriveService.running || DriveService.speedKmh <= 5)
        ) {
            Store.setNewYearShown(y)
            showFireworks(30)
        }
    }

    fun showFireworks(seconds: Int = 30) {
        fireworksUntil.value = System.currentTimeMillis() + seconds * 1000L
    }

    /** Odliczanie: (podpis, wartość, jednostka). */
    fun countdown(now: Calendar = Calendar.getInstance()): Triple<String, String, String> {
        val y = now.get(Calendar.YEAR)
        val m = now.get(Calendar.MONTH)
        val d = now.get(Calendar.DAY_OF_MONTH)
        fun daysTo(month: Int, day: Int, year: Int): Long {
            val t = Calendar.getInstance().apply { clear(); set(year, month, day) }
            val today = Calendar.getInstance().apply { clear(); set(y, m, d) }
            return (t.timeInMillis - today.timeInMillis) / 86_400_000L
        }
        return when {
            m == Calendar.JANUARY && d <= 6 -> Triple("Szczęśliwego Nowego Roku", "$y", "")
            m == Calendar.DECEMBER && d in 24..26 -> Triple("Wesołych Świąt!", if (d == 24) "Wigilia" else "${d - 24}. dzień Świąt", "")
            m == Calendar.DECEMBER && d == 31 -> {
                val left = Calendar.getInstance().apply { clear(); set(y + 1, Calendar.JANUARY, 1) }.timeInMillis - now.timeInMillis
                val h = left / 3_600_000L
                if (h >= 1) Triple("Do Nowego Roku", "$h", "godz.") else Triple("Do Nowego Roku", "${left / 60_000L}", "min")
            }
            m == Calendar.DECEMBER && d > 26 -> Triple("Do Sylwestra", "${daysTo(Calendar.DECEMBER, 31, y)}", "dni")
            else -> {
                val year = if (m == Calendar.DECEMBER && d > 24) y + 1 else y
                val n = daysTo(Calendar.DECEMBER, 24, year)
                Triple("Do Wigilii", "$n", if (n == 1L) "dzień" else "dni")
            }
        }
    }

    /** Temperatura przy aucie (pogoda z ostatnich 3 h) – do „Uwaga, ślisko”. */
    fun carTemp(): Int? {
        val w = CarData.weather.value ?: return null
        if (System.currentTimeMillis() - w.time > 3 * 3_600_000L) return null
        return w.temp.roundToInt()
    }
}

// =====================================================================
// Śnieg w całej aplikacji
// =====================================================================

private class Flake {
    var x = 0.0; var y = 0.0; var z = 1.0
    var phase = 0.0; var size = 1f
    var sx = Float.NaN; var sy = Float.NaN
    var px = Float.NaN; var py = Float.NaN
}

/**
 * Padający śnieg nad całą aplikacją (nie przechwytuje dotyku). W jeździe (telefon w aucie) leci w ekran
 * jak na szybę – im szybciej, tym mocniej. Ok. 30 klatek/s.
 */
@Composable
fun WinterSnow() {
    val mode by Store.winter.collectAsState()
    LaunchedEffect(mode) {
        while (true) { Winter.tick(); delay(60_000 - System.currentTimeMillis() % 60_000 + 200) }
    }
    // pada tylko wtedy, gdy w pogodzie jest śnieg (albo podgląd z ustawień); gęstość wg pogody
    val sky = skyNow()
    val power = if (sky.fx == Sky.Fx.SNOW) sky.power else 0f
    if (power <= 0f) return
    val pw by androidx.compose.runtime.rememberUpdatedState(power)
    val flakes = remember { Array(75) { Flake() } }
    var area by remember { mutableStateOf(IntSize.Zero) }
    val tick = remember { mutableIntStateOf(0) }
    val light = C.isLight
    val dp = LocalDensity.current.density
    LaunchedEffect(area) {
        if (area == IntSize.Zero) return@LaunchedEffect
        val w = area.width.toDouble()
        val h = area.height.toDouble()
        val f = w * 0.5
        val cy = h * 0.4
        val rnd = Random(System.nanoTime())
        fun spawn(p: Flake, where: Int) {
            // 0 = gdziekolwiek, 1 = nad górną krawędzią, 2 = daleko przed autem
            p.z = if (where == 2) 1.0 else 0.25 + rnd.nextDouble() * 0.75
            p.x = (rnd.nextDouble() * 2 - 1) * 1.15 * p.z
            p.y = (if (where == 1) -cy - 12 * dp else rnd.nextDouble() * h - cy) / f * p.z
            p.phase = rnd.nextDouble() * 2 * PI
            p.size = 0.6f + rnd.nextFloat() * 1.2f
            p.px = Float.NaN; p.sx = Float.NaN
        }
        flakes.forEach { spawn(it, 0) }
        var last = System.nanoTime()
        var t = 0.0
        while (true) {
            val now = System.nanoTime()
            val dt = ((now - last) / 1e9).coerceIn(0.0, 0.1)
            last = now
            t += dt
            val kmh = if (DriveService.running) DriveService.speedKmh.coerceIn(0, 200) else 0
            val forward = kmh * 0.012
            val wind = 0.02 + sin(t * 0.3) * 0.02
            for (p in flakes) {
                p.x += (wind + sin(p.phase + t * 1.3) * 0.015) * dt
                p.y += 0.07 * dt
                p.z -= forward * dt
                val sx = (w / 2 + p.x / p.z * f).toFloat()
                val sy = (cy + p.y / p.z * f).toFloat()
                if (p.z < 0.12 || sy > h + 20 * dp || sx < -40 * dp || sx > w + 40 * dp) {
                    spawn(p, if (forward > 0.15 && rnd.nextFloat() < 0.75) 2 else 1)
                    continue
                }
                p.px = p.sx; p.py = p.sy
                p.sx = sx; p.sy = sy
            }
            tick.intValue++
            delay(33)
        }
    }
    Canvas(Modifier.fillMaxSize().onSizeChanged { area = it }) {
        @Suppress("UNUSED_EXPRESSION") tick.intValue
        val n = (75 * (0.3f + 0.7f * pw)).toInt().coerceAtMost(75)
        for (i in 0 until n) {
            val p = flakes[i]
            if (p.sx.isNaN()) continue
            val z = p.z.toFloat()
            val r = ((0.8f + p.size) * dp / z).coerceAtMost(7f * dp)
            val a = (0.35f + 0.6f * (1f - z)).coerceIn(0.3f, 0.95f)
            val c = Offset(p.sx, p.sy)
            if (light) drawCircle(Color(0x30223344), r + 0.9f * dp, c)
            val moved = if (p.px.isNaN()) 0f else hypot(p.sx - p.px, p.sy - p.py)
            if (moved > r * 2.5f) {
                drawLine(Color.White.copy(alpha = a * 0.8f), Offset(p.px, p.py), c, strokeWidth = r * 1.4f, cap = StrokeCap.Round)
            } else {
                if (r > 3f * dp) drawCircle(Color.White.copy(alpha = a * 0.25f), r * 1.8f, c)
                drawCircle(Color.White.copy(alpha = a), r, c)
            }
        }
    }
}

// =====================================================================
// Czapy śniegu na kartach i dolnym pasku
// =====================================================================

/** Czapa śniegu z soplami na górnej krawędzi. Wstawiać PRZED `clip`. [radius] – zaokrąglenie rogów. */
fun Modifier.snowCap(radius: Dp = 24.dp, height: Dp = 8.dp): Modifier = composed {
    val on by Winter.active.collectAsState()
    if (!on) this else this.drawWithCache {
        val h = height.toPx()
        val w = size.width
        val inset = (radius.toPx() * 0.55f).coerceAtMost(w / 4)
        val rnd = Random((w * 31 + size.height).toInt())
        val cap = Path()
        val base = h * 0.45f
        cap.moveTo(inset - h * 0.3f, base)
        cap.quadraticBezierTo(inset - h * 0.25f, -h * 0.25f, inset + h * 0.6f, -h * 0.42f)
        var x = inset + h * 0.6f
        val end = w - inset - h * 0.6f
        while (x < end) {
            val nx = min(x + h * (2.4f + rnd.nextFloat() * 3.2f), end)
            val peak = -h * (0.5f + rnd.nextFloat() * 0.45f)
            cap.quadraticBezierTo((x + nx) / 2, peak - h * 0.2f, nx, -h * (0.38f + rnd.nextFloat() * 0.12f))
            x = nx
        }
        cap.quadraticBezierTo(w - inset + h * 0.25f, -h * 0.25f, w - inset + h * 0.3f, base)
        cap.close()
        val ice = Path()
        val n = (w / (h * 9)).toInt().coerceIn(1, 6)
        repeat(n) {
            val ix = inset + (w - 2 * inset) * (it + 0.25f + rnd.nextFloat() * 0.5f) / n
            val len = h * (0.5f + rnd.nextFloat() * 0.9f)
            val iw = h * 0.22f
            ice.moveTo(ix - iw, base - 1f)
            ice.quadraticBezierTo(ix - iw * 0.2f, base + len * 0.6f, ix, base + len)
            ice.quadraticBezierTo(ix + iw * 0.2f, base + len * 0.6f, ix + iw, base - 1f)
            ice.close()
        }
        val snow = Brush.verticalGradient(listOf(Color.White, Color(0xFFDCE6F1)), startY = -h, endY = base)
        val iceBrush = Brush.verticalGradient(listOf(Color(0xEEF2F8FF), Color(0x66BFD8F0)), startY = base, endY = base + h * 1.4f)
        onDrawWithContent {
            drawContent()
            translate(0f, 1.5f) { drawPath(cap, Color(0x33000000)) }
            drawPath(ice, iceBrush)
            drawPath(cap, snow)
        }
    }
}

// =====================================================================
// Szron w rogach ekranu – zetrzyj palcem, po chwili odrasta
// =====================================================================

object Frost {
    class Wipe(val x: Float, val y: Float, val t: Long)
    internal val wipes = mutableStateListOf<Wipe>()
    internal var area = IntSize.Zero
    internal var radiusPx = 400f
    const val REGROW_MS = 90_000L
    /** Szron widoczny (mróz albo podgląd) – tylko wtedy da się go ścierać. */
    @Volatile internal var on = false
    /** Podgląd z ustawień: do kiedy (ms). */
    val previewUntil = MutableStateFlow(0L)

    internal fun record(p: Offset) {
        val w = area.width.toFloat()
        val h = area.height.toFloat()
        if (w <= 0f) return
        val r = radiusPx
        val near = hypot(p.x, p.y) < r || hypot(w - p.x, p.y) < r || hypot(p.x, h - p.y) < r || hypot(w - p.x, h - p.y) < r
        if (!near) return
        val last = wipes.lastOrNull()
        if (last != null && hypot(last.x - p.x, last.y - p.y) < 10f) return
        wipes += Wipe(p.x, p.y, System.currentTimeMillis())
        while (wipes.size > 400) wipes.removeAt(0)
    }
}

/** Na głównym kontenerze: podgląda dotyk (nie zabiera go) – ścieranie szronu palcem. */
fun Modifier.frostWipe(): Modifier = this.pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            // krople deszczu na szybie też da się zetrzeć
            if (WetGlass.on) e.changes.forEach { if (it.pressed) WetGlass.touch(it.position) }
            // przebijanie balonów (eventy)
            if (EventTouch.on) e.changes.forEach { if (it.pressed && !it.previousPressed) EventTouch.touch(it.position) }
            if (!Frost.on) continue
            e.changes.forEach { if (it.pressed) Frost.record(it.position) }
        }
    }
}

private fun frostTexture(s: Int): Bitmap {
    val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(b)
    val rnd = Random(7)
    val base = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        shader = android.graphics.RadialGradient(
            0f, 0f, s * 0.95f,
            intArrayOf(0x8CEAF3FF.toInt(), 0x40DCEBFA, 0x00DCEBFA),
            floatArrayOf(0f, 0.55f, 1f), android.graphics.Shader.TileMode.CLAMP,
        )
    }
    c.drawRect(0f, 0f, s.toFloat(), s.toFloat(), base)
    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        strokeCap = android.graphics.Paint.Cap.ROUND
    }
    val k = s / 450f
    repeat(220) {
        val r = s * 0.9f * rnd.nextFloat().toDouble().pow(1.7).toFloat()
        val a = rnd.nextFloat() * (PI / 2).toFloat()
        val x = r * cos(a)
        val y = r * sin(a)
        val fade = (1f - r / (s * 0.9f)).coerceIn(0f, 1f)
        val len = (8f + rnd.nextFloat() * 34f * (0.4f + fade)) * k
        val dir = rnd.nextFloat() * (2 * PI).toFloat()
        p.strokeWidth = (0.8f + rnd.nextFloat() * 1.1f) * k
        p.color = android.graphics.Color.argb((50 + 150 * fade).toInt(), 245, 250, 255)
        val ex = x + cos(dir) * len
        val ey = y + sin(dir) * len
        c.drawLine(x, y, ex, ey, p)
        val branches = 2 + rnd.nextInt(3)
        repeat(branches) { kk ->
            val t = (kk + 1f) / (branches + 1)
            val bx = x + (ex - x) * t
            val by = y + (ey - y) * t
            val bl = len * (0.25f + rnd.nextFloat() * 0.25f)
            for (sgn in intArrayOf(-1, 1)) {
                val ba = dir + sgn * (PI / 3).toFloat()
                c.drawLine(bx, by, bx + cos(ba) * bl, by + sin(ba) * bl, p)
            }
        }
    }
    return b
}

/**
 * Szron przy 0 °C i mrozie przy aucie (pogoda z ostatnich 3 h) – narasta powoli, znika od +2 °C,
 * żeby nie migał, gdy temperatura skacze między 0 a 1 °C. Wyłączona zima = brak szronu.
 */
@Composable
fun FrostOverlay() {
    val mode by Store.winter.collectAsState()
    val weather by CarData.weather.collectAsState()
    var minute by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); minute++ } }
    val t = remember(weather, minute) { Winter.carTemp() }
    // szron od 0 °C w dół – im zimniej, tym większy (0 °C mały, od −8 °C pełny); powyżej zera znika
    var cold by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(t) {
        val v = t?.toFloat() ?: return@LaunchedEffect
        cold = if (v <= 0f) 0.75f + 0.55f * ((-v).coerceIn(0f, 8f) / 8f) else null
    }
    val previewUntil by Frost.previewUntil.collectAsState()
    var preview by remember { mutableStateOf(false) }
    LaunchedEffect(previewUntil) {
        val left = previewUntil - System.currentTimeMillis()
        preview = left > 0
        if (left > 0) { delay(left); preview = false }
    }
    val on = mode != "off" && (cold != null || preview)
    SideEffect { Frost.on = on }
    val grow by androidx.compose.animation.core.animateFloatAsState(cold ?: 1.1f, tween(6000), label = "frost")
    AnimatedVisibility(on, enter = fadeIn(tween(4000)), exit = fadeOut(tween(4000))) { FrostLayer(grow) }
}

@Composable
private fun FrostLayer(grow: Float) {
    val density = LocalDensity.current.density
    val sizePx = (170 * density).toInt()
    val tex by produceState<ImageBitmap?>(null, sizePx) {
        value = withContext(Dispatchers.Default) { frostTexture(sizePx).asImageBitmap() }
    }
    var clock by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Frost.wipes.size) {
        while (Frost.wipes.any { System.currentTimeMillis() - it.t < Frost.REGROW_MS }) {
            clock = System.currentTimeMillis()
            delay(1500)
        }
        Frost.wipes.removeAll { System.currentTimeMillis() - it.t >= Frost.REGROW_MS }
    }
    val img = tex ?: return
    Frost.radiusPx = sizePx * grow
    val wipeR = 30 * density
    Canvas(
        Modifier.fillMaxSize()
            .onSizeChanged { Frost.area = it }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
    ) {
        val now = clock
        val w = size.width
        val h = size.height
        val c = Offset(w / 2, h / 2)
        // cztery rogi (lustrzane odbicia), każdy powiększony od swojego narożnika
        withTransform({ scale(grow, grow, pivot = Offset.Zero) }) { drawImage(img) }
        withTransform({ scale(-1f, 1f, pivot = c); scale(grow, grow, pivot = Offset.Zero) }) { drawImage(img) }
        withTransform({ scale(1f, -1f, pivot = c); scale(grow, grow, pivot = Offset.Zero) }) { drawImage(img) }
        withTransform({ scale(-1f, -1f, pivot = c); scale(grow, grow, pivot = Offset.Zero) }) { drawImage(img) }
        for (wp in Frost.wipes) {
            val age = (now - wp.t).toFloat() / Frost.REGROW_MS
            if (age >= 1f) continue
            drawCircle(Color.Black.copy(alpha = (1f - age).coerceIn(0f, 1f)), wipeR, Offset(wp.x, wp.y), blendMode = BlendMode.DstOut)
        }
    }
}

// =====================================================================
// Lampki choinkowe u góry ekranu
// =====================================================================

private val BULBS = listOf(Color(0xFFFF3B30), Color(0xFFFFCC00), Color(0xFF34C759), Color(0xFF0A84FF), Color(0xFFFF2D92))

@Composable
fun ChristmasLights() {
    val on by Winter.active.collectAsState()
    // poza zimą – lampki eventu w jego kolorach
    val bulbs = if (on) BULBS else eventLights() ?: return
    var phase by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(750); phase++ } }
    Canvas(Modifier.fillMaxWidth().statusBarsPadding().height(4.dp)) {
        val dp = density
        val span = 110 * dp
        val step = 26 * dp
        val baseY = 1 * dp
        val sag = 8 * dp
        var x0 = 0f
        var idx = 0
        val ph = phase
        while (x0 < size.width) {
            val x1 = min(x0 + span, size.width)
            val path = Path().apply {
                moveTo(x0, baseY)
                quadraticBezierTo((x0 + x1) / 2, baseY + sag * 2, x1, baseY)
            }
            drawPath(path, Color(0xFF2E3A2E), style = Stroke(1.4f * dp))
            var x = x0 + step / 2
            while (x < x1 - step / 3) {
                val t = (x - x0) / (x1 - x0)
                val y = baseY + sag * 4 * t * (1 - t)
                val col = bulbs[idx % bulbs.size]
                val lit = (idx + ph) % 3 != 0
                drawRect(Color(0xFF3A4A3A), Offset(x - 1.6f * dp, y), Size(3.2f * dp, 3f * dp))
                val c = Offset(x, y + 6.5f * dp)
                if (lit) drawCircle(col.copy(alpha = 0.35f), 7 * dp, c)
                drawOval(if (lit) col else Color(col.red * 0.35f + 0.05f, col.green * 0.35f + 0.05f, col.blue * 0.35f + 0.06f), Offset(x - 2.6f * dp, y + 2.5f * dp), Size(5.2f * dp, 7.5f * dp))
                if (lit) drawCircle(Color.White.copy(alpha = 0.7f), 1.1f * dp, Offset(x - 0.8f * dp, y + 5f * dp))
                x += step
                idx++
            }
            x0 = x1
        }
    }
}

// =====================================================================
// Sanie Mikołaja nad mapą
// =====================================================================

private class Spark(var x: Float, var y: Float, var vx: Float, var vy: Float, var life: Float, val gold: Boolean)

@Composable
fun SleighOverlay(modifier: Modifier) {
    val on by Winter.active.collectAsState()
    if (!on) return
    val now by Winter.sleighNow.collectAsState()
    var p by remember { mutableStateOf(-1f) }
    val sparks = remember { ArrayList<Spark>() }
    var area by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(now) {
        if (now == 0) delay(20_000)
        val rnd = Random(System.nanoTime())
        while (true) {
            val dur = 7_000f
            val start = System.currentTimeMillis()
            while (true) {
                val t = (System.currentTimeMillis() - start) / dur
                if (t >= 1f) break
                p = t
                if (area.width > 0) {
                    val (sx, sy) = sleighPos(t, area)
                    repeat(2) { sparks += Spark(sx, sy + 12f, -40f + rnd.nextFloat() * 30f, 10f + rnd.nextFloat() * 30f, 1f, rnd.nextBoolean()) }
                }
                sparks.forEach { s -> s.x += s.vx * 0.033f; s.y += s.vy * 0.033f; s.life -= 0.033f / 1.3f }
                sparks.removeAll { it.life <= 0f }
                delay(33)
            }
            p = -1f
            sparks.clear()
            delay((360_000 + rnd.nextInt(180_000)).toLong())
        }
    }
    Canvas(modifier.onSizeChanged { area = it }) {
        val t = p
        if (t < 0f) return@Canvas
        for (s in sparks) {
            drawCircle((if (s.gold) Color(0xFFFFD27A) else Color.White).copy(alpha = s.life.coerceIn(0f, 1f)), 2f * density * s.life + 0.6f, Offset(s.x, s.y))
        }
        val (x, y) = sleighPos(t, area)
        val sc = 110 * density / 160f
        translate(x - 80 * sc, y - 25 * sc) {
            rotate(-6f + sin(t * 40f) * 1.5f, pivot = Offset(80 * sc, 25 * sc)) {
                scale(sc, sc, pivot = Offset.Zero) { drawSleigh(t) }
            }
        }
    }
}

private fun sleighPos(t: Float, area: IntSize): Pair<Float, Float> {
    val w = area.width.toFloat()
    val h = area.height.toFloat()
    return (-0.25f * w + t * 1.5f * w) to (h * 0.44f - sin(t * PI.toFloat()) * h * 0.06f + sin(t * 30f) * 3f) // środek mapy – u góry zasłaniały go karty
}

/** Sanie, Mikołaj i dwa renifery (lecą w prawo), w jednostkach 160 × 50. */
private fun DrawScope.drawSleigh(t: Float) {
    val red = Color(0xFFD0342C)
    val gold = Color(0xFFE8B84A)
    val brown = Color(0xFF8B5A2B)
    val dark = Color(0xFF3A2416)
    val white = Color(0xFFF7F4EE)
    val leg = sin(t * 60f) * 4f
    for ((rx, ry) in listOf(112f to 14f, 76f to 18f)) {
        drawOval(brown, Offset(rx, ry + 8), Size(26f, 10f))
        drawLine(brown, Offset(rx + 22, ry + 10), Offset(rx + 28, ry + 2), 3.2f, StrokeCap.Round)
        drawOval(brown, Offset(rx + 26, ry - 2), Size(9f, 6f))
        drawCircle(red, 1.6f, Offset(rx + 35, ry + 1))
        drawLine(dark, Offset(rx + 28, ry - 1), Offset(rx + 25, ry - 8), 1.3f, StrokeCap.Round)
        drawLine(dark, Offset(rx + 26, ry - 5), Offset(rx + 22, ry - 7), 1.1f, StrokeCap.Round)
        drawLine(dark, Offset(rx + 31, ry - 1), Offset(rx + 33, ry - 8), 1.3f, StrokeCap.Round)
        drawLine(dark, Offset(rx + 32, ry - 5), Offset(rx + 36, ry - 7), 1.1f, StrokeCap.Round)
        drawLine(brown, Offset(rx + 20, ry + 16), Offset(rx + 27 + leg, ry + 24), 2.2f, StrokeCap.Round)
        drawLine(brown, Offset(rx + 17, ry + 16), Offset(rx + 23 - leg, ry + 25), 2.2f, StrokeCap.Round)
        drawLine(brown, Offset(rx + 5, ry + 16), Offset(rx - 2 - leg, ry + 24), 2.2f, StrokeCap.Round)
        drawLine(brown, Offset(rx + 8, ry + 16), Offset(rx + 2 + leg, ry + 25), 2.2f, StrokeCap.Round)
        drawLine(dark, Offset(rx + 3, ry + 10), Offset(rx - 1, ry + 7), 1.6f, StrokeCap.Round)
    }
    drawLine(gold, Offset(44f, 14f), Offset(82f, 24f), 1.1f)
    drawLine(gold, Offset(100f, 24f), Offset(118f, 20f), 1.1f)
    drawCircle(Color(0xFF7A4E2A), 7f, Offset(20f, 14f))
    drawOval(red, Offset(29f, 6f), Size(14f, 14f))
    drawCircle(Color(0xFFF2C9A0), 3.4f, Offset(38f, 4.5f))
    drawCircle(white, 3f, Offset(39f, 7f))
    val hat = Path().apply { moveTo(34.5f, 2.5f); lineTo(41.5f, 2.5f); lineTo(45f, -3f); close() }
    drawPath(hat, red)
    drawCircle(white, 1.4f, Offset(45f, -3f))
    val body = Path().apply {
        moveTo(10f, 16f); lineTo(54f, 16f)
        quadraticBezierTo(62f, 17f, 58f, 30f)
        lineTo(16f, 31f)
        quadraticBezierTo(6f, 29f, 10f, 16f)
        close()
    }
    drawPath(body, red)
    drawLine(gold, Offset(12f, 19f), Offset(55f, 19f), 1.4f)
    drawLine(gold, Offset(18f, 31f), Offset(18f, 37f), 1.4f)
    drawLine(gold, Offset(48f, 31f), Offset(48f, 37f), 1.4f)
    val runner = Path().apply { moveTo(8f, 37f); lineTo(60f, 37f); quadraticBezierTo(68f, 37f, 66f, 31f) }
    drawPath(runner, gold, style = Stroke(1.8f, cap = StrokeCap.Round))
}

// =====================================================================
// Nowy Rok: petardy i fajerwerki – raz w roku (północ 1 stycznia albo pierwsze otwarcie aplikacji po niej)
// =====================================================================

/** kind: 0 gwiazda, 1 trzaskająca gwiazda (mruga), 2 iskra petardy, 3 strzęp papieru, 4 rakieta, 5 iskra lontu / ślad, 6 złota wierzba */
private class Bit(
    var x: Float, var y: Float, var vx: Float, var vy: Float,
    val kind: Int, val color: Color, val maxLife: Float, val size: Float,
) {
    var life = 1f
    var spin = 0f
    var spinV = 0f
}

/** Błysk wybuchu z falą uderzeniową; [t] 0 → 1. */
private class Blast(val x: Float, val y: Float, val r: Float, val color: Color) { var t = 0f }

private class Puff(var x: Float, var y: Float, var r: Float, val grow: Float, val maxLife: Float, val vx: Float) { var life = 1f }

/** Petarda z palącym się lontem – wybucha, gdy lont się skończy. */
private class Cracker(val x: Float, val y: Float, var fuse: Float, val small: Boolean)

private val FW_COLORS = listOf(Color(0xFFFF453A), Color(0xFFFFD60A), Color(0xFF32D74B), Color(0xFF64D2FF), Color(0xFFBF5AF2), Color(0xFFFF9F0A), Color.White)
private val SPARKS = listOf(Color.White, Color(0xFFFFF3B0), Color(0xFFFFD60A), Color(0xFFFF9F0A))
private val PAPER = listOf(Color(0xFFD7262B), Color(0xFFB3141B), Color(0xFFE8453C), Color(0xFFF2C94C))
private val GOLD = Color(0xFFFFC65A)

/** Dźwięki generowane w aplikacji: huk petardy, trzask z taśmy, boom fajerwerku z trzaskaniem. */
private class BangSounds {
    private val pool = SoundPool.Builder()
        .setMaxStreams(8)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        .build()
    var bang = 0
    var crack = 0
    var boom = 0

    suspend fun load(dir: File) {
        withContext(Dispatchers.IO) { try {
            val rate = 22050
            bang = pool.load(wav(File(dir, "fx_bang.wav"), synth(rate, 0.05f, 80f, 0.7f, 0.6f, 0.3f, 0, 1), rate), 1)
            crack = pool.load(wav(File(dir, "fx_crack.wav"), synth(rate, 0.018f, 160f, 0.85f, 0.22f, 0.15f, 0, 2), rate), 1)
            boom = pool.load(wav(File(dir, "fx_boom.wav"), synth(rate, 0.14f, 55f, 0.3f, 1.4f, 0.35f, 45, 3), rate), 1)
        } catch (_: Exception) {
        } }
    }

    /** [pan] 0 = lewo, 1 = prawo; lekko losowa wysokość, żeby każdy huk był inny. */
    fun play(id: Int, pan: Float, vol: Float) {
        if (id == 0) return
        val p = pan.coerceIn(0f, 1f)
        try { pool.play(id, vol * (1.15f - p * 0.6f).coerceAtMost(1f), vol * (0.55f + p * 0.6f).coerceAtMost(1f), 1, 0, 0.9f + Random.nextFloat() * 0.2f) } catch (_: Exception) {}
    }

    fun release() {
        try { pool.release() } catch (_: Exception) {}
    }

    private fun synth(rate: Int, tau: Float, thump: Float, bright: Float, len: Float, echo: Float, crackles: Int, seed: Int): ShortArray {
        val n = (rate * len).toInt()
        val out = FloatArray(n)
        val rnd = Random(seed)
        var lp = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / rate
            val att = if (t < 0.0015f) t / 0.0015f else 1f
            lp += bright * (rnd.nextFloat() * 2f - 1f - lp)
            // dudnienie z opadającym tonem
            val body = sin(2 * PI * thump * (t - 0.4f * t * t)).toFloat() * exp(-t / (tau * 1.8f))
            out[i] = (lp * 1.6f * exp(-t / tau) + body * 0.9f) * att
        }
        // trzaskanie gwiazd po wybuchu fajerwerku
        repeat(crackles) {
            val start = (rate * (0.25f + rnd.nextFloat() * (len - 0.4f))).toInt()
            val cl = (rate * 0.004f).toInt()
            val amp = 0.2f + rnd.nextFloat() * 0.35f
            for (k in 0 until cl) { val j = start + k; if (j < n) out[j] += (rnd.nextFloat() * 2f - 1f) * amp * exp(-k.toFloat() / (cl * 0.3f)) }
        }
        // odbicie od budynków
        val d = (rate * 0.11f).toInt()
        if (echo > 0f) for (i in n - 1 downTo d) out[i] += out[i - d] * echo
        val fade = (rate * 0.01f).toInt()
        val k = 2.2f
        val norm = tanh(k)
        return ShortArray(n) { i ->
            val f = if (i > n - fade) (n - i).toFloat() / fade else 1f
            (tanh(out[i] * k) / norm * 0.92f * f * 32767f).toInt().toShort()
        }
    }

    private fun wav(f: File, pcm: ShortArray, rate: Int): String {
        val b = ByteBuffer.allocate(44 + pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()); b.putInt(36 + pcm.size * 2); b.put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()); b.putInt(16); b.putShort(1); b.putShort(1); b.putInt(rate); b.putInt(rate * 2); b.putShort(2); b.putShort(16)
        b.put("data".toByteArray()); b.putInt(pcm.size * 2)
        for (s in pcm) b.putShort(s)
        f.writeBytes(b.array())
        return f.absolutePath
    }
}

@Composable
fun FireworksOverlay() {
    val until by Winter.fireworksUntil.collectAsState()
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(until) {
        while (System.currentTimeMillis() < until) { nowMs = System.currentTimeMillis(); delay(500) }
        nowMs = System.currentTimeMillis()
    }
    AnimatedVisibility(until > nowMs, enter = fadeIn(), exit = fadeOut(tween(900))) { NewYearShow() }
}

@Composable
private fun NewYearShow() {
    val ctx = LocalContext.current
    val density = LocalDensity.current.density
    val bits = remember { ArrayList<Bit>() }
    val blasts = remember { ArrayList<Blast>() }
    val puffs = remember { ArrayList<Puff>() }
    val crackers = remember { ArrayList<Cracker>() }
    val frame = remember { mutableLongStateOf(0L) }
    val flash = remember { mutableFloatStateOf(0f) }
    val shake = remember { mutableFloatStateOf(0f) }
    var area by remember { mutableStateOf(IntSize.Zero) }
    val sounds = remember { BangSounds() }
    DisposableEffect(Unit) { onDispose { sounds.release() } }
    LaunchedEffect(Unit) { sounds.load(ctx.cacheDir) }
    val year = remember { Calendar.getInstance().let { if (it.get(Calendar.MONTH) == Calendar.DECEMBER) it.get(Calendar.YEAR) + 1 else it.get(Calendar.YEAR) } }

    LaunchedEffect(area) {
        if (area == IntSize.Zero) return@LaunchedEffect
        val w = area.width.toFloat()
        val h = area.height.toFloat()
        val d = density
        val rnd = Random(System.nanoTime())
        fun r(a: Float, b: Float) = a + rnd.nextFloat() * (b - a)
        // dźwięk tylko na postoju – huk w czasie jazdy mógłby przestraszyć
        // wibracje przy wybuchach: [ms] długość, [amp] siła 1–255
        val vib = try { ctx.getSystemService(android.os.Vibrator::class.java)?.takeIf { it.hasVibrator() } } catch (_: Exception) { null }
        fun buzz(ms: Long, amp: Int) {
            if (!Store.fireworksVibe.value || vib == null) return
            try { vib.vibrate(android.os.VibrationEffect.createOneShot(ms, if (vib.hasAmplitudeControl()) amp else android.os.VibrationEffect.DEFAULT_AMPLITUDE)) } catch (_: Exception) {}
        }
        fun sound(id: Int, x: Float, vol: Float) {
            if (Store.fireworksSound.value && (!DriveService.running || DriveService.speedKmh <= 5)) sounds.play(id, x / w, vol)
        }

        fun petarda(x: Float, y: Float, small: Boolean) {
            val s = if (small) 0.55f else 1f
            blasts += Blast(x, y, 95f * d * s, Color(0xFFFFE08A))
            repeat(if (small) 12 else 34) {
                val a = r(0f, 2 * PI.toFloat())
                val v = r(260f, 640f) * d * s
                bits += Bit(x, y, cos(a) * v, sin(a) * v - 60f * d, 2, SPARKS[rnd.nextInt(SPARKS.size)], r(0.25f, 0.55f), r(1.6f, 2.6f) * d)
            }
            repeat(if (small) 3 else 10) {
                bits += Bit(x, y, r(-240f, 240f) * d * s, -r(120f, 380f) * d * s, 3, PAPER[rnd.nextInt(PAPER.size)], r(1.6f, 2.8f), r(4f, 7f) * d * (0.7f + 0.3f * s)).also {
                    it.spin = r(0f, 6.3f); it.spinV = r(6f, 14f) * if (rnd.nextBoolean()) 1 else -1
                }
            }
            repeat(if (small) 1 else 4) {
                puffs += Puff(x + r(-14f, 14f) * d * s, y + r(-8f, 4f) * d, 14f * d * s, r(22f, 40f) * d * s, r(2.2f, 3.6f), r(-10f, 10f) * d)
            }
            flash.floatValue = maxOf(flash.floatValue, if (small) 0.05f else 0.2f)
            shake.floatValue = maxOf(shake.floatValue, (if (small) 2.5f else 8f) * d)
            if (small) sound(sounds.crack, x, 0.45f) else sound(sounds.bang, x, 0.8f)
            if (small) buzz(18, 110) else buzz(70, 255)
        }

        // wybuch rakiety dzieje się w trakcie przeglądania listy iskier – nowe trafiają tu i dochodzą po pętli
        val spawn = ArrayList<Bit>()
        fun burst(x: Float, y: Float, color: Color) {
            val type = rnd.nextInt(3) // 0 kula, 1 trzaskająca, 2 złota wierzba
            val n = when (type) { 1 -> 50; 2 -> 46; else -> 70 }
            val speed = r(150f, 290f) * d
            val col2 = FW_COLORS[rnd.nextInt(FW_COLORS.size)]
            repeat(n) { k ->
                val a = k.toFloat() / n * 2 * PI.toFloat() + r(0f, 0.12f)
                val v = speed * r(0.55f, 1f)
                when (type) {
                    1 -> { spawn += Bit(x, y, cos(a) * v, sin(a) * v, 1, if (k % 2 == 0) Color.White else GOLD, r(1.6f, 2.3f), 2.2f * d) }
                    2 -> { spawn += Bit(x, y, cos(a) * v * 0.8f, sin(a) * v * 0.8f, 6, GOLD, r(2.2f, 3f), 2f * d) }
                    else -> { spawn += Bit(x, y, cos(a) * v, sin(a) * v, 0, if (k % 3 == 0) col2 else color, r(1.3f, 2f), 2.4f * d) }
                }
            }
            blasts += Blast(x, y, 70f * d, color)
            flash.floatValue = maxOf(flash.floatValue, 0.08f)
            sound(sounds.boom, x, 0.55f)
            buzz(35, 140)
        }

        var nextRocket = 0.4f
        var nextCracker = 0.15f
        var nextChain = 2.5f
        var last = 0L
        while (true) {
            val now = withFrameNanos { it }
            val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceIn(0.005f, 0.05f)
            last = now
            val busy = bits.size > 900

            nextRocket -= dt
            if (nextRocket <= 0f && !busy) {
                nextRocket = r(0.6f, 1.3f)
                bits += Bit(w * r(0.1f, 0.9f), h + 10f, r(-40f, 40f) * d, -h * r(0.7f, 0.95f), 4, FW_COLORS[rnd.nextInt(FW_COLORS.size)], 9f, 3f * d)
            }
            nextCracker -= dt
            if (nextCracker <= 0f && !busy) {
                nextCracker = r(0.7f, 1.5f)
                crackers += Cracker(w * r(0.08f, 0.92f), h * r(0.62f, 0.9f), r(0.5f, 1f), false)
            }
            nextChain -= dt
            if (nextChain <= 0f && !busy) {
                // taśma petard – seria małych wybuchów jeden po drugim
                nextChain = r(4.5f, 7f)
                val gap = r(26f, 36f) * d
                val x0 = w * r(0.06f, 0.4f)
                // cała taśma mieści się na ekranie
                val n = minOf(10 + rnd.nextInt(7), ((w * 0.95f - x0) / gap).toInt()).coerceAtLeast(4)
                val y0 = h * r(0.76f, 0.92f)
                val step = r(0.07f, 0.11f)
                for (k in 0 until n) crackers += Cracker(x0 + k * gap, y0 + r(-5f, 5f) * d, 0.35f + k * step, true)
            }

            val ci = crackers.iterator()
            while (ci.hasNext()) {
                val c = ci.next()
                c.fuse -= dt
                if (c.fuse <= 0f) { petarda(c.x, c.y, c.small); ci.remove() }
                else if (rnd.nextFloat() < 0.6f) {
                    val top = c.y - (if (c.small) 14f else 20f) * d
                    bits += Bit(c.x + 2f * d, top, r(-70f, 70f) * d, -r(40f, 150f) * d, 5, SPARKS[rnd.nextInt(SPARKS.size)], r(0.12f, 0.3f), 1.3f * d)
                }
            }

            val born = ArrayList<Bit>()
            for (p in bits) {
                when (p.kind) {
                    4 -> {
                        p.vy += h * 0.55f * dt
                        if (rnd.nextFloat() < 0.5f) born += Bit(p.x, p.y, r(-20f, 20f) * d, r(10f, 60f) * d, 5, GOLD, r(0.2f, 0.45f), 1.4f * d)
                        if (p.vy >= -h * 0.05f) { p.life = 0f; burst(p.x, p.y, p.color) }
                    }
                    0, 1 -> { val k = exp(-dt * 1.1f); p.vx *= k; p.vy = p.vy * k + 70f * d * dt }
                    6 -> { val k = exp(-dt * 1.6f); p.vx *= k; p.vy = p.vy * k + 55f * d * dt }
                    2 -> { val k = exp(-dt * 5f); p.vx *= k; p.vy = p.vy * k + 160f * d * dt }
                    3 -> {
                        val k = exp(-dt * 2.2f)
                        p.spin += p.spinV * dt
                        p.vx = p.vx * k + cos(p.spin) * 60f * d * dt
                        p.vy = p.vy * k + 380f * d * dt
                    }
                    else -> { val k = exp(-dt * 3f); p.vx *= k; p.vy = p.vy * k + 200f * d * dt }
                }
                p.x += p.vx * dt
                p.y += p.vy * dt
                if (p.kind != 4) p.life -= dt / p.maxLife
            }
            bits.removeAll { it.life <= 0f || it.y > h + 40f }
            bits += born
            bits += spawn
            spawn.clear()
            for (b in blasts) b.t += dt / 0.35f
            blasts.removeAll { it.t >= 1f }
            for (s in puffs) { s.life -= dt / s.maxLife; s.r += s.grow * dt; s.y -= 14f * d * dt; s.x += s.vx * dt }
            puffs.removeAll { it.life <= 0f }
            flash.floatValue *= exp(-dt * 9f)
            shake.floatValue *= exp(-dt * 12f)
            frame.longValue = now
        }
    }

    Box(
        Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .onSizeChanged { area = it }
            .clickable(remember { MutableInteractionSource() }, indication = null) { Winter.fireworksUntil.value = 0L },
    ) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val s = shake.floatValue
                val f = frame.longValue
                translationX = s * sin(f / 1.1e7f)
                translationY = s * cos(f / 1.4e7f)
            },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                @Suppress("UNUSED_VARIABLE") val f = frame.longValue
                val d = density
                // dym
                for (s in puffs) {
                    val a = (s.life * 0.32f).coerceAtMost(((1f - s.life) * 8f).coerceAtMost(1f) * 0.32f)
                    drawCircle(Brush.radialGradient(listOf(Color(0xFF9A9AA4).copy(alpha = a), Color.Transparent), Offset(s.x, s.y), s.r), s.r, Offset(s.x, s.y))
                }
                // petardy z palącym się lontem
                for (c in crackers) {
                    val bw = (if (c.small) 6f else 9f) * d
                    val bh = (if (c.small) 14f else 22f) * d
                    drawRoundRect(Color(0xFFC8161D), Offset(c.x - bw / 2, c.y - bh), Size(bw, bh), androidx.compose.ui.geometry.CornerRadius(2f * d))
                    drawRect(Color(0xFFF2C94C), Offset(c.x - bw / 2, c.y - bh * 0.62f), Size(bw, bh * 0.16f))
                    val tip = Offset(c.x + 2f * d, c.y - bh - 6f * d)
                    drawLine(Color(0xFF6B5B45), Offset(c.x, c.y - bh), tip, 1.5f * d)
                    val fl = 0.7f + 0.3f * sin(c.fuse * 70f)
                    drawCircle(Brush.radialGradient(listOf(Color.White, Color(0xFFFFB347).copy(alpha = 0.8f), Color.Transparent), tip, 9f * d * fl), 9f * d * fl, tip)
                }
                // błyski i fale uderzeniowe
                for (b in blasts) {
                    val e = 1f - (1f - b.t) * (1f - b.t)
                    val rad = b.r * (0.35f + 0.65f * e)
                    val a = (1f - b.t) * (1f - b.t)
                    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = a), b.color.copy(alpha = a * 0.7f), Color.Transparent), Offset(b.x, b.y), rad), rad, Offset(b.x, b.y))
                    if (b.t < 0.7f) drawCircle(Color.White.copy(alpha = 0.45f * (1f - b.t / 0.7f)), b.r * (0.4f + 2.2f * b.t), Offset(b.x, b.y), style = Stroke(3f * d * (1f - b.t)))
                }
                for (p in bits) {
                    val a = p.life.coerceIn(0f, 1f)
                    val pos = Offset(p.x, p.y)
                    when (p.kind) {
                        4 -> {
                            drawLine(Color(0xFFFFE2A0).copy(alpha = 0.9f), pos, Offset(p.x - p.vx * 0.035f, p.y - p.vy * 0.035f), p.size, StrokeCap.Round)
                            drawCircle(Color.White, p.size * 0.7f, pos)
                        }
                        0 -> {
                            drawLine(p.color.copy(alpha = a * 0.5f), pos, Offset(p.x - p.vx * 0.06f, p.y - p.vy * 0.06f), p.size * 0.9f, StrokeCap.Round)
                            drawCircle(p.color.copy(alpha = a), p.size, pos)
                        }
                        1 -> {
                            // gwiazdy trzaskają (mrugają) pod koniec
                            val on = p.life > 0.45f || sin(p.life * 90f + p.x) > 0f
                            drawCircle(p.color.copy(alpha = if (on) a else a * 0.15f), p.size * if (on) 1f else 0.6f, pos)
                        }
                        6 -> drawLine(p.color.copy(alpha = a * 0.85f), pos, Offset(p.x - p.vx * 0.22f, p.y - p.vy * 0.22f), p.size, StrokeCap.Round)
                        2 -> drawLine(p.color.copy(alpha = a), pos, Offset(p.x - p.vx * 0.025f, p.y - p.vy * 0.025f), p.size, StrokeCap.Round)
                        3 -> {
                            // strzęp papieru – obraca się w locie (raz szeroki, raz cienki)
                            val half = p.size * (0.25f + 0.75f * kotlin.math.abs(cos(p.spin * 1.3f))) / 2f
                            val dx = cos(p.spin) * half
                            val dy = sin(p.spin) * half
                            drawLine(p.color.copy(alpha = (a * 3f).coerceAtMost(1f)), Offset(p.x - dx, p.y - dy), Offset(p.x + dx, p.y + dy), p.size * 0.55f)
                        }
                        else -> drawCircle(p.color.copy(alpha = a), p.size, pos)
                    }
                }
                val fl = flash.floatValue
                if (fl > 0.01f) drawRect(Color.White.copy(alpha = fl))
            }
            Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Szczęśliwego Nowego Roku!", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center)
                Text("$year", fontSize = 64.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFFD60A))
            }
        }
        Text("Dotknij, aby zamknąć", fontSize = 16.sp, color = Color.White.copy(alpha = 0.6f), modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 28.dp))
    }
}

// =====================================================================
// Karta na Starcie: „Uwaga, ślisko” i odliczanie
// =====================================================================

@Composable
fun WinterStartCard() {
    val on by Winter.active.collectAsState()
    val iceOn by Store.iceWarn.collectAsState()
    val w by CarData.weather.collectAsState()
    var minute by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); minute++ } }
    @Suppress("UNUSED_EXPRESSION") minute
    val temp = remember(w, minute) { Winter.carTemp() }
    val ice = iceOn && temp != null && temp <= 4
    if (!on && !ice) return
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier.fillMaxWidth().snowCap(24.dp).clip(shape).surface(shape, C.Card, border = C.Border)
            .clickable { Winter.sleighNow.value++ }.padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (ice) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(Icons.Rounded.AcUnit, null, tint = Color(0xFF7CC8FF), modifier = Modifier.size(30.dp))
            Column {
                Text("Uwaga, ślisko!", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Text)
                Text("Przy aucie $temp °C – na drodze może być lód", fontSize = 13.sp, color = C.Muted)
            }
        }
        if (on) {
            val (label, value, unit) = remember(minute) { Winter.countdown() }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Icon(Icons.Rounded.Celebration, null, tint = Color(0xFFFFD27A), modifier = Modifier.size(30.dp))
                Column(Modifier.weight(1f)) {
                    Text(label, fontSize = 13.sp, color = C.Muted)
                    Text("$value $unit".trim(), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = C.Text)
                }
            }
        }
    }
}

// =====================================================================
// Ustawienia → Wygląd → Zima
// =====================================================================

@Composable
fun WinterChooser() {
    val mode by Store.winter.collectAsState()
    val on by Winter.active.collectAsState()
    val iceOn by Store.iceWarn.collectAsState()
    Text(
        "Zima" + if (on) " – teraz włączona" else "",
        fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = C.Text, modifier = Modifier.padding(top = 4.dp),
    )
    Text(
        "Zaśnieżona mapa i auto, czapy śniegu, lampki, sanie nad mapą, odliczanie. " +
            "Szron w rogach przy 0 °C i mrozie przy aucie (zetrzyj palcem). Petardy i fajerwerki w Nowy Rok – raz: o północy albo przy pierwszym otwarciu aplikacji po 1 stycznia",
        fontSize = 13.sp, color = C.Muted,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf("auto" to "Auto (1.12–6.01)", "on" to "Zawsze", "off" to "Wyłączona").forEach { (k, name) ->
            val sel = mode == k
            Text(
                name,
                fontSize = 14.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                color = if (sel) C.Accent else C.Text, textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                    .surface(RoundedCornerShape(16.dp), C.Raised, border = if (sel) C.Accent else null, borderWidth = if (sel) 2.dp else 1.dp)
                    .clickable { Store.setWinter(k); Winter.tick() }
                    .padding(vertical = 12.dp),
            )
        }
    }
    if (mode != "off") Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        (listOf("Pokaż petardy" to { Winter.showFireworks() }, "Pokaż szron" to { Frost.previewUntil.value = System.currentTimeMillis() + 30_000 }) +
            (if (on) listOf("Sanie nad mapą" to { Winter.sleighNow.value++ }) else emptyList())).forEach { (name, act) ->
            Text(
                name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = C.Text, textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                    .surface(RoundedCornerShape(16.dp), C.Raised).clickable { act() }.padding(vertical = 12.dp),
            )
        }
    }
    Row(
        Modifier.fillMaxWidth().clickable { Store.setIceWarn(!iceOn) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Ostrzeżenie „Uwaga, ślisko”", fontSize = 15.sp, color = C.Text)
            Text("Przy 4 °C i mniej przy aucie: karta na Starcie i powiadomienie, gdy ruszasz", fontSize = 13.sp, color = C.Muted)
        }
        Switch(iceOn, { Store.setIceWarn(it) })
    }
    val vibe by Store.fireworksVibe.collectAsState()
    Row(
        Modifier.fillMaxWidth().clickable { Store.setFireworksVibe(!vibe) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Wibracje przy wybuchach", fontSize = 15.sp, color = C.Text)
            Text("Telefon drży przy każdej petardzie i fajerwerku", fontSize = 13.sp, color = C.Muted)
        }
        Switch(vibe, { Store.setFireworksVibe(it) })
    }
    val snd by Store.fireworksSound.collectAsState()
    Row(
        Modifier.fillMaxWidth().clickable { Store.setFireworksSound(!snd) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Dźwięk petard i fajerwerków", fontSize = 15.sp, color = C.Text)
            Text("Huki w Nowy Rok – nie w czasie jazdy", fontSize = 13.sp, color = C.Muted)
        }
        Switch(snd, { Store.setFireworksSound(it) })
    }
}
