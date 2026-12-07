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

/**
 * Zima w telefonie – to samo co w radiu: śnieg w całej aplikacji (w jeździe leci jak na szybę), zaśnieżona
 * mapa i auto, czapy śniegu, szron do starcia palcem, lampki, sanie nad mapą, odliczanie, fajerwerki o północy
 * w Sylwestra i „Uwaga, ślisko”. Auto = 1 grudnia – 6 stycznia.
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

    /** Co minutę: stan eventu i fajerwerki w pierwszych 2 minutach roku. */
    fun tick() {
        val c = Calendar.getInstance()
        active.value = when (Store.winter.value) {
            "on" -> true
            "off" -> false
            else -> inSeason(c)
        }
        if (active.value && c.get(Calendar.MONTH) == Calendar.JANUARY && c.get(Calendar.DAY_OF_MONTH) == 1 &&
            c.get(Calendar.HOUR_OF_DAY) == 0 && c.get(Calendar.MINUTE) < 2
        ) {
            val end = (c.clone() as Calendar).apply { set(Calendar.MINUTE, 2); set(Calendar.SECOND, 0) }
            if (fireworksUntil.value < end.timeInMillis) fireworksUntil.value = end.timeInMillis
        }
    }

    fun showFireworks(seconds: Int = 25) {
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
        while (true) { Winter.tick(); delay(60_000) }
    }
    val on by Winter.active.collectAsState()
    if (!on) return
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
        for (p in flakes) {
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
            if (!Winter.active.value) continue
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

@Composable
fun FrostOverlay() {
    val on by Winter.active.collectAsState()
    if (!on) return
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
    Frost.radiusPx = sizePx.toFloat()
    val wipeR = 30 * density
    Canvas(
        Modifier.fillMaxSize()
            .onSizeChanged { Frost.area = it }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
    ) {
        val now = clock
        val w = size.width
        val h = size.height
        drawImage(img)
        withTransform({ scale(-1f, 1f, pivot = Offset(w / 2, h / 2)) }) { drawImage(img) }
        withTransform({ scale(1f, -1f, pivot = Offset(w / 2, h / 2)) }) { drawImage(img) }
        withTransform({ scale(-1f, -1f, pivot = Offset(w / 2, h / 2)) }) { drawImage(img) }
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
    if (!on) return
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
                val col = BULBS[idx % BULBS.size]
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
    return (-0.25f * w + t * 1.5f * w) to (h * 0.2f - sin(t * PI.toFloat()) * h * 0.08f + sin(t * 30f) * 3f)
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
// Fajerwerki
// =====================================================================

private class Particle(var x: Float, var y: Float, var vx: Float, var vy: Float, var life: Float, val color: Color, val rocket: Boolean, val maxLife: Float)

private val FW_COLORS = listOf(Color(0xFFFF453A), Color(0xFFFFD60A), Color(0xFF32D74B), Color(0xFF64D2FF), Color(0xFFBF5AF2), Color(0xFFFF9F0A), Color.White)

@Composable
fun FireworksOverlay() {
    val until by Winter.fireworksUntil.collectAsState()
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(until) {
        while (System.currentTimeMillis() < until) { nowMs = System.currentTimeMillis(); delay(500) }
        nowMs = System.currentTimeMillis()
    }
    AnimatedVisibility(until > nowMs, enter = fadeIn(), exit = fadeOut()) {
        val parts = remember { ArrayList<Particle>() }
        val tick = remember { mutableIntStateOf(0) }
        var area by remember { mutableStateOf(IntSize.Zero) }
        val year = Calendar.getInstance().let { if (it.get(Calendar.MONTH) == Calendar.DECEMBER) it.get(Calendar.YEAR) + 1 else it.get(Calendar.YEAR) }
        LaunchedEffect(area) {
            if (area == IntSize.Zero) return@LaunchedEffect
            val rnd = Random(System.nanoTime())
            val w = area.width.toFloat()
            val h = area.height.toFloat()
            var nextRocket = 0f
            while (true) {
                val dt = 0.033f
                nextRocket -= dt
                if (nextRocket <= 0f) {
                    nextRocket = 0.35f + rnd.nextFloat() * 0.6f
                    parts += Particle(w * (0.12f + rnd.nextFloat() * 0.76f), h + 10f, (rnd.nextFloat() - 0.5f) * 60f, -(h * (0.75f + rnd.nextFloat() * 0.3f)), 1f, FW_COLORS[rnd.nextInt(FW_COLORS.size)], true, 1f)
                }
                val born = ArrayList<Particle>()
                for (p in parts) {
                    p.vy += (if (p.rocket) h * 0.55f else 90f) * dt
                    if (!p.rocket) { p.vx *= 0.985f; p.vy *= 0.985f }
                    p.x += p.vx * dt
                    p.y += p.vy * dt
                    p.life -= dt / p.maxLife
                    if (p.rocket && p.vy >= -h * 0.05f) {
                        p.life = 0f
                        val n = 50 + rnd.nextInt(30)
                        val speed = (w * 0.25f) * (0.8f + rnd.nextFloat() * 0.5f)
                        val col2 = FW_COLORS[rnd.nextInt(FW_COLORS.size)]
                        repeat(n) { k ->
                            val a = (k.toFloat() / n) * 2 * PI.toFloat() + rnd.nextFloat() * 0.1f
                            val s = speed * (0.6f + rnd.nextFloat() * 0.4f)
                            born += Particle(p.x, p.y, cos(a) * s, sin(a) * s, 1f, if (k % 3 == 0) col2 else p.color, false, 1.4f + rnd.nextFloat() * 0.8f)
                        }
                    }
                }
                parts.removeAll { it.life <= 0f }
                parts += born
                tick.intValue++
                delay(33)
            }
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).onSizeChanged { area = it }) {
            Canvas(Modifier.fillMaxSize()) {
                @Suppress("UNUSED_EXPRESSION") tick.intValue
                for (p in parts) {
                    val a = p.life.coerceIn(0f, 1f)
                    if (p.rocket) {
                        drawLine(Color(0xFFFFE2A0).copy(alpha = 0.9f), Offset(p.x, p.y), Offset(p.x - p.vx * 0.03f, p.y - p.vy * 0.03f), 3f * density, StrokeCap.Round)
                    } else {
                        drawLine(p.color.copy(alpha = a * 0.5f), Offset(p.x, p.y), Offset(p.x - p.vx * 0.05f, p.y - p.vy * 0.05f), 2f * density, StrokeCap.Round)
                        drawCircle(p.color.copy(alpha = a), 2.2f * density, Offset(p.x, p.y))
                    }
                }
            }
            Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Szczęśliwego Nowego Roku!", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center)
                Text("$year", fontSize = 64.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFFD60A))
            }
        }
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
        "Śnieg w całej aplikacji (w jeździe leci jak na szybę), zaśnieżona mapa i auto, czapy śniegu, szron w rogach (zetrzyj palcem), lampki, sanie nad mapą, odliczanie i fajerwerki o północy w Sylwestra",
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
    if (on) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf("Pokaż fajerwerki" to { Winter.showFireworks() }, "Puść sanie nad mapą" to { Winter.sleighNow.value++ }).forEach { (name, act) ->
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
}
