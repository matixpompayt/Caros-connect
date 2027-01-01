package pl.mati.carosconnect

import android.annotation.SuppressLint
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * Działa, gdy telefon jest połączony z radiem w aucie: trzyma świeżą pozycję GPS.
 * Po rozłączeniu Bluetooth (zgaszenie auta) zapisuje miejsce parkowania i się wyłącza.
 */
class DriveService : Service(), LocationListener {

    companion object {
        private const val TAG = "CarOsConnect"
        const val ACTION_GONE = "pl.mati.carosconnect.CAR_GONE"

        @Volatile
        var running = false
            private set

        /** Prędkość z GPS telefonu w czasie jazdy (km/h) – np. śnieg „na szybę”. */
        @Volatile
        var speedKmh = 0
            private set

        /** Zwraca false, gdy system nie pozwolił uruchomić usługi w tle. */
        fun start(ctx: Context): Boolean = try {
            ContextCompat.startForegroundService(ctx, Intent(ctx, DriveService::class.java))
            true
        } catch (e: Exception) {
            Log.w(TAG, "Nie mogę uruchomić usługi: $e")
            Store.log(ctx, "System nie pozwolił uruchomić usługi jazdy (${e.javaClass.simpleName}) – miejsce zapisze się awaryjnie")
            false
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var last: Location? = null
    private var parking = false
    private var lm: LocationManager? = null
    private var alarms: CarAlarmInbox.Feed? = null

    private val btReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    @Suppress("DEPRECATION")
                    val d: BluetoothDevice? = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    if (Store.isCar(d?.address)) carGone("rozłączono z radiem")
                }
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val st = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)
                    if (st == BluetoothAdapter.STATE_TURNING_OFF || st == BluetoothAdapter.STATE_OFF) carGone("wyłączony Bluetooth")
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(Notifs.ID_DRIVE, Notifs.driving(this), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(Notifs.ID_DRIVE, Notifs.driving(this))
            }
        } catch (e: Exception) {
            Log.w(TAG, "startForeground: $e")
            Store.log(this, "Usługa jazdy zablokowana przez system (${e.javaClass.simpleName}) – sprawdź lokalizację „Zawsze”")
            stopSelf()
            return
        }
        Store.log(this, "Połączono z radiem – śledzę pozycję do zapisu parkowania")
        // zima: „Uwaga, ślisko” na początek jazdy (≤ 4 °C przy aucie)
        if (Store.iceWarn.value) Winter.carTemp()?.takeIf { it <= 4 }?.let { t ->
            Notifs.weather(this, "Uwaga, ślisko!", "Przy aucie $t °C – na drodze może być lód. Jedź ostrożnie.")
        }
        running = true
        Store.driving.value = true
        Store.linked.value = true
        Hotspot.onLinked(this)
        Guard.sync(this)
        ContextCompat.registerReceiver(
            this, btReceiver,
            IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
                addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            },
            ContextCompat.RECEIVER_EXPORTED,
        )
        startUpdates()
        CarData.init(this)
        alarms = CarAlarmInbox.Feed(applicationContext).also { it.start() }
        handler.postDelayed(watchdog, 90_000)
    }

    /**
     * Zabezpieczenie: gdyby rozłączenie Bluetooth nie dotarło (telefon uśpiony, błąd systemu),
     * co minutę sprawdzamy, czy radio dalej jest połączone. Dwa razy nie → koniec jazdy, GPS wyłączony.
     */
    private var misses = 0
    private val watchdog = object : Runnable {
        override fun run() {
            if (parking || done) return
            when (carConnected()) {
                false -> misses++
                true -> misses = 0
                null -> Unit
            }
            if (misses >= 2) carGone("radio niepołączone od 2 min") else handler.postDelayed(this, 60_000)
        }
    }

    @SuppressLint("MissingPermission")
    private fun carConnected(): Boolean? {
        val mac = Store.carMac.value ?: return null
        return try {
            val d = getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices
                ?.firstOrNull { it.address.equals(mac, true) } ?: return false
            BluetoothDevice::class.java.getMethod("isConnected").invoke(d) as? Boolean
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    private fun startUpdates() {
        val m = getSystemService(LocationManager::class.java) ?: return
        lm = m
        last = Locator.lastKnown(this)
        // w czasie jazdy wystarczy co 5 s / 10 m (ostatnia pozycja = miejsce parkowania)
        for ((p, ms, m10) in listOf(Triple(LocationManager.GPS_PROVIDER, 5000L, 10f), Triple(LocationManager.NETWORK_PROVIDER, 20_000L, 25f))) {
            try {
                if (m.isProviderEnabled(p)) m.requestLocationUpdates(p, ms, m10, this, Looper.getMainLooper())
            } catch (e: Exception) {
                Log.w(TAG, "requestLocationUpdates($p): $e")
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_GONE) carGone("zgłoszenie rozłączenia")
        return START_NOT_STICKY
    }

    override fun onLocationChanged(l: Location) {
        if (l.provider == LocationManager.GPS_PROVIDER) speedKmh = if (l.hasSpeed()) (l.speed * 3.6f).toInt() else 0
        val prev = last
        // GPS ma pierwszeństwo przed siecią; sieć tylko gdy brak świeżego GPS
        if (prev == null || l.provider == LocationManager.GPS_PROVIDER || l.time - prev.time > 20_000 || l.accuracy < prev.accuracy) {
            last = l
        }
        if (parking && l.provider == LocationManager.GPS_PROVIDER && l.accuracy <= 25f) finish(l)
    }

    /** Auto zgaszone (Bluetooth rozłączony): zapisz miejsce. */
    private fun carGone(why: String) {
        if (parking) return
        parking = true
        Store.linked.value = false
        Hotspot.onGone(this)
        Store.log(this, "Koniec jazdy: $why")
        val l = last
        val fresh = l != null && System.currentTimeMillis() - l.time < 30_000 && l.accuracy <= 35f
        if (fresh) {
            finish(l!!)
        } else {
            // czekaj chwilę na dobry odczyt GPS, potem weź najlepsze, co jest
            handler.postDelayed({ finish(last) }, 40_000)
        }
    }

    private var done = false

    private fun finish(l0: Location?) {
        if (done) return
        done = true
        handler.removeCallbacksAndMessages(null)
        // bez świeżego GPS: ostatnia znana pozycja telefonu (do 10 min) – lepsze to niż nic
        val l = l0 ?: Locator.lastKnown(this)?.takeIf { System.currentTimeMillis() - it.time < 10 * 60_000L }
        if (l != null) {
            Store.saveSpot(this, Store.Spot(l.latitude, l.longitude, System.currentTimeMillis(), l.accuracy))
            Store.log(this, "Zapisano miejsce parkowania (dokładność ${l.accuracy.toInt()} m, ${l.provider})")
        } else {
            Store.log(this, "Brak pozycji GPS – miejsce weźmie się z radia przy następnym odświeżeniu")
        }
        // po zaparkowaniu czuwanie (włączane, póki usługa jazdy jeszcze działa – system na to pozwala)
        Guard.sync(this, leftCar = true)
        stopSelf()
    }

    override fun onDestroy() {
        running = false
        speedKmh = 0
        alarms?.stop()
        Store.driving.value = false
        handler.removeCallbacksAndMessages(null)
        try { lm?.removeUpdates(this) } catch (_: Exception) {}
        try { unregisterReceiver(btReceiver) } catch (_: Exception) {}
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
}
