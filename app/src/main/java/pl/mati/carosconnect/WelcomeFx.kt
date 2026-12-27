package pl.mati.carosconnect

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.mati.caros.core.Model3D
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/*
 * Animacje przywitania. Zegar [rememberClock] czytany jest tylko przy rysowaniu / w graphicsLayer,
 * więc nic się nie przelicza co klatkę – działa też na słabym radiu. Animacje wyłączone = nieruchomy obraz.
 */

/** Sekundy animacji (przyspieszane przez [speed]). */
@Composable
internal fun rememberClock(start: Float = 0.6f, speed: () -> Float = { 1f }): FloatState {
    val t = remember { mutableFloatStateOf(start) }
    val anim = !LocalInspectionMode.current
    val sp by rememberUpdatedState(speed)
    if (anim) LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) withFrameNanos { now ->
            t.floatValue += ((now - last) / 1e9f).coerceAtMost(0.1f) * sp()
            last = now
        }
    }
    return t
}

/** Tło: powoli płynące światła w kolorze motywu. */
@Composable
internal fun Aurora(modifier: Modifier = Modifier) {
    val accent = C.Accent
    val t = rememberClock()
    val k = if (C.isLight) 0.26f else 0.20f
    fun shift(c: Color, d: Float): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.RGBToHSV((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt(), hsv)
        hsv[0] = (hsv[0] + d + 360f) % 360f
        return Color(android.graphics.Color.HSVToColor(hsv))
    }
    val cols = remember(accent) { listOf(accent, shift(accent, 34f), shift(accent, -38f)) }
    Box(modifier.fillMaxSize().clipToBounds()) {
        cols.forEachIndexed { i, c ->
            Box(
                Modifier.requiredSize(900.dp).graphicsLayer {
                    val a = t.floatValue * (0.16f + i * 0.05f) + i * 2.1f
                    translationX = (cos(a) * 150f + (i - 1) * 90f).dp.toPx()
                    translationY = (sin(a * 1.3f) * 300f + (if (i == 1) 220f else -200f)).dp.toPx()
                }.background(Brush.radialGradient(listOf(c.copy(alpha = k), Color.Transparent))),
            )
        }
    }
}

/** Przywitanie literka po literce, w kilku językach na zmianę. */
@Composable
internal fun Greeting(size: TextUnit) {
    val words = remember { listOf("Cześć", "Hello", "Hallo", "Ahoj", "Hola") }
    val anim = !LocalInspectionMode.current
    var i by remember { mutableStateOf(0) }
    // 0→1 wejście, 1→2 wyjście
    val p = remember { Animatable(if (anim) 0f else 1f) }
    if (anim) LaunchedEffect(Unit) {
        delay(350)
        while (true) {
            p.snapTo(0f)
            p.animateTo(1f, tween(1050, easing = androidx.compose.animation.core.LinearEasing))
            delay(1700)
            p.animateTo(2f, tween(420))
            i = (i + 1) % words.size
        }
    }
    Row {
        val w = words[i]
        w.forEachIndexed { k, ch ->
            Text(
                Lang.raw(ch.toString()).orEmpty(), color = C.Text, fontSize = size, fontWeight = FontWeight.Bold,
                modifier = Modifier.alignByBaseline().graphicsLayer {
                    val v = p.value
                    val e = ((v.coerceAtMost(1f) * (w.length + 2.2f) - k) / 2.2f).coerceIn(0f, 1f)
                    val s = 1f - (1f - e) * (1f - e) * (1f - e)
                    val out = (v - 1f).coerceIn(0f, 1f)
                    alpha = s * (1f - out)
                    translationY = ((1f - s) * 70f - out * 40f).dp.toPx()
                    rotationZ = (1f - s) * 12f
                    val z = 0.6f + 0.4f * s
                    scaleX = z; scaleY = z
                },
            )
        }
    }
}

/**
 * Nocna droga z autem użytkownika od tyłu. [go] 0→1: auto odjeżdża za horyzont.
 */
@Composable
internal fun RoadScene(modifier: Modifier = Modifier, go: () -> Float = { 0f }) {
    val accent = C.Accent
    val body by CarData.carBody.collectAsState()
    val paintRaw by CarData.carPaint.collectAsState()
    val paint = paintRaw ?: CarIcon.DEFAULT_COLOR
    val t = rememberClock(speed = { 1f + go() * 5f })
    val anim = !LocalInspectionMode.current
    fun model() = try { Model3D.carIcon(body, paint, 0.0, 13.0, 640, outline = true).asImageBitmap() } catch (_: Exception) { null }
    val car by produceState(remember { if (anim) null else model() }, body, paint) {
        value = withContext(Dispatchers.Default) { model() }
    }
    val road = if (C.isLight) Color(0xFFB9BEC6) else Color(0xFF15181D)
    val line = if (C.isLight) Color.White else Color(0xFFE9EDF2)
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        val hDp = maxHeight
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val y0 = h * HORIZON
            val cx = w / 2
            val time = t.floatValue
            // łuna nad horyzontem
            drawCircle(
                Brush.radialGradient(listOf(accent.copy(alpha = 0.42f), accent.copy(alpha = 0.10f), Color.Transparent), Offset(cx, y0), w * 0.9f),
                w * 0.9f, Offset(cx, y0),
            )
            fun at(x: Float, z: Float) = Offset(cx + x * w * WIDE / z, y0 + (h - y0) / z)
            val p = Path().apply {
                val a = at(-0.44f, 1f); val b = at(0.44f, 1f); val c = at(0.44f, 40f); val d = at(-0.44f, 40f)
                moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); lineTo(d.x, d.y); close()
            }
            drawPath(p, Brush.verticalGradient(listOf(road.copy(alpha = 0.25f), road), y0, h))
            // krawędzie jezdni
            for (x in floatArrayOf(-0.41f, 0.41f)) {
                val e = Path().apply {
                    val a = at(x - 0.006f, 1f); val b = at(x + 0.006f, 1f); val c = at(x, 40f)
                    moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); close()
                }
                drawPath(e, Brush.verticalGradient(listOf(Color.Transparent, accent), y0, h))
            }
            // przerywane pasy i słupki jadą w stronę patrzącego
            val f = (time * 2.2f) % 1.6f
            for (k in 0..16) {
                val z1 = 1f + k * 1.6f - f
                if (z1 < 0.75f) continue
                val z2 = z1 + 0.7f
                val al = (1f - z1 / 26f).coerceIn(0f, 1f)
                for (x in floatArrayOf(-0.145f, 0.145f)) {
                    val a = at(x - 0.0065f, z1); val b = at(x + 0.0065f, z1); val c = at(x + 0.0065f, z2); val d = at(x - 0.0065f, z2)
                    drawPath(Path().apply { moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); lineTo(d.x, d.y); close() }, line.copy(alpha = 0.85f * al))
                }
                for (x in floatArrayOf(-0.52f, 0.52f)) {
                    val g = at(x, z1)
                    val top = g.y - h * 0.24f / z1
                    drawLine(accent.copy(alpha = 0.45f * al), g, Offset(g.x, top), strokeWidth = (7f / z1).coerceAtLeast(1f))
                    drawCircle(accent.copy(alpha = 0.22f * al), 26f / z1, Offset(g.x, top))
                    drawCircle(Color.White.copy(alpha = 0.9f * al), 8f / z1, Offset(g.x, top))
                }
            }
            // światła auta na drodze
            val q = go()
            val z = CAR_Z + q * q * 24f
            val c0 = at(0f, z)
            val beam = Path().apply {
                val a = at(-0.10f, z + 0.25f); val b = at(0.10f, z + 0.25f); val c = at(0.30f, z + 5f); val d = at(-0.30f, z + 5f)
                moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); lineTo(d.x, d.y); close()
            }
            drawPath(beam, Brush.verticalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.10f)), at(0f, z + 5f).y, c0.y))
        }
        car?.let {
            Image(
                it, null,
                Modifier.align(Alignment.TopCenter).offset(y = hDp * (HORIZON + (1f - HORIZON) / CAR_Z) - 280.dp).requiredSize(560.dp).graphicsLayer {
                    val q = go()
                    val z = CAR_Z + q * q * 24f
                    val s = CAR_Z / z
                    scaleX = s; scaleY = s
                    // punkt kół przesuwa się do horyzontu razem z perspektywą
                    translationY = (size.height / 560f) * ((hDp.value * (1f - HORIZON)) * (1f / z - 1f / CAR_Z)) + sin(t.floatValue * 9f) * 1.2f * (1f - q)
                    translationX = sin(t.floatValue * 0.7f) * 10f * (1f - q)
                    alpha = (1f - (q - 0.85f) / 0.15f).coerceIn(0f, 1f)
                },
            )
        }
    }
}

private const val HORIZON = 0.46f
/** Droga szersza niż ekran telefonu. */
private const val WIDE = 2.6f
/** Odległość auta: 1 = dolna krawędź ekranu. */
private const val CAR_Z = 1.9f

/** Obracające się auto na podświetlonym talerzu; palcem można obrócić samemu. */
@Composable
internal fun Turntable(body: String?, paint: Int, modifier: Modifier = Modifier) {
    val accent = C.Accent
    val anim = !LocalInspectionMode.current
    val frames = remember(body, paint) { mutableStateListOf<ImageBitmap?>().apply {
        repeat(TURNS) { add(if (it == FIRST && !anim) Model3D.carIcon(body, paint, it * 360.0 / TURNS, 16.0, 400, outline = false).asImageBitmap() else null) }
    } }
    var ready by remember(body, paint) { mutableStateOf(false) }
    LaunchedEffect(body, paint) {
        val faces = withContext(Dispatchers.Default) { Model3D.car(body, paint) }
        suspend fun one(i: Int) {
            frames[i] = withContext(Dispatchers.Default) {
                try { Model3D.carIcon(body, paint, i * 360.0 / TURNS, 16.0, 400, faces, outline = false).asImageBitmap() } catch (_: Exception) { null }
            }
        }
        one(FIRST)
        if (anim) {
            for (k in 1 until TURNS) one((FIRST + k) % TURNS)
            ready = true
        }
    }
    var drag by remember { mutableFloatStateOf(0f) }
    val t = rememberClock(0f)
    val pop = remember(body) { Animatable(if (anim) 0.8f else 1f) }
    LaunchedEffect(body) { pop.animateTo(1f, spring(0.5f, Spring.StiffnessLow)) }
    // klatka zmienia się 5× na sekundę – tylko wtedy przerysowanie
    val n by remember(ready) {
        androidx.compose.runtime.derivedStateOf {
            if (!ready) FIRST else Math.floorMod(FIRST + floor(t.floatValue * 5f + drag).toInt(), TURNS)
        }
    }
    Box(
        modifier.fillMaxWidth().height(230.dp).clipToBounds()
            .pointerInput(Unit) { detectHorizontalDragGestures { c, d -> c.consume(); drag -= d / 22.dp.toPx() } },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2, size.height * 0.72f)
            val rx = size.width * 0.40f
            val ry = rx * 0.27f
            drawOval(Brush.radialGradient(listOf(accent.copy(alpha = 0.35f), Color.Transparent), c, rx), Offset(c.x - rx, c.y - ry), Size(rx * 2, ry * 2))
            drawOval(accent.copy(alpha = 0.55f), Offset(c.x - rx, c.y - ry), Size(rx * 2, ry * 2), style = Stroke(2.5.dp.toPx()))
            // światełko biegnące po krawędzi talerza
            val a = t.floatValue * 1.6f
            drawCircle(Color.White, 4.dp.toPx(), Offset(c.x + cos(a) * rx, c.y + sin(a) * ry))
            drawCircle(accent.copy(alpha = 0.4f), 10.dp.toPx(), Offset(c.x + cos(a) * rx, c.y + sin(a) * ry))
        }
        (frames[n] ?: frames[FIRST])?.let {
            Image(it, "Podgląd auta", Modifier.offset(y = 48.dp).requiredSize(370.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value })
        }
    }
}

private const val TURNS = 30
private const val FIRST = 11





internal fun ease(x: Float): Float { val v = x.coerceIn(0f, 1f); return v * v * (3 - 2 * v) }

/** Telefon i radio wymieniają kropki danych; połączone = zielone. */
@Composable
internal fun PhoneHero(paired: Boolean) {
    val accent = C.Accent
    val t = rememberClock()
    val col = if (paired) Color(0xFF34C77B) else accent
    val fill = C.Raised
    val frame = C.Text2
    Canvas(Modifier.size(360.dp, 220.dp)) {
        val u = size.height / 220f
        val bob = sin(t.floatValue * 1.4f) * 5 * u
        // telefon
        drawRoundRect(fill, Offset(16 * u, 30 * u + bob), Size(86 * u, 160 * u), CornerRadius(18 * u))
        drawRoundRect(frame, Offset(16 * u, 30 * u + bob), Size(86 * u, 160 * u), CornerRadius(18 * u), style = Stroke(5 * u))
        drawCircle(col, 15 * u, Offset(59 * u, 96 * u + bob))
        drawPath(Path().apply { moveTo(46 * u, 104 * u + bob); lineTo(59 * u, 130 * u + bob); lineTo(72 * u, 104 * u + bob); close() }, col)
        drawCircle(fill, 6 * u, Offset(59 * u, 96 * u + bob))
        // radio
        drawRoundRect(fill, Offset(214 * u, 62 * u - bob), Size(140 * u, 92 * u), CornerRadius(14 * u))
        drawRoundRect(frame, Offset(214 * u, 62 * u - bob), Size(140 * u, 92 * u), CornerRadius(14 * u), style = Stroke(5 * u))
        drawArc(col, 135f, 270f * (0.5f + 0.5f * sin(t.floatValue * 1.4f)).coerceIn(0.15f, 1f), false, Offset(258 * u, 80 * u - bob), Size(54 * u, 54 * u), style = Stroke(8 * u, cap = StrokeCap.Round))
        // dane w obie strony, po łuku
        for (i in 0..5) {
            val q = (t.floatValue * 0.45f + i / 6f) % 1f
            val back = i % 2 == 1
            val x = if (back) 208 - 100 * q else 108 + 100 * q
            val y = 108 + (if (back) 1 else -1) * 34 * sin(q * PI.toFloat())
            drawCircle(col.copy(alpha = sin(q * PI.toFloat())), 6 * u, Offset(x * u, y * u))
        }
    }
}


/** Trzy miniatury ekranu rozkładają się jak wachlarz; kolory z wybranego motywu. */
@Composable
internal fun LookHero() {
    val accent = C.Accent
    val anim = !LocalInspectionMode.current
    val t = rememberClock()
    val open = remember { Animatable(if (anim) 0f else 1f) }
    LaunchedEffect(Unit) { delay(250); open.animateTo(1f, spring(0.55f, Spring.StiffnessVeryLow)) }
    Box(Modifier.size(360.dp, 230.dp), contentAlignment = Alignment.Center) {
        for (i in intArrayOf(0, 2, 1)) {
            val shape = RoundedCornerShape(20.dp)
            val bg = when (i) { 0 -> Color(0xFFF2F4F7); 1 -> C.Card; else -> Color(0xFF2A1140) }
            val c = when (i) { 0 -> Color(0xFF2F80ED); 1 -> accent; else -> Color(0xFFFF4FA3) }
            Canvas(
                Modifier.size(210.dp, 132.dp).graphicsLayer {
                    val k = (i - 1) * open.value
                    rotationZ = k * 13f + sin(t.floatValue + i) * 1.2f
                    translationX = k * 74.dp.toPx()
                    translationY = (kotlin.math.abs(k) * 22f + sin(t.floatValue * 1.2f + i) * 4f).dp.toPx()
                }.clip(shape).background(bg).border(2.dp, c.copy(alpha = 0.6f), shape),
            ) { MiniScreen(c, t.floatValue + i) }
        }
    }
}

private fun DrawScope.MiniScreen(c: Color, t: Float) {
    val u = size.width / 210f
    drawRoundRect(c.copy(alpha = 0.18f), Offset(12 * u, 14 * u), Size(112 * u, 104 * u), CornerRadius(12 * u))
    val p = Path().apply { moveTo(26 * u, 104 * u); cubicTo(40 * u, 60 * u, 96 * u, 88 * u, 108 * u, 28 * u) }
    drawPath(p, c, style = Stroke(6 * u, cap = StrokeCap.Round))
    drawArc(c, 135f, 270f * (0.55f + 0.35f * sin(t * 1.3f)), false, Offset(138 * u, 20 * u), Size(52 * u, 52 * u), style = Stroke(8 * u, cap = StrokeCap.Round))
    drawRoundRect(c.copy(alpha = 0.45f), Offset(136 * u, 86 * u), Size(58 * u, 12 * u), CornerRadius(6 * u))
    drawRoundRect(c.copy(alpha = 0.25f), Offset(136 * u, 104 * u), Size(38 * u, 12 * u), CornerRadius(6 * u))
}

/** Koniec: zegar się domyka, wyskakuje ptaszek i lecą konfetti. */
@Composable
internal fun DoneHero(size: Dp) {
    val accent = C.Accent
    val anim = !LocalInspectionMode.current
    val arc = remember { Animatable(if (anim) 0f else 1f) }
    val pop = remember { Animatable(if (anim) 0f else 1f) }
    val fly = remember { Animatable(if (anim) 0f else 0.45f) }
    LaunchedEffect(Unit) {
        if (!anim) return@LaunchedEffect
        arc.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
        kotlinx.coroutines.coroutineScope {
            launch { pop.animateTo(1f, spring(0.4f, Spring.StiffnessMediumLow)) }
            launch { fly.animateTo(1f, tween(2200, easing = androidx.compose.animation.core.LinearOutSlowInEasing)) }
        }
    }
    val track = C.Raised
    val confetti = remember(accent) { listOf(accent, Color(0xFFFFC94D), Color(0xFFFF5F8F), Color(0xFF5BD0FF), Color(0xFF7BE07B)) }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2 - 14.dp.toPx()
            val st = Stroke(16.dp.toPx(), cap = StrokeCap.Round)
            val tl = Offset(center.x - r, center.y - r)
            drawArc(track, -90f, 360f, false, tl, Size(r * 2, r * 2), style = st)
            if (arc.value > 0.01f) drawArc(accent, -90f, 360f * arc.value, false, tl, Size(r * 2, r * 2), style = st)
            val q = fly.value
            if (q > 0f && q < 1f) for (i in 0 until 44) {
                val a = i * 2.399f
                val v = 0.75f + (i * 37 % 50) / 50f
                val d = r * (0.6f + 2.1f * q * v)
                val o = Offset(center.x + cos(a) * d, center.y + sin(a) * d * 0.8f + q * q * r * 1.1f)
                rotate(i * 40f + q * 700f, o) { drawRect(confetti[i % 5].copy(alpha = (1.2f - q).coerceIn(0f, 1f)), Offset(o.x - 5.dp.toPx(), o.y - 3.dp.toPx()), Size(10.dp.toPx(), 6.dp.toPx())) }
            }
        }
        Icon(Icons.Rounded.Check, null, tint = accent, modifier = Modifier.size(size * 0.5f).graphicsLayer { scaleX = pop.value; scaleY = pop.value; alpha = pop.value.coerceIn(0f, 1f) })
    }
}

/** Telefon skanuje kod z radia: ramka celownika i biegnąca linia. */
@Composable
internal fun ScanHero() {
    val accent = C.Accent
    val t = rememberClock()
    val fill = C.Raised
    val frame = C.Text2
    val card = C.Card
    Canvas(Modifier.size(300.dp, 260.dp)) {
        val u = size.width / 300f
        // radio z kodem
        drawRoundRect(card, Offset(20 * u, 14 * u), Size(260 * u, 150 * u), CornerRadius(20 * u))
        drawRoundRect(frame, Offset(20 * u, 14 * u), Size(260 * u, 150 * u), CornerRadius(20 * u), style = Stroke(5 * u))
        val q = 104 * u
        val o = Offset(98 * u, 37 * u)
        drawRoundRect(Color.White, o, Size(q, q), CornerRadius(10 * u))
        val c = q / 11.5f
        for (y in 0..8) for (x in 0..8) {
            val corner = (x < 3 && y < 3) || (x > 5 && y < 3) || (x < 3 && y > 5)
            val on = if (corner) !((x == 1 || x == 7) && (y == 1 || y == 7)) else (x * 7 + y * 13 + x * y) % 3 != 0
            if (on) drawRect(Color(0xFF111418), Offset(o.x + (x + 1.25f) * c, o.y + (y + 1.25f) * c), Size(c * 1.02f, c * 1.02f))
        }
        // telefon krąży nad kodem i celuje
        val dx = sin(t.floatValue * 0.9f) * 9 * u
        val dy = cos(t.floatValue * 1.2f) * 6 * u
        val p = Offset(94 * u + dx, 54 * u + dy)
        val ps = Size(112 * u, 200 * u)
        drawRoundRect(fill.copy(alpha = 0.18f), p, ps, CornerRadius(22 * u))
        drawRoundRect(frame, p, ps, CornerRadius(22 * u), style = Stroke(5 * u))
        val l = Rect(p.x + 14 * u, p.y + 14 * u, p.x + 98 * u, p.y + 98 * u)
        val k = 20 * u
        for ((x, y) in listOf(l.left to l.top, l.right to l.top, l.left to l.bottom, l.right to l.bottom)) {
            val sx = if (x == l.left) k else -k
            val sy = if (y == l.top) k else -k
            drawLine(accent, Offset(x, y), Offset(x + sx, y), 5 * u, StrokeCap.Round)
            drawLine(accent, Offset(x, y), Offset(x, y + sy), 5 * u, StrokeCap.Round)
        }
        val s = l.top + (l.bottom - l.top) * (0.5f + 0.5f * sin(t.floatValue * 2.4f))
        drawLine(accent, Offset(l.left + 4 * u, s), Offset(l.right - 4 * u, s), 4 * u, StrokeCap.Round)
        drawCircle(accent, 16 * u, Offset(p.x + ps.width / 2, p.y + 156 * u), style = Stroke(5 * u))
    }
}

/** Zgody: pierścień dopełnia się z każdą kolejną, w środku licznik albo ptaszek. */
@Composable
internal fun PermHero(done: Int, all: Int) {
    val accent = if (done >= all) C.Green else C.Accent
    val t = rememberClock()
    val f by animateFloatAsState(done / all.toFloat(), spring(0.6f, Spring.StiffnessLow), label = "perm")
    val track = C.Raised
    Box(Modifier.size(180.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2 - 18.dp.toPx()
            val tl = Offset(center.x - r, center.y - r)
            for (i in 0..1) {
                val q = (t.floatValue * 0.4f + i / 2f) % 1f
                drawCircle(accent.copy(alpha = 0.22f * (1f - q)), r + 18.dp.toPx() * q, style = Stroke(3.dp.toPx()))
            }
            drawCircle(track, r, style = Stroke(13.dp.toPx()))
            if (f > 0.01f) drawArc(accent, -90f, 360f * f, false, tl, Size(r * 2, r * 2), style = Stroke(13.dp.toPx(), cap = StrokeCap.Round))
        }
        AnimatedContent(done, transitionSpec = { (scaleIn(spring(0.45f, Spring.StiffnessMediumLow), 0.3f) + fadeIn()) togetherWith fadeOut(tween(90)) }, label = "n") { n ->
            if (n >= all) Icon(Icons.Rounded.Check, null, tint = accent, modifier = Modifier.size(84.dp))
            else Text("$n z $all", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = C.Text)
        }
    }
}

/** Pinezka spada na mapę w miejscu, gdzie stanęło auto. */
@Composable
internal fun ParkHero() {
    val accent = C.Accent
    val t = rememberClock(if (LocalInspectionMode.current) 1.6f else 0f)
    val road = C.Raised
    val bg = C.Card
    Canvas(Modifier.size(300.dp, 240.dp).clip(RoundedCornerShape(32.dp)).background(bg)) {
        val u = size.width / 300f
        for (i in -1..4) drawLine(road, Offset(-20 * u, (20 + i * 70) * u), Offset(320 * u, (60 + i * 70) * u), (if (i == 1) 20 else 10) * u)
        for (i in 0..3) drawLine(road, Offset((30 + i * 90) * u, -10 * u), Offset((i * 90) * u, 260 * u), 12 * u)
        val c = Offset(150 * u, 168 * u)
        val q = (t.floatValue % 3.2f) / 3.2f
        val fall = ease(q / 0.16f)
        val hop = if (q > 0.16f && q < 0.34f) sin((q - 0.16f) / 0.18f * PI.toFloat()) * 20 * u else 0f
        val y = c.y - (1f - fall) * 200 * u - hop
        if (q > 0.16f) for (i in 0..1) {
            val w = ((q - 0.16f) * 2.2f - i * 0.3f)
            if (w in 0f..1f) drawOval(accent.copy(alpha = 0.6f * (1f - w)), Offset(c.x - 90 * u * w, c.y - 34 * u * w), Size(180 * u * w, 68 * u * w), style = Stroke(4 * u))
        }
        drawOval(Color.Black.copy(alpha = 0.3f * fall), Offset(c.x - 22 * u, c.y - 7 * u), Size(44 * u, 14 * u))
        val h = y - 66 * u
        drawPath(Path().apply { moveTo(c.x - 34 * u, h + 14 * u); quadraticBezierTo(c.x - 22 * u, y - 24 * u, c.x, y); quadraticBezierTo(c.x + 22 * u, y - 24 * u, c.x + 34 * u, h + 14 * u); close() }, accent)
        drawCircle(accent, 38 * u, Offset(c.x, h))
        // litera P
        val s = Stroke(8 * u, cap = StrokeCap.Round)
        drawLine(Color.White, Offset(c.x - 9 * u, h - 18 * u), Offset(c.x - 9 * u, h + 19 * u), 8 * u, StrokeCap.Round)
        drawArc(Color.White, -90f, 180f, false, Offset(c.x - 9 * u, h - 18 * u), Size(22 * u, 22 * u), style = s)
        drawLine(Color.White, Offset(c.x - 9 * u, h - 18 * u), Offset(c.x + 2 * u, h - 18 * u), 8 * u, StrokeCap.Round)
        drawLine(Color.White, Offset(c.x - 9 * u, h + 4 * u), Offset(c.x + 2 * u, h + 4 * u), 8 * u, StrokeCap.Round)
    }
}

/** Strzałka szuka auta, kropki biegną po trasie pieszej. */
@Composable
internal fun WalkHero() {
    val accent = C.Accent
    val t = rememberClock()
    val bg = C.Card
    val road = C.Raised
    val txt = C.Text
    Canvas(Modifier.size(300.dp, 240.dp).clip(RoundedCornerShape(32.dp)).background(bg)) {
        val u = size.width / 300f
        drawCircle(road, 82 * u, Offset(110 * u, 130 * u), style = Stroke(12 * u))
        for (i in 0 until 24) {
            val a = i * PI.toFloat() / 12
            drawCircle(txt.copy(alpha = 0.45f), 2.4f * u, Offset(110 * u + cos(a) * 64 * u, 130 * u + sin(a) * 64 * u))
        }
        rotate(52f + sin(t.floatValue * 1.7f) * 20f * (0.6f + 0.4f * sin(t.floatValue * 0.6f)), Offset(110 * u, 130 * u)) {
            drawPath(Path().apply { moveTo(110 * u, 74 * u); lineTo(144 * u, 168 * u); lineTo(110 * u, 150 * u); lineTo(76 * u, 168 * u); close() }, accent)
        }
        for (i in 0..5) {
            val q = (t.floatValue * 0.35f + i / 6f) % 1f
            drawCircle(accent.copy(alpha = sin(q * PI.toFloat())), 5 * u, Offset((186 + 70 * q) * u, (92 - 34 * q + 12 * sin(q * 6f)) * u))
        }
        val p = 1f + 0.12f * sin(t.floatValue * 4f)
        drawCircle(accent.copy(alpha = 0.25f), 22 * u * p, Offset(262 * u, 50 * u))
        drawCircle(accent, 12 * u, Offset(262 * u, 50 * u))
        drawCircle(Color.White, 5 * u, Offset(262 * u, 50 * u))
    }
}

/** Dwa dymki, które rozmawiają: wybrany język jest z przodu. */
@Composable
internal fun LangHero() {
    val t = rememberClock()
    Box(Modifier.size(300.dp, 220.dp)) {
        Bubble("Cześć!", !Lang.en, true, Modifier.align(Alignment.TopStart).graphicsLayer { translationY = sin(t.floatValue * 1.5f) * 8.dp.toPx(); rotationZ = sin(t.floatValue * 1.1f) * 2f })
        Bubble("Hello!", Lang.en, false, Modifier.align(Alignment.BottomEnd).graphicsLayer { translationY = sin(t.floatValue * 1.5f + 2.4f) * 8.dp.toPx(); rotationZ = sin(t.floatValue * 1.1f + 2f) * 2f })
    }
}

@Composable
private fun Bubble(text: String, on: Boolean, left: Boolean, modifier: Modifier) {
    val accent = C.Accent
    val s by animateFloatAsState(if (on) 1f else 0.78f, spring(0.45f, Spring.StiffnessLow), label = "bubble")
    val shape = RoundedCornerShape(34.dp, 34.dp, if (left) 34.dp else 8.dp, if (left) 8.dp else 34.dp)
    Box(
        modifier.graphicsLayer { scaleX = s; scaleY = s }.clip(shape)
            .background(if (on) accent else C.Raised).padding(horizontal = 34.dp, vertical = 20.dp),
    ) { Text(Lang.raw(text)!!, fontSize = 42.sp, fontWeight = FontWeight.Bold, color = if (on) C.Bg else C.Text2) }
}
