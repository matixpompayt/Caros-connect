package pl.mati.carosconnect

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import java.util.Locale

object Notifs {
    const val CH_DRIVE = "drive"
    const val CH_PARK = "park"
    const val CH_SERVICE = "service"
    const val CH_WEATHER = "weather"
    const val CH_METER = "meter"
    const val CH_WORK = "work"
    const val ID_WORK = 6
    const val ID_DRIVE = 1
    const val ID_PARK = 2
    const val ID_SERVICE = 3
    const val ID_WEATHER = 4
    const val ID_METER = 5
    const val CH_BATTERY = "battery"
    const val CH_LIVE = "live"
    const val ID_LIVE = 8
    const val ID_BATTERY = 7
    const val CH_FUEL = "fuel_prices"
    const val ID_FUEL = 9
    const val ID_LASTMILE = 10
    const val ID_SHARE = 11
    const val ID_HOTSPOT = 14
    const val CH_HOTSPOT = "hotspot"

    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CH_DRIVE, Lang.tr("Jazda (śledzenie pozycji)"), NotificationManager.IMPORTANCE_LOW).apply {
                description = Lang.tr("Widoczne, gdy telefon jest połączony z autem")
                setShowBadge(false)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_PARK, Lang.tr("Zaparkowano"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = Lang.tr("Gdzie zostawiłeś auto")
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_SERVICE, Lang.tr("Serwis auta"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = Lang.tr("Przypomnienia z CAR OS: olej, przegląd, ubezpieczenie…")
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_WEATHER, Lang.tr("Mróz i szron"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = Lang.tr("Poranne ostrzeżenie o oblodzonych szybach")
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_WORK, Lang.tr("Przed pracą"), NotificationManager.IMPORTANCE_HIGH).apply {
                description = Lang.tr("Przypomnienie przed zmianą z grafiku w CAR OS i o godzinie wyjazdu")
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_LIVE, Lang.tr("Auto ruszyło"), NotificationManager.IMPORTANCE_HIGH).apply {
                description = Lang.tr("Gdy ktoś jedzie Twoim autem (pozycja z CAR OS)")
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_BATTERY, Lang.tr("Akumulator"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = Lang.tr("Ostrzeżenie z CAR OS o słabym akumulatorze lub ładowaniu")
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_FUEL, Lang.tr("Ceny paliw na jutro"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = Lang.tr("Gdy pojawi się obwieszczenie z maksymalnymi cenami paliw na następny dzień")
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_METER, Lang.tr("Płatne parkowanie"), NotificationManager.IMPORTANCE_HIGH).apply {
                description = Lang.tr("Koniec opłaconego czasu parkowania")
                enableVibration(true)
            },
        )
    }

    /** Hotspot dla radia: gdy nie dał się włączyć – dotknięcie otwiera ustawienia hotspotu ([app] – aplikację). */
    fun hotspot(ctx: Context, title: String, text: String, app: Boolean = false) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CH_HOTSPOT, Lang.tr("Hotspot dla radia"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = Lang.tr("Gdy hotspot nie włączył się sam")
            },
        )
        val tap = if (app) openApp(ctx) else PendingIntent.getActivity(ctx, 5, Hotspot.settingsIntent(ctx), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(ctx, CH_HOTSPOT)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(Lang.tr(title))
            .setContentText(Lang.tr(text))
            .setStyle(Notification.BigTextStyle().bigText(Lang.tr(text)))
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
        try { nm.notify(ID_HOTSPOT, n) } catch (_: SecurityException) {}
    }

    internal fun openApp(ctx: Context, car: String? = null): PendingIntent = PendingIntent.getActivity(
        ctx, if (car == null) 0 else 400 + Garage.index(car),
        Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .apply { if (car != null) putExtra("car", car) },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Osobny numer powiadomienia dla każdego auta (drugie auto nie zastąpi pierwszego). */
    fun carId(base: Int, car: String?): Int = if (car == null || car == Garage.FIRST) base else base + 1000 * (Garage.index(car) + 1)

    fun walkIntent(s: Store.Spot): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(String.format(Locale.US, "google.navigation:q=%.6f,%.6f&mode=w", s.lat, s.lon)))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun driving(ctx: Context): Notification {
        channels(ctx)
        val car = Store.carName.value ?: "autem"
        return Notification.Builder(ctx, CH_DRIVE)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle(Lang.tr("Połączono z $car"))
            .setContentText(Lang.tr("Zapamiętam, gdzie zaparkujesz"))
            .setContentIntent(openApp(ctx))
            .setOngoing(true)
            .apply { if (Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE) }
            .build()
    }

    fun cancel(ctx: Context, id: Int) {
        try { ctx.getSystemService(NotificationManager::class.java)?.cancel(id) } catch (_: Exception) {}
    }

    /** Ostatnia mila: „Do celu pieszo” z przyciskiem prowadzenia. */
    fun lastMile(ctx: Context, o: LastMile.Offer) {
        channels(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val walk = PendingIntent.getActivity(ctx, 3, WalkNav.destIntent(ctx, o.name, o.lat, o.lon), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(ctx, CH_PARK)
            .setSmallIcon(android.R.drawable.ic_dialog_map)
            .setContentTitle(Lang.tr("Do celu pieszo: ${o.name}"))
            .setContentText(Lang.tr("${WalkNav.distText(o.meters.toDouble())} od auta · ok. ${LastMile.minutes(o.meters)} min – poprowadzę chodnikami"))
            .setContentIntent(walk)
            .setAutoCancel(true)
            .addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?, Lang.tr("Prowadź pieszo"), walk).build())
            .build()
        try { nm.notify(ID_LASTMILE, n) } catch (_: SecurityException) {}
    }

    /** Jazda na żywo włączona w radiu – link do wysłania bliskim. */
    fun shareLink(ctx: Context, link: String, text: String) {
        channels(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val send = PendingIntent.getActivity(ctx, 4, TripShare.chooser(link), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(ctx, CH_LIVE)
            .setSmallIcon(android.R.drawable.ic_menu_share)
            .setContentTitle(Lang.tr("Jazda na żywo – link gotowy"))
            .setContentText(Lang.tr(text))
            .setContentIntent(send)
            .setAutoCancel(true)
            .addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?, Lang.tr("Wyślij link"), send).build())
            .build()
        try { nm.notify(ID_SHARE, n) } catch (_: SecurityException) {}
    }

    fun parked(ctx: Context, s: Store.Spot) {
        channels(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val walk = PendingIntent.getActivity(ctx, 1, WalkNav.intent(ctx), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(ctx, CH_PARK)
            .setSmallIcon(android.R.drawable.ic_dialog_map)
            .setContentTitle(Lang.tr("Zaparkowano"))
            .setContentText(Lang.tr(s.address ?: s.coords))
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?, Lang.tr("Prowadź do auta"), walk).build())
            .build()
        try { nm.notify(ID_PARK, n) } catch (_: SecurityException) {}
    }

    private fun simple(ctx: Context, ch: String, id: Int, icon: Int, title: String, text: String, car: String? = null) {
        channels(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        // przy kilku autach – z nazwą auta, a dotknięcie wybiera to auto
        val t = if (car != null && Garage.cars.value.size > 1) "${Garage.label(ctx, car)}: $title" else title
        val n = Notification.Builder(ctx, ch)
            .setSmallIcon(icon)
            .setContentTitle(Lang.tr(t))
            .setContentText(Lang.tr(text))
            .setStyle(Notification.BigTextStyle().bigText(Lang.tr(text)))
            .setContentIntent(openApp(ctx, car))
            .setAutoCancel(true)
            .build()
        try { nm.notify(carId(id, car), n) } catch (_: SecurityException) {}
    }

    fun service(ctx: Context, title: String, text: String, car: String? = null) =
        simple(ctx, CH_SERVICE, ID_SERVICE, android.R.drawable.ic_dialog_info, title, text, car)

    fun weather(ctx: Context, title: String, text: String) =
        simple(ctx, CH_WEATHER, ID_WEATHER, android.R.drawable.ic_dialog_alert, title, text)

    fun work(ctx: Context, title: String, text: String) =
        simple(ctx, CH_WORK, ID_WORK, android.R.drawable.ic_lock_idle_alarm, title, text)

    fun live(ctx: Context, title: String, text: String) =
        simple(ctx, CH_LIVE, ID_LIVE, android.R.drawable.ic_dialog_map, title, text)

    fun cancelLive(ctx: Context) {
        try { ctx.getSystemService(NotificationManager::class.java)?.cancel(ID_LIVE) } catch (_: Exception) {}
    }

    fun battery(ctx: Context, title: String, text: String, car: String? = null) =
        simple(ctx, CH_BATTERY, ID_BATTERY, android.R.drawable.ic_dialog_alert, title, text, car)

    fun fuel(ctx: Context, title: String, text: String) =
        simple(ctx, CH_FUEL, ID_FUEL, android.R.drawable.ic_dialog_info, title, text)

    fun meter(ctx: Context, title: String, text: String) =
        simple(ctx, CH_METER, ID_METER, android.R.drawable.ic_lock_idle_alarm, title, text)
}
