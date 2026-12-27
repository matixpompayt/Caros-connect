package pl.mati.carosconnect

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Nagrania z CAR OS ADAS wysłane z radia na telefon. Radio udostępnia plik w sieci hotspotu telefonu (HTTP, losowy token,
 * 30 min), a adres przychodzi przez szyfrowany przekaźnik ([pl.mati.caros.core.Proto.Msg.CLIP]). Telefon pobiera
 * plik prosto z radia – bez chmury i bez zużycia danych komórkowych – i zapisuje w galerii (Filmy/CarOS).
 */
object Clips {

    enum class St { WAIT, LOADING, DONE, FAILED }

    data class Clip(
        val id: String, val name: String, val size: Long, val t: Long, val urls: List<String>, val until: Long,
        val st: St = St.WAIT, val got: Long = 0L, val uri: String? = null, val err: String? = null,
    ) {
        val expired get() = System.currentTimeMillis() > until
        fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("size", size).put("t", t)
            .put("urls", JSONArray(urls)).put("until", until).put("st", st.name).put("got", got).put("uri", uri ?: "").put("err", err ?: "")

        companion object {
            fun from(o: JSONObject): Clip? {
                val id = o.optString("id").takeIf { it.matches(Regex("[0-9a-f]{32}")) } ?: return null
                val a = o.optJSONArray("urls") ?: return null
                val urls = (0 until a.length()).map { a.optString(it) }.filter { LOCAL_URL.matches(it) }
                if (urls.isEmpty()) return null
                return Clip(
                    id, o.optString("name").replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "nagranie.mp4" }, o.optLong("size"),
                    o.optLong("t"), urls, o.optLong("until"),
                    runCatching { St.valueOf(o.optString("st")) }.getOrDefault(St.WAIT), o.optLong("got"),
                    o.optString("uri").ifBlank { null }, o.optString("err").ifBlank { null },
                )
            }
        }
    }

    /** tylko adresy w sieci lokalnej (hotspot) */
    private val LOCAL_URL = Regex("^http://(10\\.|192\\.168\\.|172\\.(1[6-9]|2\\d|3[01])\\.)[0-9.]+:[0-9]+/c/[0-9a-f]{32}$")

    val list = MutableStateFlow<List<Clip>>(emptyList())
    private var loaded = false

    private fun sp(ctx: Context) = ctx.getSharedPreferences("clips", Context.MODE_PRIVATE)

    @Synchronized
    fun init(ctx: Context) {
        if (loaded) return
        loaded = true
        val a = try { JSONArray(sp(ctx).getString("list", "[]")) } catch (_: Exception) { JSONArray() }
        list.value = (0 until a.length()).mapNotNull { Clip.from(a.getJSONObject(it)) }
            // przerwane pobieranie (aplikacja zamknięta) – do ponowienia
            .map { if (it.st == St.LOADING) it.copy(st = St.FAILED, err = "Przerwano") else it }
    }

    @Synchronized
    private fun update(ctx: Context, id: String, f: (Clip) -> Clip) {
        list.value = list.value.map { if (it.id == id) f(it) else it }
        save(ctx)
    }

    @Synchronized
    private fun save(ctx: Context) {
        sp(ctx).edit().putString("list", JSONArray(list.value.take(30).map { it.toJson() }).toString()).apply()
    }

    /** nowe oferty z przekaźnika → lista + pobieranie od razu (użytkownik sam kliknął „wyślij” w radiu) */
    fun offer(ctx: Context, offers: List<JSONObject>) {
        init(ctx)
        val known = list.value.map { it.id }.toSet()
        val fresh = offers.mapNotNull { Clip.from(it) }.filter { it.id !in known && !it.expired }.distinctBy { it.id }
        if (fresh.isEmpty()) return
        synchronized(this) {
            list.value = (fresh.sortedByDescending { it.t } + list.value).take(30)
            save(ctx)
        }
        fresh.forEach { download(ctx, it.id) }
    }

    fun download(ctx: Context, id: String) {
        update(ctx, id) { it.copy(st = St.WAIT, err = null) }
        val req = OneTimeWorkRequestBuilder<ClipWorker>().setInputData(workDataOf("id" to id)).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("clip-$id", ExistingWorkPolicy.KEEP, req)
    }

    fun fail(ctx: Context, id: String, err: String) = update(ctx, id) { it.copy(st = St.FAILED, err = err) }

    fun remove(ctx: Context, id: String) {
        WorkManager.getInstance(ctx).cancelUniqueWork("clip-$id")
        partFile(ctx, id).delete()
        synchronized(this) { list.value = list.value.filter { it.id != id }; save(ctx) }
    }

    fun partFile(ctx: Context, id: String) = File(File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "clips").apply { mkdirs() }, "$id.part")

    /** „17.12.2026 17:25” z nazwy pliku ADAS (2026_12_17_17_25_03.mp4) albo z czasu */
    fun pretty(c: Clip): String {
        val m = Regex("(20\\d\\d)_(\\d\\d)_(\\d\\d)_(\\d\\d)_(\\d\\d)").find(c.name)
        return if (m != null) { val (y, mo, d, h, mi) = m.destructured; "$d.$mo.$y $h:$mi" }
        else SimpleDateFormat("dd.MM.yyyy HH:mm", Lang.locale).format(Date(c.t))
    }

    fun mb(b: Long) = String.format(Lang.locale, "%.0f MB", b / 1e6)

    // ---------------------------------------------------------------- pobieranie

    /** pobiera plik z radia (wznawia), zapisuje w galerii; postęp w liście i w powiadomieniu */
    suspend fun fetch(ctx: Context, id: String, progress: suspend (Int) -> Unit): String? = withContext(Dispatchers.IO) {
        init(ctx)
        val c = list.value.firstOrNull { it.id == id } ?: return@withContext "Brak nagrania"
        if (c.st == St.DONE) return@withContext null
        if (c.expired) return@withContext "Link wygasł – wyślij nagranie z radia jeszcze raz"
        update(ctx, id) { it.copy(st = St.LOADING, err = null) }
        // który adres radia odpowiada (radio może mieć kilka sieci)
        val url = c.urls.firstOrNull { u -> reachable(u.replace("/c/", "/p/")) }
            ?: return@withContext "Nie widzę radia. Włącz hotspot w telefonie, połącz z nim radio i spróbuj ponownie."
        val part = partFile(ctx, id)
        var have = if (part.exists()) part.length() else 0L
        var tries = 0
        while (true) {
            try {
                val con = URL(url).openConnection() as HttpURLConnection
                con.connectTimeout = 5000
                con.readTimeout = 20_000
                if (have > 0) con.setRequestProperty("Range", "bytes=$have-")
                val code = con.responseCode
                if (code == 404) return@withContext "Link wygasł – wyślij nagranie z radia jeszcze raz"
                if (code != 200 && code != 206) throw IOException("HTTP $code")
                if (code == 200) have = 0L
                val total = if (c.size > 0) c.size else have + con.contentLengthLong
                con.inputStream.use { inp ->
                    FileOutputStream(part, have > 0).use { out ->
                        val buf = ByteArray(128 * 1024)
                        var last = 0L
                        while (true) {
                            val r = inp.read(buf)
                            if (r < 0) break
                            out.write(buf, 0, r)
                            have += r
                            val now = System.currentTimeMillis()
                            if (now - last > 700) {
                                last = now
                                val got = have
                                update(ctx, id) { it.copy(got = got) }
                                progress((got * 100 / maxOf(1L, total)).toInt())
                            }
                        }
                    }
                }
                con.disconnect()
                if (c.size > 0 && have < c.size) throw IOException("Przerwane ($have z ${c.size})")
                break
            } catch (e: Exception) {
                if (++tries >= 6) return@withContext "Przerwane pobieranie: ${e.message ?: e.javaClass.simpleName}"
                Thread.sleep(2500)
            }
        }
        val uri = try { toGallery(ctx, part, c.name) } catch (e: Exception) {
            return@withContext "Nie mogę zapisać w galerii: ${e.message}"
        }
        part.delete()
        update(ctx, id) { it.copy(st = St.DONE, got = c.size, uri = uri.toString(), err = null) }
        null
    }

    private fun reachable(u: String): Boolean = try {
        val con = URL(u).openConnection() as HttpURLConnection
        con.connectTimeout = 3000; con.readTimeout = 3000
        val ok = con.responseCode == 200
        con.disconnect(); ok
    } catch (_: Exception) { false }

    /** do galerii: Filmy/CarOS (Android 10+) albo folder aplikacji (starsze) */
    private fun toGallery(ctx: Context, f: File, name: String): Uri {
        if (Build.VERSION.SDK_INT >= 29) {
            val v = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/CarOS")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val r = ctx.contentResolver
            val uri = r.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v) ?: throw IOException("MediaStore")
            r.openOutputStream(uri)?.use { o -> f.inputStream().use { it.copyTo(o, 256 * 1024) } } ?: throw IOException("zapis")
            r.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            return uri
        }
        val dir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "CarOS").apply { mkdirs() }
        val dst = File(dir, name)
        if (!f.renameTo(dst)) { f.copyTo(dst, true) }
        android.media.MediaScannerConnection.scanFile(ctx, arrayOf(dst.path), arrayOf("video/mp4"), null)
        return FileProvider.getUriForFile(ctx, ctx.packageName + ".files", dst)
    }

    fun viewIntent(c: Clip): Intent? = c.uri?.let {
        Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(it), "video/mp4")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun shareIntent(c: Clip): Intent? = c.uri?.let {
        Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, Uri.parse(it))
                .putExtra(Intent.EXTRA_SUBJECT, Lang.tr("Nagranie z auta – ${pretty(c)}")).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            Lang.tr("Udostępnij nagranie"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    // ---------------------------------------------------------------- powiadomienia

    const val CH = "clips"
    private const val ID_PROGRESS = 2400

    fun channel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CH) == null) {
            nm.createNotificationChannel(NotificationChannel(CH, Lang.tr("Nagrania z auta"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = Lang.tr("Pobieranie nagrań z kamery (CAR OS ADAS) prosto z radia")
            })
        }
    }

    fun progressNotif(ctx: Context, c: Clip?, pct: Int): Notification {
        channel(ctx)
        return Notification.Builder(ctx, CH)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(Lang.tr("Pobieram nagranie z auta"))
            .setContentText(Lang.tr(if (c != null) "${pretty(c)} · $pct%" else "$pct%"))
            .setProgress(100, pct.coerceIn(0, 100), pct < 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    fun doneNotif(ctx: Context, c: Clip, err: String?) {
        channel(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val open = if (err == null) viewIntent(c) else Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pi = PendingIntent.getActivity(ctx, c.id.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(ctx, CH)
            .setSmallIcon(if (err == null) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error)
            .setContentTitle(Lang.tr(if (err == null) "Nagranie z auta pobrane" else "Nie pobrano nagrania z auta"))
            .setContentText(Lang.tr(if (err == null) "${pretty(c)} · w galerii (Filmy/CarOS)" else err))
            .setStyle(Notification.BigTextStyle().bigText(Lang.tr(if (err == null) "${pretty(c)} · ${mb(c.size)} · w galerii (Filmy/CarOS). Dotknij, żeby obejrzeć." else err)))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        try { nm.notify(ID_PROGRESS + 1 + (c.id.hashCode() and 0xFF), n) } catch (_: SecurityException) {}
    }
}

/** Pobieranie jednego nagrania w tle (usługa na pierwszym planie z postępem). */
class ClipWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    private val id get() = inputData.getString("id") ?: ""

    private fun fg(pct: Int): ForegroundInfo {
        val c = Clips.list.value.firstOrNull { it.id == id }
        val n = Clips.progressNotif(applicationContext, c, pct)
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(2400, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else ForegroundInfo(2400, n)
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = fg(0)

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        Clips.init(ctx)
        if (!BuildConfig.PLAY) try { setForeground(fg(0)) } catch (_: Exception) {}
        val err = try {
            Clips.fetch(ctx, id) { pct -> if (!BuildConfig.PLAY) try { setForeground(fg(pct)) } catch (_: Exception) {} }
        } catch (e: Exception) { e.message ?: "Błąd" }
        val c = Clips.list.value.firstOrNull { it.id == id }
        if (err != null) Clips.fail(ctx, id, err)
        if (c != null) Clips.doneNotif(ctx, c, err)
        return Result.success()
    }
}

/** Karta „Nagrania z auta” (zakładka Auto) – widoczna, gdy radio coś wysłało. */
@Composable
fun CarClipsCard() {
    val ctx = LocalContext.current
    Clips.init(ctx)
    val items by Clips.list.collectAsState()
    if (items.isEmpty()) return
    Label("Nagrania z auta", Modifier.padding(top = 6.dp))
    Card {
        items.take(6).forEach { c ->
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(Clips.pretty(c), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
                        Text(
                            when (c.st) {
                                Clips.St.DONE -> "${Clips.mb(c.size)} · w galerii (Filmy/CarOS)"
                                Clips.St.LOADING -> "Pobieram z radia… ${Clips.mb(c.got)} z ${Clips.mb(c.size)}"
                                Clips.St.WAIT -> if (c.expired) "Link wygasł – wyślij z radia jeszcze raz" else "Czeka na pobranie · ${Clips.mb(c.size)}"
                                Clips.St.FAILED -> c.err ?: "Nie pobrano"
                            },
                            fontSize = 13.sp, color = if (c.st == Clips.St.FAILED) C.Orange else C.Muted,
                        )
                    }
                    when (c.st) {
                        Clips.St.DONE -> {
                            IconButton({ Clips.viewIntent(c)?.let { runCatching { ctx.startActivity(it) } } }) { Icon(Icons.Rounded.PlayArrow, "Obejrzyj", tint = C.Accent) }
                            IconButton({ Clips.shareIntent(c)?.let { runCatching { ctx.startActivity(it) } } }) { Icon(Icons.Rounded.Share, "Udostępnij", tint = C.Accent) }
                        }
                        Clips.St.FAILED, Clips.St.WAIT -> if (!c.expired) {
                            IconButton({ Clips.download(ctx, c.id) }) { Icon(Icons.Rounded.Download, "Pobierz", tint = C.Accent) }
                        }
                        else -> {}
                    }
                    if (c.st != Clips.St.LOADING) IconButton({ Clips.remove(ctx, c.id) }) { Icon(Icons.Rounded.Close, "Usuń z listy", tint = C.Muted) }
                }
                if (c.st == Clips.St.LOADING && c.size > 0) {
                    LinearProgressIndicator(progress = { (c.got.toFloat() / c.size).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(top = 4.dp), color = C.Accent)
                }
            }
        }
        Text("Pobierane prosto z radia przez hotspot telefonu – bez internetu i chmury.", fontSize = 12.sp, color = C.Muted)
    }
}
