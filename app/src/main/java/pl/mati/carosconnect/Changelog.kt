package pl.mati.carosconnect

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Lista zmian (assets/changelog.txt – dołączona do aplikacji, działa bez internetu)
 * i okno „Co nowego” pokazywane raz po aktualizacji.
 * Wersja z Google Play ma własną historię (src/play/assets/changelog.txt): bez bet, w dwóch językach,
 * a nowości liczy po numerze wersji (2.0.5), nie po numerze builda.
 */
object Changelog {

    data class Entry(
        val version: String, val date: String?, val title: String?, val points: List<String>,
        val titleEn: String? = null, val pointsEn: List<String> = emptyList(),
    ) {
        /** Tekst w języku aplikacji; historia z tłumaczeniem omija słownik. */
        val shownTitle: String? get() = if (Lang.en && titleEn != null) Lang.raw(titleEn) else title
        val shownPoints: List<String> get() = if (Lang.en && pointsEn.size == points.size) pointsEn.map { Lang.raw(it) ?: it } else points
    }

    val entries = MutableStateFlow<List<Entry>>(emptyList())

    /** Nowości do pokazania: karty i cała historia; [fresh] pierwszych wpisów doszło od ostatnio widzianej wersji. [browse] = otwarte z Ustawień. */
    data class News(val highlights: List<Highlights.Item>, val entries: List<Entry>, val fresh: Int = entries.size, val browse: Boolean = false)

    val whatsNew = MutableStateFlow<News?>(null)

    private var sp: SharedPreferences? = null

    fun init(ctx: Context) {
        if (sp != null) return
        val p = ctx.getSharedPreferences("changelog", Context.MODE_PRIVATE)
        sp = p
        val text = try { ctx.assets.open("changelog.txt").bufferedReader().use { it.readText() } } catch (_: Exception) { "" }
        val list = parse(text).filter { it.version != "next" }
        entries.value = list
        val seen = p.getInt("seen_code", 0)
        if (seen == 0) {
            // pierwsza instalacja – bez okna, od teraz pokazujemy nowości po aktualizacjach
            markSeen()
        } else if (BuildConfig.PLAY) {
            // 2.0 nie zapisywała numeru wersji, tylko numer builda
            val ver = p.getString("seen_ver", null) ?: "2.0"
            if (!newer(BuildConfig.VERSION_NAME, ver)) return
            val fresh = list.count { newer(it.version, ver) }
            val cards = Highlights.sinceVersion(ver)
            if (cards.isEmpty() && fresh == 0) markSeen() else whatsNew.value = News(cards, list, fresh)
        } else if (BuildConfig.VERSION_CODE > seen) {
            // pierwszy raz w nowym wyglądzie: karty z ostatnich wersji, bo nikt ich jeszcze tak nie widział
            val cards = if (p.getBoolean("cards", false) || seen < 100_000) Highlights.since(seen) else Highlights.ALL.take(3)
            val fresh = entriesSince(list, seen).size
            if (cards.isEmpty() && fresh == 0) markSeen() else whatsNew.value = News(cards, list, fresh)
        }
    }

    /** 2.0.10 > 2.0.5 > 2.0 */
    internal fun newer(a: String, b: String): Boolean {
        fun n(v: String) = v.substringBefore('–').split('.').map { it.toIntOrNull() ?: 0 }
        val x = n(a); val y = n(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }

    /** Wpisy nowsze niż wersja o kodzie [seen]; numer bety i versionCode rosną razem, więc różnica jest stała. */
    private fun entriesSince(list: List<Entry>, seen: Int): List<Entry> {
        fun beta(v: String) = Regex("""-beta\.(\d+)$""").find(v)?.groupValues?.get(1)?.toIntOrNull()
        val mine = beta(BuildConfig.VERSION_NAME)
        val out = if (mine != null) list.filter { e -> beta(e.version)?.let { it > mine - (BuildConfig.VERSION_CODE - seen) } == true } else emptyList()
        return out.ifEmpty { list.take(1) }
    }

    /** Ustawienia → Co nowego: wszystkie karty i cała historia. */
    fun showAll() { whatsNew.value = News(Highlights.ALL, entries.value, fresh = 0, browse = true) }

    fun markSeen() {
        whatsNew.value = null
        sp?.edit()?.putInt("seen_code", BuildConfig.VERSION_CODE)?.putString("seen_ver", BuildConfig.VERSION_NAME)?.putBoolean("cards", true)?.apply()
    }

    /** „## 1.12 · 2026-11-01”, potem tytuł i punkty „- …”, każda linia może mieć tłumaczenie: „polski ¦ angielski”. Linie z # (komentarze) pomijane. */
    fun parse(text: String): List<Entry> {
        val out = ArrayList<Entry>()
        var ver: String? = null
        var date: String? = null
        var title: String? = null
        var titleEn: String? = null
        val points = ArrayList<String>()
        val pointsEn = ArrayList<String>()
        fun flush() {
            val v = ver ?: return
            out += Entry(v, date, title, points.toList(), titleEn, pointsEn.toList())
        }
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.startsWith("## ")) {
                flush()
                val h = line.removePrefix("## ").split("·").map { it.trim() }
                ver = h[0]
                date = h.getOrNull(1)?.ifBlank { null }
                title = null
                titleEn = null
                points.clear()
                pointsEn.clear()
                continue
            }
            if (line.isBlank() || line.startsWith("#") || ver == null) continue
            val pl = line.substringBefore(" ¦ ")
            val en = line.substringAfter(" ¦ ", "").ifBlank { null }
            val point = pl.startsWith("- ") || pl.startsWith("• ")
            if (!point && title == null) {
                title = pl
                titleEn = en
            } else {
                points += if (point) pl.drop(2).trim() else pl
                if (en != null) pointsEn += en
            }
        }
        flush()
        return out
    }

    /** Opis wydania z GitHub (tytuł + punkty) bez stopek commitów. */
    fun fromBody(version: String, body: String): Entry? {
        val lines = body.lines().map { it.trim() }.filter {
            it.isNotBlank() && !it.startsWith("Co-Authored-By") && !it.startsWith("Claude-Session") &&
                !it.startsWith("🤖") && !it.startsWith("https://claude.ai")
        }
        if (lines.isEmpty()) return null
        return parse("## $version\n" + lines.joinToString("\n")).firstOrNull()
    }
}
