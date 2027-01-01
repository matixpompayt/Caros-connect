package pl.mati.carosconnect

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.maplibre.android.geometry.LatLng
import pl.mati.caros.core.Abroad
import pl.mati.caros.core.Countries
import pl.mati.caros.core.Geo
import pl.mati.caros.core.Zones

/**
 * „Za granicą” w „Wyślij do auta”: kraje i strefy ekologiczne na trasie oraz winiety.
 * Winiety są wspólne z CAR OS: zmiana w telefonie idzie od razu do auta („cfg”), a z auta wraca w statusie.
 */
object BorderInfo {
    class Stop(val country: Abroad.Country, val km: Double, val need: Abroad.Need)
    class Info(val stops: List<Stop>, val zones: List<Zones.Entry>)

    /** Kraj → ważna do. */
    val vignettes = MutableStateFlow<Map<String, Long>>(emptyMap())
    val green = MutableStateFlow(false)

    private fun sp() = CarData.prefs

    /** Zmiany z telefonu nowsze niż ostatni status z auta wygrywają; reszta jak w aucie. */
    fun reload() {
        val p = sp() ?: return
        val st = try { JSONObject(p.getString("status", null) ?: "{}") } catch (_: Exception) { JSONObject() }
        val own = try { JSONObject(p.getString("vig_own", null) ?: "{}") } catch (_: Exception) { JSONObject() }
        // status zmieniony w telefonie („czeka na auto”) nie potwierdza winiet
        val t = if (st.optBoolean("pending")) 0L else st.optLong("t")
        val m = HashMap<String, Long>()
        st.optJSONObject("vig")?.let { v -> for (k in v.keys()) m[k] = v.optLong(k) }
        for (k in own.keys()) {
            val o = own.optJSONObject(k) ?: continue
            // starszy CAR OS nie zna winiet – wtedy zostają te z telefonu
            if (st.has("vig") && o.optLong("at") <= t) continue
            val until = o.optLong("u")
            if (until > 0) m[k] = until else m.remove(k)
        }
        vignettes.value = m
        green.value = if (st.has("green") && p.getLong("green_at", 0L) <= t) st.optBoolean("green") else p.getBoolean("green", false)
    }

    /** Winieta ważna do [until] (null – usuń); zapis w telefonie i w aucie. */
    fun set(ctx: Context, iso: String, until: Long?) {
        val p = sp() ?: return
        val own = try { JSONObject(p.getString("vig_own", null) ?: "{}") } catch (_: Exception) { JSONObject() }
        own.put(iso, JSONObject().put("u", until ?: 0L).put("at", System.currentTimeMillis()))
        p.edit().putString("vig_own", own.toString()).apply()
        reload()
        send(ctx, JSONObject().put("vig", JSONObject().put(iso, until ?: 0L)), "Winieta: ${Countries.name(iso)}")
    }

    fun setGreen(ctx: Context, v: Boolean) {
        sp()?.edit()?.putBoolean("green", v)?.putLong("green_at", System.currentTimeMillis())?.apply()
        reload()
        send(ctx, JSONObject().put("green", v), "Zielona plakietka")
    }

    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private fun send(ctx: Context, o: JSONObject, label: String) {
        if (Store.pairing.value == null) return
        val app = ctx.applicationContext
        scope.launch { try { Outbox.sendAsync(app, o.put("type", "cfg"), label) } catch (_: Exception) {} }
    }

    /** Kraj kierowcy (dom z CAR OS) – o nim nic nie przypominamy. */
    private fun home(ctx: Context): String {
        val h = CarData.status.value?.home
        return if (h?.lat != null && h.lon != null) Countries.at(ctx, h.lat, h.lon) ?: "PL" else "PL"
    }

    /** Kraje na trasie; [onZones] woła później, gdy dojdą strefy z internetu. */
    suspend fun compute(ctx: Context, pts: List<LatLng>, onZones: (Info) -> Unit): Info = withContext(Dispatchers.IO) {
        val lats = DoubleArray(pts.size) { pts[it].latitude }
        val lons = DoubleArray(pts.size) { pts[it].longitude }
        val cum = Geo.cumulative(lats, lons)
        val home = home(ctx)
        val stops = Abroad.legs(ctx, lats, lons, cum).filter { it.iso != home }.groupBy { it.iso }.mapNotNull { (iso, l) ->
            val c = Abroad.country(ctx, iso) ?: return@mapNotNull null
            // trasa w telefonie nie mówi, które odcinki to autostrady
            Stop(c, l.sumOf { it.toM - it.fromM } / 1000, Abroad.need(c, l[0], null))
        }
        val info = Info(stops, emptyList())
        scope.launch {
            try {
                Abroad.refresh(ctx)
                val z = Zones.entries(Zones.along(ctx, lats, lons, cum), lats, lons, cum)
                if (z.isNotEmpty()) withContext(Dispatchers.Main) { onZones(Info(stops, z)) }
            } catch (_: Exception) {
            }
        }
        info
    }
}
