package pl.mati.carosconnect

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.mati.caros.core.Abroad
import pl.mati.caros.core.Countries
import pl.mati.caros.core.Parkings
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val P_BLUE = Color(0xFF1F6FE0)
private val P_GREEN = Color(0xFF1E9E55)

// ---------- kraje na trasie ----------

/** Tablica kraju jak na granicy (Szwajcaria – biały krzyż). */
@Composable
private fun CountrySign(c: Abroad.Country, size: Dp) {
    val swiss = c.iso == "CH"
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.2f)).background(if (swiss) Color(0xFFDA1F26) else Color(0xFF1B3F9C)), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = this.size.width
            if (swiss) {
                drawRect(Color.White, Offset(w * 0.41f, w * 0.2f), Size(w * 0.18f, w * 0.6f))
                drawRect(Color.White, Offset(w * 0.2f, w * 0.41f), Size(w * 0.6f, w * 0.18f))
            } else for (i in 0 until 12) {
                val a = Math.toRadians(i * 30.0 - 90)
                val p = Path()
                for (k in 0 until 10) {
                    val r = w * (if (k % 2 == 0) 0.062f else 0.025f)
                    val b = Math.toRadians(k * 36.0 - 90)
                    val x = w / 2 + (cos(a) * w * 0.385 + cos(b) * r).toFloat()
                    val y = w / 2 + (sin(a) * w * 0.385 + sin(b) * r).toFloat()
                    if (k == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                p.close()
                drawPath(p, Color(0xFFFFCC00))
            }
        }
        if (!swiss) Text(Lang.raw(c.sign)!!, fontSize = (size.value * (if (c.sign.length >= 3) 0.2f else if (c.sign.length == 2) 0.27f else 0.34f)).sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
    }
}

/** Znak limitu z podpisem; 0 – bez limitu. */
@Composable
private fun LimitMini(v: Int, label: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (v == 0) Canvas(Modifier.size(46.dp)) {
            val w = size.width
            drawCircle(Color.White)
            drawCircle(Color(0xFF9AA0A8), radius = w * 0.485f, style = Stroke(w * 0.03f))
            for (i in -2..2) {
                val o = i * w * 0.075f
                drawLine(Color(0xFF15181C), Offset(w * 0.24f + o, w * 0.76f + o), Offset(w * 0.76f + o, w * 0.24f + o), w * 0.032f)
            }
        } else Box(Modifier.size(46.dp).clip(CircleShape).background(Color.White).border(5.5.dp, Color(0xFFE0262B), CircleShape), contentAlignment = Alignment.Center) {
            Text("$v", color = Color(0xFF111111), fontWeight = FontWeight.Bold, fontSize = if (v >= 100) 15.sp else 18.sp)
        }
        Text(label, fontSize = 11.sp, color = C.Muted, maxLines = 1)
    }
}

@Composable
private fun InfoLine(icon: ImageVector, tint: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        Text(text, fontSize = 13.sp, color = C.Text2, modifier = Modifier.weight(1f))
    }
}

/** Karta „Za granicą” pod trasą: kraje po drodze, winiety i strefy ekologiczne. */
@Composable
fun BorderCard(info: BorderInfo.Info) {
    val green by BorderInfo.green.collectAsState()
    val zones = info.zones.filter { !(green && it.zone.iso == "DE") }.distinctBy { it.zone.id }
    if (info.stops.isEmpty() && zones.isEmpty()) return
    val ctx = LocalContext.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).surface(RoundedCornerShape(20.dp), C.Card, border = C.Border).padding(vertical = 14.dp).animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Public, null, tint = C.Accent, modifier = Modifier.size(20.dp))
            Text("Za granicą", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Text)
        }
        info.stops.forEach { CountryRow(it) }
        if (zones.isNotEmpty()) Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val iso = zones[0].zone.iso
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Eco, null, tint = C.Green, modifier = Modifier.size(28.dp)) }
                Column(Modifier.weight(1f)) {
                    Text("Strefa ekologiczna: " + zones.take(3).joinToString(", ") { it.zone.place }, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
                    Abroad.country(ctx, iso)?.zone?.let { Text(it.get(Lang.en), fontSize = 13.sp, color = C.Muted) }
                }
            }
            if (iso == "DE") SmallChip("Mam zieloną plakietkę") { BorderInfo.setGreen(ctx, true) }
        }
    }
}

@Composable
private fun SmallChip(text: String, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(14.dp)).background(C.Accent.copy(alpha = 0.16f)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = C.Accent, maxLines = 1) }
}

@Composable
internal fun CountryRow(s: BorderInfo.Stop, startOpen: Boolean = false) {
    val ctx = LocalContext.current
    val vs by BorderInfo.vignettes.collectAsState()
    var open by remember { mutableStateOf(startOpen) }
    val c = s.country
    val t = Abroad.vigText(c, s.need, vs[c.iso])
    Column(Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CountrySign(c, 42.dp)
            Column(Modifier.weight(1f)) {
                Text("${Countries.name(c.iso)} · ${s.km.roundToInt().coerceAtLeast(1)} km", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(t.text, fontSize = 13.sp, color = if (t.ok) C.Green else if (t.missing) C.Orange else C.Muted)
            }
            Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if (open) "Zwiń" else "Rozwiń", tint = C.Muted, modifier = Modifier.size(24.dp))
        }
        if (!open) return@Column
        val l = c.limits()
        Row(Modifier.fillMaxWidth()) {
            l.urban?.let { LimitMini(it, "miasto", Modifier.weight(1f)) }
            l.rural?.let { LimitMini(it, "poza miastem", Modifier.weight(1f)) }
            l.express?.let { LimitMini(it, "ekspresowa", Modifier.weight(1f)) }
            l.motorway?.let { LimitMini(it, "autostrada", Modifier.weight(1f)) }
        }
        c.rainMotorway?.let { InfoLine(Icons.Rounded.WaterDrop, Color(0xFF5AB4FF), "W deszczu: ekspresowa ${c.rainExpress}, autostrada $it") }
        c.toll?.let { InfoLine(Icons.Rounded.Payments, C.Muted, it.get(Lang.en)) }
        c.vignette?.let { v ->
            if (t.missing || !t.ok) {
                SecondaryButton("Kup na ${v.shop}", Icons.Rounded.OpenInNew, Modifier.fillMaxWidth(), h = 48.dp) {
                    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(v.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
                }
                Text("To oficjalna strona. Pośrednicy doliczają prowizję.", fontSize = 12.sp, color = C.Muted)
                Text("Mam winietę, ważna od dziś:", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = C.Text2)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Abroad.validity(v).forEach { o -> SmallChip(Abroad.validLabel(o)) { BorderInfo.set(ctx, c.iso, o.until) } }
                }
            } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.CheckCircle, null, tint = C.Green, modifier = Modifier.size(20.dp))
                Text("CAR OS w aucie też o niej wie i przypomni przed końcem", fontSize = 13.sp, color = C.Text2, modifier = Modifier.weight(1f))
                SmallChip("Usuń") { BorderInfo.set(ctx, c.iso, null) }
            }
        }
    }
}

// ---------- parkingi przy celu ----------

/** Stan listy parkingów w planowaniu trasy. */
class ParkList(val target: CarData.Place, val loading: Boolean, val spots: List<Parkings.Spot>, val error: Boolean)

@Composable
fun ParkingsSection(
    l: ParkList, selected: String?, chosen: Boolean,
    onSelect: (String) -> Unit, onGo: (Parkings.Spot) -> Unit, onDirect: () -> Unit, onRetry: () -> Unit, onClose: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).surface(RoundedCornerShape(20.dp), C.Card, border = C.Border).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Parkingi przy celu", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Text)
                Text("Auto jedzie na parking, a dalej telefon prowadzi pieszo", fontSize = 12.sp, color = C.Muted)
            }
            Icon(Icons.Rounded.Close, "Zamknij", tint = C.Muted, modifier = Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClose).padding(8.dp))
        }
        when {
            l.loading -> Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(color = C.Accent, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                Text("Szukam parkingów…", fontSize = 15.sp, color = C.Muted)
            }
            l.error -> {
                Text("Nie udało się pobrać parkingów. Sprawdź internet.", fontSize = 14.sp, color = C.Orange)
                SecondaryButton("Ponów", Icons.Rounded.Refresh, Modifier.fillMaxWidth(), h = 46.dp, onClick = onRetry)
            }
            l.spots.isEmpty() -> Text("Na mapie nie ma parkingów do 2 km od celu", fontSize = 14.sp, color = C.Text2)
            else -> {
                l.spots.take(8).forEachIndexed { i, s -> SpotRow(i + 1, s, s.id == selected, { onSelect(s.id) }) { onGo(s) } }
                Text("Dane z OpenStreetMap. Nie widać, ile miejsc jest teraz wolnych.", fontSize = 12.sp, color = C.Muted)
            }
        }
        if (chosen) SecondaryButton("Jedź prosto do celu", Icons.Rounded.Flag, Modifier.fillMaxWidth(), h = 48.dp, onClick = onDirect)
    }
}

@Composable
private fun SpotRow(n: Int, s: Parkings.Spot, sel: Boolean, onSelect: () -> Unit, onGo: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(if (sel) C.Accent.copy(alpha = 0.14f) else C.Raised).border(1.5.dp, if (sel) C.Accent else Color.Transparent, shape)
            .clickable(onClick = onSelect).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(if (s.fee == false && !s.customers) P_GREEN else P_BLUE), contentAlignment = Alignment.Center) {
            Text("$n", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
        Column(Modifier.weight(1f)) {
            Text(s.name.ifBlank { Parkings.kindName(s) }, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${s.walkMin} min pieszo · ${Parkings.feeText(s, Lang.en)}", fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = when (s.fee) { false -> C.Green; true -> C.Orange; null -> C.Text2 },
            )
            val d = Parkings.details(s)
            if (d.isNotBlank()) Text(d, fontSize = 12.sp, color = C.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.clip(RoundedCornerShape(14.dp)).background(C.Accent).clickable(onClick = onGo).padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text("Wybierz", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.Bg)
        }
    }
}
