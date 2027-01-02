package pl.mati.carosconnect

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Path
import android.graphics.Rect
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale

/**
 * Hotspot dla radia: telefon łączy się z radiem (Bluetooth) → hotspot włącza się sam, 2 min po wyjściu z auta gaśnie
 * (tylko gdy włączyła go aplikacja). Od Androida 16 system odrzuca włączanie hotspotu przez zwykłą aplikację, więc
 * [HotspotService] (ułatwienia dostępu) otwiera górny panel i naciska kafelek „Hotspot” – tak jak palcem.
 * Zgodę poprzedza okno [HotspotNoticeDialog] z opisem, co usługa czyta i robi (wymagane w Google Play).
 */
object Hotspot {
    const val MIN_BATTERY = 15
    private const val OFF_AFTER = 2 * 60_000L

    /** [LOCK] – panel nie dał się użyć na zablokowanym ekranie. */
    enum class Out { OK, SERVICE, PANEL, TILE, CHANGE, LOCK }
    enum class Why { LINK, LEFT, TEST }

    data class Last(val time: Long, val ok: Boolean, val text: String, val trace: String)

    val enabled = MutableStateFlow(false)
    /** Okno z opisem zgody „Ułatwienia dostępu” jest na ekranie. */
    val ask = MutableStateFlow(false)
    /** Karta „Internet dla radia” na ekranie Start ukryta przez użytkownika. */
    val cardOff = MutableStateFlow(false)
    /** Przeczytał opis i nacisnął „Zgadzam się”. */
    var agreed = false
        private set
    /** Nie włączaj poniżej [MIN_BATTERY] %, dopóki telefon się nie ładuje. */
    val lowBattery = MutableStateFlow(true)
    /** Auta, w których hotspot ma się nie włączać. */
    val skip = MutableStateFlow<Set<String>>(emptySet())
    val last = MutableStateFlow<Last?>(null)
    val busy = MutableStateFlow(false)

    private var sp: SharedPreferences? = null
    private val main = Handler(Looper.getMainLooper())

    /** To połączenie z autem jest już obsłużone (wyłączysz hotspot ręką w trasie – nie włączy się znowu). */
    private var handledAt = 0L
    /** Czego chcemy po nieudanej próbie: spróbuj jeszcze raz po odblokowaniu telefonu. */
    @Volatile var retry: Boolean? = null
    /** Czeka na ładowarkę (słaba bateria). */
    @Volatile var waitsForPower = false
    /**
     * Ile razy z rzędu kafelek nie zadziałał na zablokowanym ekranie. Po dwóch razach aplikacja nie budzi już telefonu
     * w kieszeni, tylko od razu czeka na odblokowanie (udany test na zablokowanym zeruje licznik).
     */
    var lockFails: Int
        get() = sp?.getInt("lock_fails", 0) ?: 0
        set(v) { sp?.edit()?.putInt("lock_fails", v)?.apply() }
    /** Zlecenie, które przyszło, zanim system uruchomił usługę. */
    @Volatile private var queued: Pair<Boolean, Why>? = null
    @Volatile var wanted: Boolean? = null

    fun init(ctx: Context) {
        if (sp != null) return
        val p = ctx.applicationContext.getSharedPreferences("hotspot", Context.MODE_PRIVATE)
        sp = p
        enabled.value = p.getBoolean("on", false)
        cardOff.value = p.getBoolean("card_off", false)
        agreed = p.getBoolean("agreed", false)
        lowBattery.value = p.getBoolean("low_battery", true)
        skip.value = p.getStringSet("skip", emptySet())?.toSet() ?: emptySet()
        p.getString("last_text", null)?.let { last.value = Last(p.getLong("last_at", 0), p.getBoolean("last_ok", false), it, p.getString("last_trace", "") ?: "") }
    }

    fun setEnabled(ctx: Context, v: Boolean) {
        init(ctx)
        enabled.value = v
        sp?.edit()?.putBoolean("on", v)?.apply()
        if (v) { handledAt = 0; if (Store.linked.value) onLinked(ctx) } else { retry = null; waitsForPower = false; cancelOff(ctx); Notifs.cancel(ctx, Notifs.ID_HOTSPOT) }
    }

    /** „Zgadzam się” w oknie z opisem. */
    fun agree(ctx: Context) {
        init(ctx)
        agreed = true
        sp?.edit()?.putBoolean("agreed", true)?.apply()
        setEnabled(ctx, true)
    }

    fun hideCard() {
        cardOff.value = true
        sp?.edit()?.putBoolean("card_off", true)?.apply()
    }

    fun setLowBattery(v: Boolean) {
        lowBattery.value = v
        sp?.edit()?.putBoolean("low_battery", v)?.apply()
    }

    fun setCar(id: String, on: Boolean) {
        skip.value = if (on) skip.value - id else skip.value + id
        sp?.edit()?.putStringSet("skip", skip.value)?.apply()
    }

    // ---------- czy hotspot włączył ten program (ważne do restartu telefonu) ----------

    private fun boot(ctx: Context) = Settings.Global.getInt(ctx.contentResolver, Settings.Global.BOOT_COUNT, 0)
    private fun ours(ctx: Context) = sp?.getInt("ours", -1) == boot(ctx)
    private fun setOurs(ctx: Context, v: Boolean) { sp?.edit()?.putInt("ours", if (v) boot(ctx) else -1)?.apply() }

    /** Stan hotspotu z systemu: 10 wyłącza się, 11 wyłączony, 12 włącza się, 13 działa (null – telefon tego nie zdradza). */
    @SuppressLint("PrivateApi")
    private fun apState(ctx: Context): Int? = try {
        val wm = ctx.applicationContext.getSystemService(WifiManager::class.java)
        try { wm.javaClass.getMethod("getWifiApState").invoke(wm) as? Int } catch (_: Exception) { null }
            ?: (wm.javaClass.getMethod("isWifiApEnabled").invoke(wm) as? Boolean)?.let { if (it) 13 else 11 }
    } catch (_: Exception) {
        null
    }

    fun isOn(ctx: Context): Boolean? = apState(ctx)?.let { it == 13 }

    /** Właśnie się przełącza – nie naciskać drugi raz. */
    fun moving(ctx: Context): Boolean = apState(ctx).let { it == 10 || it == 12 }

    private fun battery(ctx: Context): Pair<Int, Boolean> {
        val i = ctx.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return 100 to true
        val pct = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) * 100 / i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        return pct to (i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0)
    }

    // ---------- auto ----------

    /** Telefon połączył się z radiem. [fresh] = nowe połączenie Bluetooth (a nie start usługi jazdy). */
    fun onLinked(ctx: Context, fresh: Boolean = false) {
        init(ctx)
        cancelOff(ctx)
        retry = null
        if (!enabled.value || Garage.active.value in skip.value) return
        val now = SystemClock.elapsedRealtime()
        if (handledAt != 0L && !(fresh && now - handledAt > 3 * 60_000L)) return
        handledAt = now
        if (isOn(ctx) == true) { EventLog.add(EventLog.Cat.SYNC, "Hotspot był już włączony"); return }
        setOurs(ctx, false)
        val (pct, plugged) = battery(ctx)
        if (lowBattery.value && pct < MIN_BATTERY && !plugged) {
            waitsForPower = true
            EventLog.add(EventLog.Cat.SYNC, "Hotspot czeka na ładowarkę (bateria $pct%)")
            Notifs.hotspot(ctx, "Hotspot czeka na ładowarkę", "Bateria $pct%. Podłącz ładowarkę, a hotspot włączy się sam.")
            return
        }
        request(ctx, true, Why.LINK)
    }

    /** Ładowarka podłączona – gdy hotspot na nią czekał, włącz go. */
    fun onPower(ctx: Context) {
        if (!waitsForPower || !Store.linked.value) return
        waitsForPower = false
        Notifs.cancel(ctx, Notifs.ID_HOTSPOT)
        request(ctx, true, Why.LINK)
    }

    /** Koniec połączenia z radiem. */
    fun onGone(ctx: Context) {
        init(ctx)
        handledAt = 0L
        retry = null
        waitsForPower = false
        if (wanted == true) wanted = null
        Notifs.cancel(ctx, Notifs.ID_HOTSPOT)
        if (enabled.value && ours(ctx)) scheduleOff(ctx)
    }

    private fun offIntent(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 71, Intent(ctx, HotspotReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun scheduleOff(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val at = System.currentTimeMillis() + OFF_AFTER
        sp?.edit()?.putLong("off_at", at)?.apply()
        android.util.Log.i("CarOsHotspot", "koniec jazdy, wyłączę za 2 min")
        try {
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, offIntent(ctx))
            else {
                // bez zgody na dokładne alarmy system mógłby to przesunąć o wiele minut – odlicza usługa, alarm jest zapasem
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, offIntent(ctx))
                HotspotService.instance?.offLater(OFF_AFTER)
            }
        } catch (_: Exception) {
        }
    }

    private fun cancelOff(ctx: Context) {
        sp?.edit()?.remove("off_at")?.apply()
        HotspotService.instance?.cancelOff()
        try { ctx.getSystemService(AlarmManager::class.java)?.cancel(offIntent(ctx)) } catch (_: Exception) {}
    }

    /** 2 min po wyjściu z auta. */
    fun offTime(ctx: Context) {
        init(ctx)
        // powrót do auta odwołuje to zlecenie, a usługa jazdy potrafi jeszcze chwilę kończyć zapis – nie czekamy na nią
        if (!ours(ctx) || Store.linked.value || Store.btLinked(ctx) == true) {
            android.util.Log.i("CarOsHotspot", "nie wyłączam: ours=${ours(ctx)} połączony=${Store.linked.value}")
            return
        }
        sp?.edit()?.remove("off_at")?.apply()
        if (isOn(ctx) == false) { setOurs(ctx, false); return }
        request(ctx, false, Why.LEFT)
    }

    // ---------- zlecenia dla usługi ----------

    fun request(ctx: Context, on: Boolean, why: Why) {
        wanted = on
        retry = null
        val s = HotspotService.instance
        if (s != null) { s.run(on, why); return }
        if (!HotspotService.allowed(ctx)) { done(ctx, on, why, Out.SERVICE, false, 0, "Brak zgody „Ułatwienia dostępu”"); return }
        // zgoda jest, system dopiero uruchamia usługę razem z aplikacją
        queued = on to why
        val app = ctx.applicationContext
        main.postDelayed({
            if (queued != null) { queued = null; done(app, on, why, Out.SERVICE, false, 0, "System nie uruchomił usługi") }
        }, 15_000)
    }

    fun serviceReady(s: HotspotService) {
        init(s)
        queued?.let { (on, why) -> queued = null; s.run(on, why) }
        // system potrafi uruchomić usługę od nowa w trakcie odliczania – dokończ je
        val at = sp?.getLong("off_at", 0L) ?: 0L
        if (at > 0) s.offLater((at - System.currentTimeMillis()).coerceIn(1_000L, OFF_AFTER))
    }

    /** Telefon odblokowany: dokończ to, co nie udało się na zablokowanym ekranie. */
    fun onUnlocked(ctx: Context) {
        val on = retry ?: return
        retry = null
        if (on && !Store.linked.value) return
        request(ctx, on, if (on) Why.LINK else Why.LEFT)
    }

    fun done(ctx: Context, on: Boolean, why: Why, out: Out, changed: Boolean, ms: Long, trace: String) {
        val sec = String.format(Lang.locale, "%.1f", ms / 1000f)
        when {
            out == Out.OK && on -> {
                if (changed && why == Why.LINK) setOurs(ctx, true)
                Notifs.cancel(ctx, Notifs.ID_HOTSPOT)
                if (changed) EventLog.add(EventLog.Cat.SYNC, "Hotspot włączony dla radia ($sec s)")
            }
            out == Out.OK -> {
                setOurs(ctx, false)
                Notifs.cancel(ctx, Notifs.ID_HOTSPOT)
                if (changed) EventLog.add(EventLog.Cat.SYNC, "Hotspot wyłączony po wyjściu z auta")
            }
            else -> {
                EventLog.add(EventLog.Cat.SYNC, (if (on) "Hotspot się nie włączył: " else "Hotspot się nie wyłączył: ") + reason(out), err = true)
                val locked = ctx.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
                if (locked && out != Out.SERVICE) retry = on
                val t = when {
                    out == Out.SERVICE -> "Włącz zgodę „Ułatwienia dostępu” w ustawieniach aplikacji. Dotknij, aby włączyć hotspot teraz."
                    locked -> "Odblokuj telefon, a spróbuję jeszcze raz."
                    else -> reason(out) + ". Dotknij i przełącz go w ustawieniach."
                }
                Notifs.hotspot(ctx, if (on) "Hotspot się nie włączył" else "Hotspot nadal działa", t)
            }
        }
        if (out != Out.OK || why == Why.TEST) save(out == Out.OK, if (out == Out.OK) "Działa" else reason(out), trace)
    }

    fun save(ok: Boolean, text: String, trace: String) {
        val l = Last(System.currentTimeMillis(), ok, text, trace)
        last.value = l
        sp?.edit()?.putLong("last_at", l.time)?.putBoolean("last_ok", ok)?.putString("last_text", text)?.putString("last_trace", trace)?.apply()
    }

    fun reason(o: Out) = when (o) {
        Out.OK -> "Działa"
        Out.SERVICE -> "Brak zgody „Ułatwienia dostępu”"
        Out.PANEL -> "Górny panel się nie otworzył"
        Out.TILE -> "W górnym panelu nie ma kafelka Hotspot"
        Out.CHANGE -> "Kafelek naciśnięty, ale hotspot się nie przełączył"
        Out.LOCK -> "Na zablokowanym telefonie nie da się nacisnąć kafelka"
    }

    /** Ekran hotspotu w ustawieniach telefonu (nazwa różni się między producentami). */
    fun settingsIntents(): List<Intent> = listOf(
        Intent("android.settings.TETHER_SETTINGS"),
        Intent().setComponent(ComponentName("com.android.settings", "com.android.settings.Settings\$TetherSettingsActivity")),
        Intent().setComponent(ComponentName("com.android.settings", "com.android.settings.TetherSettings")),
        Intent(Settings.ACTION_WIRELESS_SETTINGS),
    ).onEach { it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

    fun openSettings(ctx: Context): Boolean = settingsIntents().any { i -> try { ctx.startActivity(i); true } catch (_: Exception) { false } }

    fun settingsIntent(ctx: Context): Intent =
        settingsIntents().firstOrNull { it.resolveActivityInfo(ctx.packageManager, 0)?.exported == true } ?: Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

/** 2 min po rozłączeniu z radiem: wyłącz hotspot. */
class HotspotReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Store.init(ctx)
        Hotspot.init(ctx)
        // próby na emulatorze (odbiornik nie jest dostępny dla innych aplikacji)
        if (intent.action == "test" || intent.action == "test_locked") { HotspotService.instance?.test(intent.action == "test_locked"); return }
        Hotspot.offTime(ctx.applicationContext)
    }
}

/** Naciska kafelek „Hotspot” w górnym panelu. Nie nasłuchuje niczego poza tym, czyta tylko panel i ekran hotspotu. */
class HotspotService : AccessibilityService() {

    companion object {
        @Volatile var instance: HotspotService? = null
            private set

        private const val SYSTEMUI = "com.android.systemui"
        private val WORDS = Regex("hot\\s?-?spot|punkt dostępu|zona wi-?fi|point d.accès|точка доступа", RegexOption.IGNORE_CASE)

        fun component(ctx: Context) = ComponentName(ctx, HotspotService::class.java)

        /** Zgoda „Ułatwienia dostępu” włączona w ustawieniach telefonu. */
        fun allowed(ctx: Context): Boolean = try {
            val me = component(ctx)
            Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
                .split(':').any { ComponentName.unflattenFromString(it) == me }
        } catch (_: Exception) {
            false
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutex = Mutex()
    private var tileLabel = ""

    private class Trace {
        private val t0 = SystemClock.elapsedRealtime()
        private val sb = StringBuilder()
        operator fun invoke(s: String) { android.util.Log.i("CarOsHotspot", s); if (sb.length < 6000) sb.append(String.format(Locale.US, "%5.1f  ", (SystemClock.elapsedRealtime() - t0) / 1000f)).append(s).append('\n') }
        override fun toString() = sb.toString().trimEnd()
    }

    private val system = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_USER_PRESENT -> if (Hotspot.retry != null) scope.launch { delay(1200); Hotspot.onUnlocked(this@HotspotService) }
                Intent.ACTION_POWER_CONNECTED -> Hotspot.onPower(this@HotspotService)
            }
        }
    }

    override fun onServiceConnected() {
        android.util.Log.i("CarOsHotspot", "usługa działa")
        Store.init(this)
        instance = this
        if (Build.VERSION.SDK_INT >= 33) setCacheEnabled(false)
        tileLabel = label("quick_settings_hotspot_label")
        try {
            ContextCompat.registerReceiver(
                this, system, IntentFilter().apply { addAction(Intent.ACTION_USER_PRESENT); addAction(Intent.ACTION_POWER_CONNECTED) },
                ContextCompat.RECEIVER_EXPORTED,
            )
        } catch (_: Exception) {
        }
        Hotspot.serviceReady(this)
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        android.util.Log.i("CarOsHotspot", "usługa zatrzymana")
        if (instance === this) instance = null
        try { unregisterReceiver(system) } catch (_: Exception) {}
        scope.cancel()
        super.onDestroy()
    }

    /** Napis kafelka z samego systemu – w języku telefonu, np. „Mobilny hotspot”. */
    private fun label(name: String): String = try {
        val r = packageManager.getResourcesForApplication(SYSTEMUI)
        r.getIdentifier(name, "string", SYSTEMUI).takeIf { it != 0 }?.let { r.getString(it) }.orEmpty()
    } catch (_: Exception) {
        ""
    }

    // ---------- zlecenia ----------

    private fun hold(): PowerManager.WakeLock? = try {
        getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "caros:hotspot")?.apply { setReferenceCounted(false); acquire(90_000) }
    } catch (_: Exception) {
        null
    }

    private var offJob: kotlinx.coroutines.Job? = null

    /** Wyłączenie po wyjściu z auta, gdy telefon nie pozwala na dokładny alarm. */
    fun offLater(ms: Long) {
        offJob?.cancel()
        val wl = try {
            getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "caros:hotspot-off")?.apply { setReferenceCounted(false); acquire(ms + 10_000) }
        } catch (_: Exception) {
            null
        }
        offJob = scope.launch {
            try { delay(ms); Hotspot.offTime(this@HotspotService) } finally { try { wl?.release() } catch (_: Exception) {} }
        }
    }

    fun cancelOff() { offJob?.cancel(); offJob = null }

    fun run(on: Boolean, why: Hotspot.Why) {
        val wl = hold()
        scope.launch {
            try {
                mutex.withLock {
                    Hotspot.busy.value = true
                    val tr = Trace()
                    val t0 = SystemClock.elapsedRealtime()
                    val before = Hotspot.isOn(this@HotspotService)
                    val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
                    var out = if (locked && Hotspot.lockFails >= 2) { tr("telefon zablokowany, czekam na odblokowanie"); Hotspot.Out.LOCK } else flip(on, tr)
                    if (out != Hotspot.Out.OK && !(locked && Hotspot.lockFails >= 2)) {
                        // panel czasem nie zdąży się otworzyć zaraz po wybudzeniu telefonu
                        delay(6_000)
                        if (Hotspot.wanted == on) { tr("druga próba"); out = flip(on, tr) }
                    }
                    if (locked) { if (out == Hotspot.Out.LOCK) Hotspot.lockFails++ else if (out == Hotspot.Out.OK) Hotspot.lockFails = 0 }
                    if (Hotspot.wanted == on) Hotspot.done(this@HotspotService, on, why, out, before != on, SystemClock.elapsedRealtime() - t0, tr.toString())
                    // w międzyczasie wysiadłeś z auta, a hotspot zdążył się włączyć
                    else if (on && out == Hotspot.Out.OK && before != true) flip(false, tr)
                }
            } finally {
                Hotspot.busy.value = false
                try { wl?.release() } catch (_: Exception) {}
            }
        }
    }

    /** „Sprawdź”: przełącza hotspot tam i z powrotem. [locked] – najpierw blokuje telefon, jak w kieszeni. */
    fun test(locked: Boolean) {
        val wl = hold()
        scope.launch {
            try {
                mutex.withLock {
                    Hotspot.busy.value = true
                    val tr = Trace()
                    if (locked) {
                        tr("test na zablokowanym telefonie")
                        if (Build.VERSION.SDK_INT >= 28) performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
                        delay(5_000)
                    } else tr("test")
                    tr("${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, kafelek: „$tileLabel”")
                    val was = Hotspot.isOn(this@HotspotService) == true
                    if (was) { flip(false, tr); delay(1_500) }
                    val t0 = SystemClock.elapsedRealtime()
                    val out = flip(true, tr)
                    val ms = SystemClock.elapsedRealtime() - t0
                    // hotspot zostaje tak, jak był przed testem
                    val back = if (out == Hotspot.Out.OK && !was) { delay(2_000); flip(false, tr) } else Hotspot.Out.OK
                    val sec = String.format(Lang.locale, "%.1f", ms / 1000f)
                    if (locked) Hotspot.lockFails = if (out == Hotspot.Out.LOCK) 2 else 0
                    val text = when {
                        out != Hotspot.Out.OK -> Hotspot.reason(out)
                        back != Hotspot.Out.OK -> "Hotspot włącza się, ale nie wyłącza"
                        locked -> "Działa też na zablokowanym telefonie. Włączył się w $sec s"
                        else -> "Działa. Hotspot włączył się w $sec s"
                    }
                    Hotspot.save(out == Hotspot.Out.OK && back == Hotspot.Out.OK, text, tr.toString())
                    EventLog.add(EventLog.Cat.SYNC, "Test hotspotu: $text", err = out != Hotspot.Out.OK)
                    if (locked) Notifs.hotspot(this@HotspotService, "Test hotspotu", text, app = true)
                }
            } finally {
                Hotspot.busy.value = false
                try { wl?.release() } catch (_: Exception) {}
            }
        }
    }

    // ---------- przełączanie ----------

    private suspend fun flip(on: Boolean, tr: Trace): Hotspot.Out {
        if (Hotspot.isOn(this) == on) { tr(if (on) "hotspot już działa" else "hotspot już wyłączony"); return Hotspot.Out.OK }
        val pm = getSystemService(PowerManager::class.java)
        val km = getSystemService(KeyguardManager::class.java)
        val dark = !pm.isInteractive
        tr((if (on) "włączam" else "wyłączam") + ", ekran " + (if (dark) "zgaszony" else "zapalony") + ", telefon " + if (km.isKeyguardLocked) "zablokowany" else "odblokowany")
        @Suppress("DEPRECATION")
        val wl = if (!dark) null else try {
            pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "caros:hotspot-screen").apply { setReferenceCounted(false); acquire(40_000) }
        } catch (e: Exception) {
            tr("wybudzenie: $e"); null
        }
        var out: Hotspot.Out
        try {
            if (dark) { until(4_000) { pm.isInteractive }; tr(if (pm.isInteractive) "ekran wybudzony" else "ekran się nie zapalił"); delay(900) }
            out = viaTile(on, tr)
            closePanel()
            if (out != Hotspot.Out.OK && km.isKeyguardLocked) out = if (out == Hotspot.Out.CHANGE || out == Hotspot.Out.PANEL) Hotspot.Out.LOCK else out
            else if (out != Hotspot.Out.OK) { tr("próbuję przez ustawienia telefonu"); if (viaSettings(on, tr)) out = Hotspot.Out.OK }
        } finally {
            // telefon wraca do kieszeni zgaszony
            if (dark && km.isKeyguardLocked && Build.VERSION.SDK_INT >= 28) { delay(300); performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) }
            try { wl?.release() } catch (_: Exception) {}
        }
        tr("wynik: $out")
        return out
    }

    private suspend fun until(ms: Long, step: Long = 150, f: () -> Boolean): Boolean {
        val end = SystemClock.elapsedRealtime() + ms
        while (SystemClock.elapsedRealtime() < end) { if (f()) return true; delay(step) }
        return f()
    }

    private suspend fun viaTile(on: Boolean, tr: Trace): Hotspot.Out {
        if (!performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)) tr("system nie otworzył panelu")
        val t0 = SystemClock.elapsedRealtime()
        var seen = false
        var forward = true
        var moves = 0
        var all = false
        var page = ""
        var press = 0
        val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        while (SystemClock.elapsedRealtime() - t0 < 30_000) {
            delay(if (moves == 0) 300 else 120)
            val roots = roots { it == SYSTEMUI }
            if (roots.isNotEmpty()) seen = true
            val tile = tile(roots)?.takeIf { it.sure || all }
            if (tile == null) {
                if (press > 0) break
                if (SystemClock.elapsedRealtime() - t0 < 1_500) continue
                if (all) break
                // kafelek na innej stronie panelu: najpierw dalej, potem z powrotem do początku
                val now = names(roots)
                if (moves == 0) tr("nie widać kafelka, przewijam. W panelu: $now")
                val stuck = moves > 0 && now == page
                page = now
                if (stuck || !scroll(roots, forward)) {
                    if (forward) {
                        // szybko z powrotem na stronę, od której zaczęliśmy; dalej sprawdzaj te przed nią
                        forward = false
                        repeat(moves) { scroll(roots { it == SYSTEMUI }, false); delay(220) }
                        page = names(roots { it == SYSTEMUI })
                        if (!scroll(roots { it == SYSTEMUI }, false)) all = true
                    } else all = true
                }
                if (++moves > 12) all = true
                // strona przesuwa się chwilę; na wolnym telefonie dłużej
                until(1_800, 200) { roots { it == SYSTEMUI }.let { r -> tile(r)?.sure == true || names(r) != page } }
                continue
            }
            if (press == 0) tr("kafelek: „${tile.text}”")
            // zwykłe naciśnięcie; na zablokowanym ekranie system je odrzuca i liczy się tylko prawdziwe dotknięcie, czasem podwójne
            when (press++) {
                0 -> if (!click(tile.node)) tap(tile.node, 1)
                1 -> { tr("dotykam kafelka"); tap(tile.node, 1) }
                2 -> { tr("dotykam dwa razy"); tap(tile.node, 2) }
                else -> break
            }
            if (waitOn(on, if (locked) 2_200 else 3_500, tile.node)) return Hotspot.Out.OK
            if (confirm { it == SYSTEMUI || it == "com.android.settings" }) { tr("potwierdzam pytanie systemu"); if (waitOn(on, 7_000, null)) return Hotspot.Out.OK }
        }
        if (press > 0) { tr("po naciśnięciu bez zmiany"); return Hotspot.Out.CHANGE }
        return if (seen) Hotspot.Out.TILE else Hotspot.Out.PANEL
    }

    private suspend fun waitOn(on: Boolean, ms: Long, tile: AccessibilityNodeInfo?): Boolean {
        if (Hotspot.isOn(this) != null) {
            if (until(ms) { Hotspot.isOn(this) == on }) return true
            return Hotspot.moving(this) && until(12_000) { !Hotspot.moving(this) } && Hotspot.isOn(this) == on
        }
        // telefon nie mówi, czy hotspot działa – zostaje stan kafelka
        delay(3_000)
        return try { tile != null && tile.refresh() && (!tile.isCheckable || tile.isChecked == on) } catch (_: Exception) { false }
    }

    private suspend fun closePanel() {
        if (Build.VERSION.SDK_INT >= 31) performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE) else performGlobalAction(GLOBAL_ACTION_BACK)
        delay(600)
        // osobne centrum sterowania (np. HyperOS) potrafi zostać na ekranie
        if (tile(roots { it == SYSTEMUI }) != null) { performGlobalAction(GLOBAL_ACTION_BACK); delay(400) }
    }

    /** Zapas na odblokowanym telefonie: przełącznik na ekranie hotspotu w ustawieniach. */
    private suspend fun viaSettings(on: Boolean, tr: Trace): Boolean {
        for (i in Hotspot.settingsIntents()) {
            val pkg = i.resolveActivityInfo(packageManager, 0)?.takeIf { it.exported }?.packageName ?: continue
            try { startActivity(i) } catch (e: Exception) { tr("ustawienia: ${e.javaClass.simpleName}"); continue }
            var back = 1
            var inside = false
            var ok = false
            for (k in 0 until 14) {
                delay(350)
                val roots = roots { it == pkg }
                val sw = switchRow(roots, true)
                if (sw == null) {
                    // wiersz „Hotspot i tethering” bez przełącznika – wejdź do środka
                    if (k >= 4 && !inside) switchRow(roots, false)?.let { inside = true; if (click(it)) { back++; tr("wchodzę w ustawienia hotspotu") } }
                    if (k == 13) tr("w ustawieniach nie ma przełącznika hotspotu: " + names(roots))
                    continue
                }
                tr("przełącznik w ustawieniach")
                if (!click(sw)) tap(sw, 1)
                ok = waitOn(on, 7_000, null)
                if (!ok && confirm { it == pkg || it == SYSTEMUI }) ok = waitOn(on, 7_000, null)
                break
            }
            repeat(back) { performGlobalAction(GLOBAL_ACTION_BACK); delay(400) }
            if (ok) return true
        }
        return false
    }

    // ---------- okna i przyciski ----------

    /** [sure] – na pewno kafelek, a nie np. ikonka hotspotu na pasku stanu. */
    private class Tile(val node: AccessibilityNodeInfo, val text: String, val score: Int, val sure: Boolean)

    private fun roots(pkg: (String) -> Boolean): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>()
        try { windows.forEach { w -> w.root?.let { if (pkg(it.packageName?.toString().orEmpty())) out += it } } } catch (_: Exception) {}
        if (out.isEmpty()) try { rootInActiveWindow?.let { if (pkg(it.packageName?.toString().orEmpty())) out += it } } catch (_: Exception) {}
        return out
    }

    /** Powiadomień nie czytamy i nie naciskamy – tylko kafelki. */
    private fun isNotification(n: AccessibilityNodeInfo): Boolean {
        val id = n.viewIdResourceName.orEmpty()
        return id.startsWith("android:id/") || id.endsWith("notification_stack_scroller") || id.endsWith("expandableNotificationRow") ||
            n.className?.toString().orEmpty().contains("NotificationRow")
    }

    private fun walk(roots: List<AccessibilityNodeInfo>, notif: Boolean = false, f: (AccessibilityNodeInfo) -> Unit) {
        var left = 4000
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        roots.asReversed().forEach { stack.addLast(it) }
        while (stack.isNotEmpty() && left-- > 0) {
            val n = stack.removeLast()
            if (!notif && isNotification(n)) continue
            if (n.isVisibleToUser) f(n)
            for (i in n.childCount - 1 downTo 0) try { n.getChild(i)?.let { stack.addLast(it) } } catch (_: Exception) {}
        }
    }

    private fun isSwitch(n: AccessibilityNodeInfo) = n.isCheckable || n.className?.toString().orEmpty().let { it.endsWith("Switch") || it.endsWith("ToggleButton") || it.endsWith("CheckBox") }

    private fun area(n: AccessibilityNodeInfo): Long { val r = Rect(); n.getBoundsInScreen(r); return r.width().toLong() * r.height() }

    /** Sam element albo jego rodzic, który da się nacisnąć (ale nie cały panel). */
    private fun clickable(n: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val dm = resources.displayMetrics
        val max = dm.widthPixels.toLong() * dm.heightPixels / 5
        var x: AccessibilityNodeInfo? = n
        for (k in 0..4) { val c = x ?: return null; if (c.isClickable && area(c) <= max) return c; x = c.parent }
        return null
    }

    private fun tile(roots: List<AccessibilityNodeInfo>): Tile? {
        var best: Tile? = null
        val want = tileLabel.trim().lowercase()
        walk(roots) { n ->
            val t = n.text?.toString()?.trim().orEmpty()
            val d = n.contentDescription?.toString()?.trim().orEmpty()
            var s = 0
            for (x in listOf(t, d)) {
                val l = x.lowercase()
                if (want.isNotEmpty() && l == want) s = maxOf(s, 4)
                else if (want.isNotEmpty() && l.startsWith(want) && x.length <= 80) s = maxOf(s, 3)
                else if (x.length <= 60 && WORDS.containsMatchIn(x)) s = maxOf(s, 2)
            }
            if (s == 0) return@walk
            val c = clickable(n)
            // ikonka na pasku stanu też nazywa się „Hotspot”
            if (c == null && t.isEmpty()) return@walk
            if (c != null) { s += 1; if (isSwitch(c)) s += 3; if (c.viewIdResourceName.orEmpty().contains("tile")) s += 1 }
            if (s > (best?.score ?: 0)) best = Tile(c ?: n, d.ifEmpty { t }, s, c != null && (isSwitch(c) || n.isClickable || t.isNotEmpty()))
        }
        return best
    }

    /** Opisy kafelków do podglądu, gdy „Hotspot” się nie znalazł (bez powiadomień). */
    private fun names(roots: List<AccessibilityNodeInfo>): String {
        val out = LinkedHashSet<String>()
        walk(roots) { n -> if (out.size < 40 && (isSwitch(n) || n.isClickable)) (n.contentDescription ?: n.text)?.toString()?.trim()?.take(40)?.takeIf { it.isNotEmpty() }?.let { out += it } }
        return if (out.isEmpty()) "nic" else out.joinToString(", ")
    }

    private fun scroll(roots: List<AccessibilityNodeInfo>, forward: Boolean): Boolean {
        val list = ArrayList<AccessibilityNodeInfo>()
        walk(roots) { if (it.isScrollable) list += it }
        val a = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        return list.any { try { it.performAction(a) } catch (_: Exception) { false } }
    }

    private fun click(n: AccessibilityNodeInfo): Boolean = try { n.isClickable && n.performAction(AccessibilityNodeInfo.ACTION_CLICK) } catch (_: Exception) { false }

    /** Dotknięcie środka elementu, jak palcem ([times] = 2 – podwójne). */
    private fun tap(n: AccessibilityNodeInfo, times: Int) {
        val r = Rect().also { n.getBoundsInScreen(it) }
        if (r.isEmpty) return
        val g = GestureDescription.Builder()
        for (k in 0 until times) g.addStroke(GestureDescription.StrokeDescription(Path().apply { moveTo(r.exactCenterX(), r.exactCenterY()) }, k * 160L, 50))
        try { dispatchGesture(g.build(), null, null) } catch (_: Exception) {}
    }

    /** Pytanie systemu o sam hotspot (np. „Włączyć hotspot?”) – przycisk zgody. */
    private fun confirm(pkg: (String) -> Boolean): Boolean {
        for (r in roots(pkg)) {
            val b = try { r.findAccessibilityNodeInfosByViewId("android:id/button1").firstOrNull { it.isVisibleToUser && it.isEnabled } } catch (_: Exception) { null } ?: continue
            var about = false
            walk(listOf(r), notif = true) { n -> if (WORDS.containsMatchIn(n.text ?: "")) about = true }
            if (about) return b.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        return false
    }

    /** Wiersz „Hotspot” na ekranie ustawień: z przełącznikiem ([withSwitch]) albo prowadzący dalej. */
    private fun switchRow(roots: List<AccessibilityNodeInfo>, withSwitch: Boolean): AccessibilityNodeInfo? {
        var found: AccessibilityNodeInfo? = null
        walk(roots, notif = true) { n ->
            if (found != null || !WORDS.containsMatchIn(n.text ?: "")) return@walk
            val row = clickable(n) ?: return@walk
            var sw: AccessibilityNodeInfo? = null
            walk(listOf(row), notif = true) { if (sw == null && isSwitch(it)) sw = it }
            val s = sw
            found = if (!withSwitch) row.takeIf { s == null } else if (s != null && s.isClickable) s else row.takeIf { s != null }
        }
        return found
    }
}
