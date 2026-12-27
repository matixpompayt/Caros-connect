package pl.mati.carosconnect

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.flow.MutableStateFlow

const val PRIVACY_URL = "https://matixpompayt.github.io/Car-lanchuer/privacy/"

/** Informacja o lokalizacji w tle, pokazywana przed zgodą systemową (wymagana w Google Play). */
object LocationNotice {
    /** Co zrobić po „Dalej”; null = nic nie pokazujemy. */
    val next = MutableStateFlow<(() -> Unit)?>(null)
    fun ask(run: () -> Unit) { next.value = run }
}

@Composable
fun LocationNoticeDialog() {
    val run by LocationNotice.next.collectAsState()
    val go = run ?: return
    AlertDialog(
        onDismissRequest = { LocationNotice.next.value = null },
        title = { Text("Lokalizacja w tle", color = C.Text) },
        text = {
            Text(
                "CAR OS Connect zbiera dane o lokalizacji, żeby zapisać, gdzie stoi auto, i śledzić jazdę, także gdy aplikacja jest zamknięta albo nieużywana. " +
                    "Współrzędne trafiają do usług map, adresów i pogody tylko wtedy, gdy są potrzebne. Zgodę możesz cofnąć w ustawieniach systemu.",
                color = C.Muted,
            )
        },
        containerColor = C.DialogBg,
        confirmButton = { TextButton(onClick = { LocationNotice.next.value = null; go() }) { Text("Dalej") } },
        dismissButton = { TextButton(onClick = { LocationNotice.next.value = null }) { Text("Nie teraz") } },
    )
}

/** Wyłączenie oszczędzania baterii. Wersja z Play może tylko otworzyć listę w ustawieniach systemu. */
@SuppressLint("BatteryLife")
fun openBatterySettings(ctx: Context) {
    if (!BuildConfig.PLAY) try {
        ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.packageName)))
        return
    } catch (_: Exception) {}
    try { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } catch (_: Exception) {}
}

/** Czy przypomnienia przyjdą co do minuty (Android 12+ wymaga zgody w ustawieniach). */
fun exactAlarmsOk(ctx: Context): Boolean =
    Build.VERSION.SDK_INT < 31 || ctx.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() ?: true

fun openExactAlarms(ctx: Context) {
    if (Build.VERSION.SDK_INT < 31) return
    try { ctx.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + ctx.packageName))) } catch (_: Exception) {}
}

fun openPrivacy(ctx: Context) {
    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_URL + if (Lang.en) "?en" else ""))) } catch (_: Exception) {}
}
