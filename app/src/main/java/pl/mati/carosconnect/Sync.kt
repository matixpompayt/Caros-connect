package pl.mati.carosconnect

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import java.util.Locale

/** Synchronizacja z CAR OS + pogoda przy aucie + przypomnienia (aplikacja i praca w tle). */
object Sync {

    private val bg = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Main)

    /** Pobranie danych z radia po chwili (po wysłaniu zmiany – radio zdąży odpowiedzieć). */
    fun later(ctx: Context, delayMs: Long) {
        val app = ctx.applicationContext
        bg.launch {
            delay(delayMs)
            try { run(app, ask = false) } catch (_: Exception) {}
        }
    }

    /**
     * @param ask true = poproś radio o świeże dane (pociągnięcie w dół); radio odpowiada w kilka sekund, jeśli jest włączone.
     * @return krótki komunikat dla użytkownika.
     */
    suspend fun run(ctx: Context, ask: Boolean, wantBackup: Boolean = false): String = withContext(Dispatchers.IO) {
        Store.init(ctx)
        CarData.init(ctx)
        val p = Store.pairing.value
        var msg = "Odświeżono"
        if (p != null) {
            if (ask) {
                try {
                    Link.send(p, JSONObject().put("type", "sync").put("backup", wantBackup || System.currentTimeMillis() - CarData.backupTime.value > 20 * 3_600_000L))
                    delay(if (wantBackup) 9000 else 5000)
                } catch (_: Exception) {
                }
            }
            msg = try {
                val before = Store.spot.value?.time
                val beforeStatus = CarData.status.value?.time
                val inbox = Link.fetchInbox(p)
                inbox.park?.let { Store.offerCarSpot(ctx, it, final = true) }
                // ostatnia mila: auto stoi 150 m – 3 km od celu trasy → prowadzenie pieszo
                inbox.lastMile?.let { LastMile.offer(ctx, it) }
                inbox.stop?.let { Store.offerCarSpot(ctx, it, final = false) }
                inbox.carIcon?.let { (b, p) -> CarData.setCarIcon(b, p) }
                inbox.status?.let { CarData.setStatusJson(it) }
                inbox.nack?.let { (type, t) ->
                    val seen = CarData.prefs?.getLong("nack_seen", 0L) ?: 0L
                    if (t > seen) {
                        CarData.prefs?.edit()?.putLong("nack_seen", t)?.apply()
                        CarData.setNack(type)
                        EventLog.add(EventLog.Cat.CAR, "CAR OS w aucie nie zna komendy „$type” – zaktualizuj CAR OS", err = true)
                    }
                }
                // potwierdzenia komend z telefonu + to, co czekało na internet
                if (inbox.acks.isNotEmpty()) Outbox.onAcks(ctx, inbox.acks)
                try { Outbox.flush(ctx) } catch (_: Exception) {}
                if (CarData.status.value?.time != beforeStatus) EventLog.bump(EventLog.Metric.IN)
                inbox.alarms.forEach { try { CarAlarmInbox.onMessage(ctx, Garage.active.value, it) } catch (_: Exception) {} }
                try { checkBattery(ctx) } catch (_: Exception) {}
                try { checkLive(ctx) } catch (_: Exception) {}
                inbox.live?.let { CarData.setLive(it) }
                try { WorkReminder.schedule(ctx) } catch (_: Exception) {}
                val tripsBefore = CarData.trips.value.map { it.start }.toSet()
                CarData.mergeTrips(inbox.trips)
                val newTrips = CarData.trips.value.filter { it.start !in tripsBefore }
                if (newTrips.isNotEmpty()) {
                    EventLog.bump(EventLog.Metric.IN)
                    EventLog.add(
                        EventLog.Cat.CAR,
                        "Nowe trasy z radia: ${newTrips.size} (" + String.format(Lang.locale, "%.1f km", newTrips.sumOf { it.distanceM } / 1000.0) + ")",
                    )
                }
                inbox.backup?.let { (text, created, car) -> CarData.setBackup(text, created, car) }
                inbox.report?.let { (text, t) -> RadioReport.save(ctx, text, t) }
                // nagrania wysłane z radia – pobieranie startuje samo
                if (inbox.clips.isNotEmpty()) try { Clips.offer(ctx, inbox.clips) } catch (_: Exception) {}
                CarData.setLastSync(System.currentTimeMillis())
                when {
                    Store.spot.value?.time != before -> "Pobrano nowe miejsce parkowania z CAR OS"
                    CarData.status.value?.time != beforeStatus -> "Pobrano aktualne dane auta"
                    else -> "Odświeżono – brak nowych danych z CAR OS"
                }
            } catch (e: Exception) {
                EventLog.add(EventLog.Cat.SYNC, "Brak połączenia z przekaźnikiem (${e.message ?: e.javaClass.simpleName})", err = true, throttleKey = "inbox", throttleMs = 30 * 60_000L)
                "Brak połączenia z przekaźnikiem"
            }
        }
        try { updateWeather() } catch (_: Exception) {}
        // pozostałe auta: miejsce, status, trasy, powiadomienia (serwis, akumulator)
        try { runOthers(ctx) } catch (_: Exception) {}
        Widgets.updateAll(ctx)
        msg
    }

    /** Auta inne niż wybrane – wiadomości z ich radia prosto do ich plików (bez przełączania aplikacji). */
    private fun runOthers(ctx: Context) {
        val active = Garage.active.value
        for ((car, p) in Garage.paired(ctx)) {
            if (car.id == active) continue
            try {
                val inbox = Link.fetchInbox(p)
                val ps = Garage.prefs(ctx, "parking", car.id)
                val cs = Garage.prefs(ctx, "car", car.id)
                // miejsce parkowania z radia (nowsze niż zapisane)
                inbox.park?.let { s ->
                    val cur = ps.getString("spot", null)?.let { Store.decode(it) }
                    if (cur == null || cur.time < s.time) {
                        val hist = try {
                            val a = org.json.JSONArray(ps.getString("history", "[]"))
                            (0 until a.length()).mapNotNull { Store.decode(a.getString(it)) }
                        } catch (_: Exception) { emptyList() }
                        val a = org.json.JSONArray()
                        (listOf(s) + hist.filterNot { it.time == s.time }).take(20).forEach { a.put(Store.encode(it)) }
                        ps.edit().putString("spot", Store.encode(s)).putString("history", a.toString()).apply()
                        EventLog.add(EventLog.Cat.CAR, "${Garage.label(ctx, car.id)}: nowe miejsce parkowania z radia")
                    }
                }
                inbox.status?.let { raw ->
                    val t = try { JSONObject(raw).optLong("t") } catch (_: Exception) { 0L }
                    val oldT = try { ps.let { cs.getString("status", null)?.let { JSONObject(it).optLong("t") } } ?: 0L } catch (_: Exception) { 0L }
                    if (t >= oldT) cs.edit().putString("status", raw).putLong("last_sync", System.currentTimeMillis()).apply()
                }
                CarData.mergeTripsInto(cs, inbox.trips)
                inbox.alarms.forEach { try { CarAlarmInbox.onMessage(ctx, car.id, it) } catch (_: Exception) {} }
                inbox.live?.let { l ->
                    cs.edit().putString("live", JSONObject().put("lat", l.lat).put("lon", l.lon).put("spd", l.speed).put("t", l.time).put("m", l.moving).toString()).apply()
                }
                val st = cs.getString("status", null)?.let { CarData.parse(it) } ?: continue
                checkServiceFor(ctx, car.id, st, cs)
                checkBatteryFor(ctx, car.id, st, cs)
            } catch (e: Exception) {
                EventLog.add(EventLog.Cat.SYNC, "${Garage.label(ctx, car.id)}: brak połączenia z przekaźnikiem", throttleKey = "inbox_${car.id}", throttleMs = 30 * 60_000L)
            }
        }
    }

    /** Temperatura przy aucie i ryzyko szronu (Open-Meteo), najwyżej co 30 min. */
    private fun updateWeather() {
        val s = Store.spot.value ?: return
        val w = CarData.weather.value
        if (w != null && System.currentTimeMillis() - w.time < 30 * 60_000) return
        val url = String.format(
            Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,relative_humidity_2m&hourly=temperature_2m&past_hours=10&forecast_hours=1&timezone=auto",
            s.lat, s.lon,
        )
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        try {
            if (c.responseCode !in 200..299) return
            val o = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            val cur = o.getJSONObject("current")
            val temp = cur.getDouble("temperature_2m")
            val hum = cur.optInt("relative_humidity_2m", 0)
            val hourly = o.getJSONObject("hourly").getJSONArray("temperature_2m")
            var min = temp
            for (i in 0 until hourly.length()) if (!hourly.isNull(i)) min = minOf(min, hourly.getDouble(i))
            val frost = temp <= 0.5 || (min <= 0.5 && temp <= 3.0) || (temp <= 3.0 && hum >= 90 && min <= 2.0)
            CarData.setWeather(CarData.Weather(System.currentTimeMillis(), temp, min, hum, frost))
        } finally {
            c.disconnect()
        }
    }

    // ---------- przypomnienia (praca w tle) ----------

    /** Serwis: najwyżej raz na 3 dni dla danej pozycji i stanu (zbliża się / po terminie). */
    fun checkService(ctx: Context) {
        val st = CarData.status.value ?: return
        val sp = CarData.prefs ?: return
        checkServiceFor(ctx, null, st, sp)
    }

    /** Serwis dla auta [car] (null = wybrane). */
    private fun checkServiceFor(ctx: Context, car: String?, st: CarData.Status, sp: android.content.SharedPreferences) {
        if (!CarData.notifService.value) return
        val urgent = st.serviceList.filter { it.known && (it.overdue || it.soon) }
        if (urgent.isEmpty()) return
        val now = System.currentTimeMillis()
        val fresh = urgent.filter { s ->
            val key = "svcn_" + s.name + (if (s.overdue) "_o" else "_s")
            now - sp.getLong(key, 0L) > 3 * 86_400_000L
        }
        if (fresh.isEmpty()) return
        val ed = sp.edit()
        fresh.forEach { s -> ed.putLong("svcn_" + s.name + (if (s.overdue) "_o" else "_s"), now) }
        ed.apply()
        val first = urgent.first()
        val more = if (urgent.size > 1) " (+${urgent.size - 1})" else ""
        Notifs.service(ctx, if (first.overdue) "Serwis po terminie" else "Zbliża się serwis", "${first.name}: ${first.text}$more", car)
    }

    /**
     * „Auto ruszyło”: raz na jazdę, gdy CAR OS zgłasza jazdę, a telefonu nie ma w aucie
     * (ktoś inny jedzie). Znika samo, gdy auto stanie.
     */
    fun checkLive(ctx: Context) {
        // czuwanie na żywo samo alarmuje (od razu, głośno) – to jest tylko zapas co 15 min
        if (GuardService.running) return
        val sp = CarData.prefs ?: return
        val l = CarData.live.value
        val fresh = l != null && l.moving && System.currentTimeMillis() - l.time < 10 * 60_000L
        if (!fresh) {
            if (sp.getBoolean("live_notified", false)) {
                sp.edit().putBoolean("live_notified", false).apply()
                Notifs.cancelLive(ctx)
            }
            return
        }
        if (sp.getBoolean("live_notified", false)) return
        sp.edit().putBoolean("live_notified", true).apply()
        EventLog.add(EventLog.Cat.CAR, "Auto ruszyło – jedzie ${l!!.speed} km/h (telefonu nie ma w aucie)")
        if (!CarData.notifLive.value || DriveService.running) return
        Notifs.live(ctx, "Auto ruszyło", "Jedzie teraz ${l!!.speed} km/h – dotknij, żeby zobaczyć na mapie, gdzie jest")
    }

    /** Akumulator: powiadomienie o każdym nowym pomiarze „uwaga” / „słaby” z CAR OS (raz na pomiar). */
    fun checkBattery(ctx: Context) {
        val st = CarData.status.value ?: return
        val sp = CarData.prefs ?: return
        checkBatteryFor(ctx, null, st, sp)
    }

    private fun checkBatteryFor(ctx: Context, car: String?, st: CarData.Status, sp: android.content.SharedPreferences) {
        if (!CarData.notifBattery.value) return
        val b = st.bat ?: return
        if (b.level < 1 || System.currentTimeMillis() - b.time > 2 * 86_400_000L) return
        if (sp.getLong("bat_notified", 0L) >= b.time) return
        sp.edit().putLong("bat_notified", b.time).apply()
        Notifs.battery(ctx, if (b.level >= 2) "Słaby akumulator" else "Akumulator – uwaga", b.msg, car)
    }

    /** Szron / mróz: rano o wybranej godzinie (okno 3 h), raz dziennie. */
    fun checkFrost(ctx: Context) {
        if (!CarData.notifFrost.value || Store.spot.value == null || Store.driving.value) return
        val c = Calendar.getInstance()
        val h = c.get(Calendar.HOUR_OF_DAY)
        val from = CarData.frostHour.value
        if (((h - from + 24) % 24) > 2) return
        val day = c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)
        val sp = CarData.prefs ?: return
        if (sp.getInt("frost_day", 0) == day) return
        val w = CarData.weather.value ?: return
        if (System.currentTimeMillis() - w.time > 90 * 60_000) return
        sp.edit().putInt("frost_day", day).apply()
        if (!w.frost) return
        val t = String.format(Lang.locale, "%.0f°C", w.temp)
        Notifs.weather(
            ctx,
            if (w.temp <= 0) "Mróz przy aucie: $t" else "Możliwy szron na aucie ($t)",
            "Szyby mogą być oblodzone – weź skrobaczkę i wyjdź 5–10 minut wcześniej",
        )
    }
}
