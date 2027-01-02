package pl.mati.carosconnect

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Zgody „Ułatwienia dostępu”: od razu z podświetloną pozycją CAR OS Connect, gdy telefon to potrafi. */
private fun openAccess(ctx: Context) {
    val key = HotspotService.component(ctx).flattenToString()
    val i = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        .putExtra(":settings:fragment_args_key", key)
        .putExtra(":settings:show_fragment_args", Bundle().apply { putString(":settings:fragment_args_key", key) })
    try { ctx.startActivity(i) } catch (_: Exception) {}
}

private fun openAppInfo(ctx: Context) {
    try { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
}

/** Ustawienia → Hotspot dla radia. [preview] – stan zgody na zrzutach ekranu. */
@Composable
fun HotspotPage(preview: Boolean? = null) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { Hotspot.init(ctx) }
    val on by Hotspot.enabled.collectAsState()
    val low by Hotspot.lowBattery.collectAsState()
    val skip by Hotspot.skip.collectAsState()
    val busy by Hotspot.busy.collectAsState()
    val last by Hotspot.last.collectAsState()
    val cars by Garage.cars.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1_000); tick++ } }
    val allowed = preview ?: remember(tick) { HotspotService.allowed(ctx) }
    val running = preview ?: remember(tick) { HotspotService.instance != null }
    var details by remember { mutableStateOf(false) }

    ToggleRow("Hotspot włącza się sam", "Gdy telefon połączy się z radiem. Wyłączy się 2 minuty po wyjściu z auta", on) {
        if (it && !(allowed && Hotspot.agreed)) Hotspot.ask.value = true else Hotspot.setEnabled(ctx, it)
    }

    if (on && !allowed) {
        GuardFix("Włącz „Ułatwienia dostępu”", "Bez tej zgody hotspot się nie włączy. Dotknij, znajdź CAR OS Connect i włącz") { Hotspot.ask.value = true }
        if (Build.VERSION.SDK_INT >= 33 && !BuildConfig.PLAY) SettingItem(Icons.Rounded.LockOpen, "Przełącznik jest szary?", "Dotknij, potem ⋮ w rogu i „Zezwól na ustawienia z ograniczeniami”") { openAppInfo(ctx) }
    } else if (on && !running) {
        GuardFix("Telefon nie uruchomił zgody", "Wyłącz CAR OS Connect w „Ułatwieniach dostępu” i włącz jeszcze raz") { openAccess(ctx) }
    }

    if (on && allowed && running) Card {
        Text("Sprawdź, czy działa", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
        val l = last
        when {
            busy -> Text("Sprawdzam, nie dotykaj ekranu…", fontSize = 14.sp, color = C.Accent)
            l == null -> Text("Hotspot włączy się na chwilę i wyłączy. Kafelek Hotspot musi być w górnym panelu telefonu.", fontSize = 13.sp, color = C.Muted)
            else -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(if (l.ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline, null, tint = if (l.ok) C.Green else C.Orange, modifier = Modifier.size(22.dp))
                    Text(l.text, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = if (l.ok) C.Green else C.Orange, modifier = Modifier.weight(1f))
                }
                if (!l.ok && l.text == Hotspot.reason(Hotspot.Out.TILE)) Text("Rozwiń górny panel, wejdź w edycję kafelków i dodaj „Hotspot”.", fontSize = 13.sp, color = C.Muted)
                if (!l.ok && l.text == Hotspot.reason(Hotspot.Out.LOCK)) Text("Hotspot włączy się, gdy odblokujesz telefon. Żeby działał bez tego, pozwól w ustawieniach telefonu otwierać górny panel na ekranie blokady.", fontSize = 13.sp, color = C.Muted)
                Text(if (details) "Ukryj szczegóły" else "Szczegóły próby", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = C.Accent, modifier = Modifier.clickable { details = !details }.padding(vertical = 4.dp))
                if (details) {
                    Text(Lang.raw(l.trace).orEmpty(), fontSize = 11.sp, color = C.Text2)
                    SecondaryButton("Kopiuj dla pomocy", Icons.Rounded.ContentCopy, Modifier.fillMaxWidth(), h = 46.dp) {
                        ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("hotspot", l.text + "\n" + l.trace))
                        LangToast.makeText(ctx, "Skopiowano", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        if (!busy) Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
            SecondaryButton("Sprawdź teraz", Icons.Rounded.PlayArrow, Modifier.fillMaxWidth()) { HotspotService.instance?.test(false) }
            SecondaryButton("Sprawdź na zablokowanym", Icons.Rounded.Lock, Modifier.fillMaxWidth()) { HotspotService.instance?.test(true) }
        }
    }

    ToggleRow("Nie przy słabej baterii", "Poniżej ${Hotspot.MIN_BATTERY}% hotspot poczeka, aż podłączysz ładowarkę", low) { Hotspot.setLowBattery(it) }

    if (cars.size > 1) {
        Label("W których autach")
        cars.forEach { c -> ToggleRow(Lang.raw(Garage.label(ctx, c.id)).orEmpty(), if (c.id in skip) "Hotspot się nie włączy" else "Hotspot włączy się sam", c.id !in skip) { Hotspot.setCar(c.id, it) } }
    }

    SettingItem(Icons.Rounded.Wifi, "Nazwa i hasło hotspotu", "W radiu połącz się z tą siecią raz, potem połączy się samo") { if (!Hotspot.openSettings(ctx)) LangToast.makeText(ctx, "Otwórz ustawienia hotspotu w telefonie", Toast.LENGTH_LONG).show() }
}

/**
 * Opis zgody „Ułatwienia dostępu” przed przejściem do ustawień systemu: co aplikacja czyta, po co i że nic nie wysyła.
 * Google Play wymaga osobnego okna z wyraźnym „Zgadzam się” (wzór jak [LocationNoticeDialog]).
 */
@Composable
fun HotspotNoticeDialog() {
    val ctx = LocalContext.current
    val show by Hotspot.ask.collectAsState()
    if (!show) return
    AlertDialog(
        onDismissRequest = { Hotspot.ask.value = false },
        containerColor = C.DialogBg, modifier = Modifier.glassDialog(),
        title = { Text("Hotspot i „Ułatwienia dostępu”", color = C.Text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("CAR OS Connect używa usługi „Ułatwienia dostępu”, żeby włączyć hotspot, gdy telefon połączy się z radiem w aucie, i wyłączyć go, gdy wysiądziesz. Android nie pozwala zrobić tego inaczej.", color = C.Muted)
                Text("Aplikacja otwiera wtedy górny panel albo ekran hotspotu w ustawieniach, czyta nazwy i stan kafelków i naciska Hotspot. Gdy telefon jest zablokowany, na chwilę zapala ekran.", color = C.Muted)
                Text("Nazwy kafelków z ostatniej próby zostają tylko w telefonie. Nic nie jest wysyłane ani udostępniane. Zgodę wyłączysz w każdej chwili w ustawieniach telefonu.", color = C.Muted)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                Hotspot.ask.value = false
                Hotspot.agree(ctx)
                SettingsNav.page.value = "hotspot"; OpenTab.value = 3
                if (!HotspotService.allowed(ctx)) openAccess(ctx)
            }) { Text("Zgadzam się") }
        },
        dismissButton = { TextButton(onClick = { Hotspot.ask.value = false }) { Text("Nie teraz") } },
    )
}

/** Start: propozycja hotspotu dla kogoś, kto połączył już telefon z radiem. */
@Composable
fun HotspotCard(modifier: Modifier = Modifier) {
    val on by Hotspot.enabled.collectAsState()
    val off by Hotspot.cardOff.collectAsState()
    val pairing by Store.pairing.collectAsState()
    if (on || off || pairing == null) return
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).surface(RoundedCornerShape(16.dp), C.Card).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.WifiTethering, null, tint = C.Accent, modifier = Modifier.size(26.dp))
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text("Internet dla radia", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
            Text("Hotspot może włączać się sam, gdy wsiadasz do auta", fontSize = 12.sp, color = C.Text2)
        }
        Text(
            "Ustaw", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = C.Bg,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(C.Accent).clickable { Hotspot.ask.value = true }.padding(horizontal = 14.dp, vertical = 8.dp),
        )
        Icon(
            Icons.Rounded.Close, "Ukryj", tint = C.Muted,
            modifier = Modifier.padding(start = 4.dp).size(32.dp).clip(RoundedCornerShape(8.dp)).clickable { Hotspot.hideCard() }.padding(6.dp),
        )
    }
}
