package pl.mati.carosconnect

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.util.Log
import org.json.JSONObject
import pl.mati.caros.core.CarAlarm
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Alarmy auta z CAR OS (przegrzany silnik, brak ładowania, brak doładowania…): radio wykrywa je z OBD i wysyła
 * jedną wiadomość, telefon pokazuje głośne powiadomienie z radą, co zrobić.
 * Wiadomość może przyjść trzema drogami (czuwanie, usługa jazdy, zwykłe odświeżanie) – pokazuje się raz.
 */
object CarAlarmInbox {
    private const val CH = "car_alarm"
    private const val ID = 50
    /** Starszego alarmu nie ma sensu już ogłaszać – zostaje w dzienniku. */
    private const val MAX_AGE = 6 * 3_600_000L

    fun channel(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        ctx.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CH, Lang.tr("Alarmy auta"), NotificationManager.IMPORTANCE_HIGH).apply {
                description = Lang.tr("Przegrzany silnik, brak ładowania albo doładowania (z CAR OS i adaptera OBD2)")
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 500, 200, 500)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
    }

    /** Alarm z auta [car] (id z garażu). */
    @Synchronized
    fun onMessage(ctx: Context, car: String, m: JSONObject) {
        val t = m.optLong("t")
        if (t <= 0) return
        val sp = (if (car == Garage.active.value) CarData.prefs else Garage.prefs(ctx, "car", car)) ?: return
        if (sp.getLong("alarm_seen", 0L) >= t) return
        sp.edit().putLong("alarm_seen", t).apply()
        val kind = CarAlarm.Kind.of(m.optString("k"))
        // rodzaj z nowszego CAR OS, którego ta wersja nie zna – tekst z radia
        val title = kind?.title ?: m.optString("n").ifBlank { return }
        val hint = kind?.hint ?: m.optString("h")
        fun num(k: String) = if (kind == null || m.isNull(k)) null else String.format(Lang.locale, "%.${kind.decimals}f", m.optDouble(k)) + " " + kind.unit
        val clock = SimpleDateFormat("HH:mm", Locale.ROOT).format(Date(t))
        val facts = listOfNotNull(num("v"), if (m.isNull("spd")) null else "${m.optInt("spd")} km/h", clock).joinToString(" · ")
        EventLog.add(EventLog.Cat.CAR, "ALARM z auta: $title ($facts)", err = true)
        if (!CarData.notifAlarm.value || System.currentTimeMillis() - t > MAX_AGE) return
        channel(ctx)
        val name = if (Garage.cars.value.size > 1) Garage.label(ctx, car) + ": " else ""
        val text = facts + "\n" + Lang.tr(hint)
        val n = Notification.Builder(ctx, CH)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(name + Lang.tr(title))
            .setContentText(facts)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setColor(0xFFC40D18.toInt())
            .setContentIntent(Notifs.openApp(ctx, car))
            .setAutoCancel(true)
            .build()
        try {
            ctx.getSystemService(NotificationManager::class.java)?.notify(Notifs.carId(ID + (kind?.ordinal ?: 9), car), n)
        } catch (_: SecurityException) {
        }
    }

    /**
     * W aucie czuwanie jest wyłączone, więc w czasie jazdy alarmów wybranego auta słucha usługa jazdy
     * (otwarte połączenie z przekaźnikiem, prawie bez danych).
     */
    class Feed(private val ctx: Context) {
        @Volatile private var alive = false
        @Volatile private var conn: HttpURLConnection? = null
        private val lock = Object()

        fun start() {
            if (alive) return
            alive = true
            thread(name = "caros-alarm", isDaemon = true) { loop() }
        }

        fun stop() {
            alive = false
            synchronized(lock) { lock.notifyAll() }
            val c = conn
            thread { try { c?.disconnect() } catch (_: Exception) {} }
        }

        private fun sleep(ms: Long) {
            synchronized(lock) { try { lock.wait(ms) } catch (_: InterruptedException) {} }
        }

        private fun loop() {
            var since = System.currentTimeMillis() / 1000 - 60
            var backoff = 5_000L
            while (alive) {
                val p = Store.pairing.value
                // przy kilku autach czuwanie działa także w czasie jazdy i słucha wszystkich
                if (p == null || !CarData.notifAlarm.value || GuardService.running) { sleep(30_000); continue }
                val car = Garage.active.value
                try {
                    val c = URL("https://ntfy.sh/" + Link.topicOf(p.key) + "/json?since=" + since).openConnection() as HttpURLConnection
                    conn = c
                    c.connectTimeout = 15_000
                    c.readTimeout = 120_000
                    c.setRequestProperty("User-Agent", "CarOS-Connect")
                    if (c.responseCode !in 200..299) throw java.io.IOException("HTTP ${c.responseCode}")
                    backoff = 5_000L
                    c.inputStream.bufferedReader().useLines { lines ->
                        for (line in lines) {
                            if (!alive || Garage.active.value != car) break
                            val o = try { JSONObject(line) } catch (_: Exception) { continue }
                            if (o.optString("event") != "message") continue
                            o.optLong("time").takeIf { it > since }?.let { since = it }
                            val plain = Link.decrypt(p.key, o.optString("message")) ?: continue
                            val m = try { JSONObject(plain) } catch (_: Exception) { continue }
                            if (m.optString("type") == pl.mati.caros.core.Proto.Msg.ALARM) onMessage(ctx, car, m)
                        }
                    }
                } catch (e: Exception) {
                    if (alive) Log.d("CarOsAlarm", "połączenie: $e")
                } finally {
                    try { conn?.disconnect() } catch (_: Exception) {}
                    conn = null
                }
                if (!alive) break
                sleep(backoff)
                backoff = (backoff * 2).coerceAtMost(60_000L)
            }
        }
    }
}
