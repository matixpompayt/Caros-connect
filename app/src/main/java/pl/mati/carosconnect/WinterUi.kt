package pl.mati.carosconnect

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Zima w telefonie: śnieg na Starcie, zaśnieżona mapa i auto. Auto = 1 grudnia – 6 stycznia. */
object Winter {
    val active = MutableStateFlow(false)
    /** Otwarty jest ekran Start (tam pada śnieg). */
    val onStart = MutableStateFlow(true)

    fun inSeason(c: Calendar = Calendar.getInstance()): Boolean {
        val m = c.get(Calendar.MONTH)
        return m == Calendar.DECEMBER || (m == Calendar.JANUARY && c.get(Calendar.DAY_OF_MONTH) <= 6)
    }

    fun tick() {
        active.value = when (Store.winter.value) {
            "on" -> true
            "off" -> false
            else -> inSeason()
        }
    }
}

private class Flake {
    var x = 0.0; var y = 0.0; var z = 1.0
    var phase = 0.0; var size = 1f
}

/** Padający śnieg nad ekranem Start (nie przechwytuje dotyku), ok. 30 klatek/s. */
@Composable
fun WinterSnow() {
    val mode by Store.winter.collectAsState()
    LaunchedEffect(mode) {
        while (true) { Winter.tick(); delay(60_000) }
    }
    val on by Winter.active.collectAsState()
    val start by Winter.onStart.collectAsState()
    if (!on || !start) return
    val flakes = remember { Array(70) { Flake() } }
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
        fun spawn(p: Flake, top: Boolean) {
            p.z = 0.25 + rnd.nextDouble() * 0.75
            p.x = (rnd.nextDouble() * 2 - 1) * 1.15 * p.z
            p.y = (if (top) -cy - 12 * dp else rnd.nextDouble() * h - cy) / f * p.z
            p.phase = rnd.nextDouble() * 2 * PI
            p.size = 0.6f + rnd.nextFloat() * 1.2f
        }
        flakes.forEach { spawn(it, false) }
        var last = System.nanoTime()
        var t = 0.0
        while (true) {
            val now = System.nanoTime()
            val dt = ((now - last) / 1e9).coerceIn(0.0, 0.1)
            last = now
            t += dt
            val wind = 0.02 + sin(t * 0.3) * 0.02
            for (p in flakes) {
                p.x += (wind + sin(p.phase + t * 1.3) * 0.015) * dt
                p.y += 0.07 * dt
                val sy = cy + p.y / p.z * f
                val sx = w / 2 + p.x / p.z * f
                if (sy > h + 20 * dp || sx < -40 * dp || sx > w + 40 * dp) spawn(p, true)
            }
            tick.intValue++
            delay(33)
        }
    }
    Canvas(Modifier.fillMaxSize().onSizeChanged { area = it }) {
        @Suppress("UNUSED_EXPRESSION") tick.intValue
        val w = size.width
        val f = w * 0.5f
        val cy = size.height * 0.4f
        for (p in flakes) {
            val z = p.z.toFloat()
            val c = Offset(w / 2 + (p.x / p.z).toFloat() * f, cy + (p.y / p.z).toFloat() * f)
            val r = ((0.8f + p.size) * dp / z).coerceAtMost(7f * dp)
            val a = (0.35f + 0.6f * (1f - z)).coerceIn(0.3f, 0.95f)
            if (light) drawCircle(Color(0x30223344), r + 0.9f * dp, c)
            if (r > 3f * dp) drawCircle(Color.White.copy(alpha = a * 0.25f), r * 1.8f, c)
            drawCircle(Color.White.copy(alpha = a), r, c)
        }
    }
}

/** Ustawienia → Wygląd → Zima. */
@Composable
fun WinterChooser() {
    val mode by Store.winter.collectAsState()
    val on by Winter.active.collectAsState()
    Text(
        "Zima" + if (on) " – teraz włączona" else "",
        fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = C.Text, modifier = Modifier.padding(top = 4.dp),
    )
    Text("Śnieg na Starcie, zaśnieżona mapa i auto ze śniegiem na dachu", fontSize = 13.sp, color = C.Muted)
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
}
