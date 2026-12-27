package pl.mati.carosconnect

import pl.mati.caros.core.StationPrices
import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import android.widget.Toast
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class Perms(
    val bt: Boolean = true,
    val loc: Boolean = true,
    val bgLoc: Boolean = true,
    val notif: Boolean = true,
    val battery: Boolean = true,
) {
    val allOk get() = bt && loc && bgLoc && notif && battery
}

interface Actions {
    fun requestBt()
    fun requestLoc()
    fun requestBgLoc()
    fun requestNotif()
    fun requestBattery()
    fun openAutostart()
    fun pairedDevices(): List<Pair<String, String>>
    fun refresh()
    fun scanQr()
    fun refreshFromCar()
    /** Pełne odświeżenie (pociągnięcie w dół). Zwraca krótki komunikat dla użytkownika. */
    suspend fun syncNow(): String
    /** Kolejne auto: nowe, puste auto + skanowanie kodu QR z jego radia. */
    fun addCar() {}
}

class MainActivity : ComponentActivity(), Actions {

    private val perms = mutableStateOf(Perms())

    private val single = registerForActivityResult(ActivityResultContracts.RequestPermission()) { refresh(); matchCarByName() }
    private val multi = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh() }
    private val scanner = registerForActivityResult(ScanContract()) { r -> onScanned(r.contents) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        Events.start(EventsHost(this))
        Changelog.init(this)
        RadioReport.init(this)
        Notifs.channels(this)
        org.maplibre.android.MapLibre.getInstance(this)
        CarData.init(this)
        Welcome.init(this)
        LiveFeed.init(this)
        TripPlan.load(this)
        CarMapStyle.init(this)
        FuelPrices.init(this)
        StationPrices.init(this)
        GlassTheme.init(this)
        Outbox.init(this)
        LookSync.init(this)
        LastMile.init(this)
        SyncWorker.schedule(this)
        Guard.channels(this)
        if (savedInstanceState == null) { carFrom(intent); handleShare(intent); openTabFrom(intent); walkFrom(intent); widgetActionFrom(intent); guardFrom(intent) }
        setContent {
            // zima: podgląd dotyku na całym ekranie (ścieranie szronu palcem), bez zabierania go aplikacji
            androidx.compose.material3.ProvideTextStyle(androidx.compose.ui.text.TextStyle(fontFamily = AppFont)) {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.frostWipe()) {
                ParkApp(perms.value, this@MainActivity)
                // zima: szron w rogach (mróz), lampki u góry, petardy i fajerwerki w Nowy Rok, śnieg nad wszystkim
                WeatherFxOverlay()
                // eventy: spadające emoji, ozdoby, życzenia
                EventFxOverlay()
                FrostOverlay()
                ChristmasLights()
                FireworksOverlay()
                WinterSnow()
                EventBanner()
                SplashOverlay()
            }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
        matchCarByName()
        startIfCarConnected()
        refreshFromCar()
        Guard.sync(this)
        // noworoczny pokaz przy pierwszym otwarciu w nowym roku
        Winter.tick()
        PhoneWeather.refresh(this)
        // komendy, które czekały na internet
        lifecycleScope.launch { Outbox.flushAsync(this@MainActivity) }
        Updater.init(this)
        Updater.check(silent = true)
    }

    override fun scanQr() {
        scanner.launch(
            ScanOptions()
                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                .setPrompt("Zeskanuj kod z CAR OS w aucie")
                .setBeepEnabled(false)
                .setOrientationLocked(false),
        )
    }

    private fun onScanned(text: String?) {
        val adding = addingFrom
        addingFrom = null
        val newCar = Garage.active.value
        if (text == null) {
            adding?.let { Garage.dropIfEmpty(this, newCar, it) }
            return
        }
        val p = Link.parse(text)
        if (p == null) {
            Toast.makeText(this, "To nie jest kod CAR OS. W radiu: Ustawienia → Telefon i sieci → CAR OS Connect", Toast.LENGTH_LONG).show()
            adding?.let { Garage.dropIfEmpty(this, newCar, it) }
            return
        }
        // to radio już jest na liście – wybierz tamto auto zamiast dublować
        val dup = Garage.paired(this).firstOrNull { (c, cp) -> c.id != newCar && cp.key.contentEquals(p.key) }
        if (dup != null) {
            Garage.select(this, dup.first.id)
            if (adding != null) Garage.remove(this, newCar)
            Toast.makeText(this, "${Garage.label(this, dup.first.id)} już jest na liście – wybrano je", Toast.LENGTH_LONG).show()
            return
        }
        Store.setPairing(p)
        Guard.sync(this)
        matchCarByName()
        Toast.makeText(this, "Połączono z ${p.car ?: "CAR OS"}", Toast.LENGTH_LONG).show()
        refreshFromCar()
    }

    override suspend fun syncNow(): String {
        refresh()
        matchCarByName()
        startIfCarConnected()
        Updater.init(this)
        Updater.check(silent = true)
        try { FuelPrices.refresh(this, force = true); FuelWidget.updateAll(this) } catch (_: Exception) {}
        return Sync.run(this, ask = true)
    }

    /** Dane z CAR OS (miejsce, stan auta, trasy, kopia) – bez pytania radia. */
    override fun refreshFromCar() {
        lifecycleScope.launch {
            // brak modelu auta z radia → poproś CAR OS o aktualne dane
            val ask = Store.pairing.value != null && CarData.carBody.value == null
            try { Sync.run(this@MainActivity, ask = ask) } catch (_: Exception) {}
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        carFrom(intent)
        handleShare(intent)
        openTabFrom(intent)
        walkFrom(intent)
        widgetActionFrom(intent)
        guardFrom(intent)
    }

    /** Widżet „Skróty” → „Zapisz tu”: zapis miejsca parkowania w bieżącej pozycji. */
    private fun widgetActionFrom(i: Intent?) {
        val a = i?.getStringExtra("widget_action") ?: return
        i.removeExtra("widget_action")
        if (a != "save_here") return
        val ok = androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!ok) {
            android.widget.Toast.makeText(this, "Zezwól na lokalizację i naciśnij „Zapisz tutaj”", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        android.widget.Toast.makeText(this, "Ustalam pozycję…", android.widget.Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val l = withContext(Dispatchers.IO) { Locator.freshFix(this@MainActivity, 15) }
            if (l == null) {
                android.widget.Toast.makeText(this@MainActivity, "Brak sygnału GPS – spróbuj na zewnątrz", android.widget.Toast.LENGTH_LONG).show()
            } else {
                Store.saveSpot(this@MainActivity, Store.Spot(l.latitude, l.longitude, System.currentTimeMillis(), l.accuracy, manual = true))
                android.widget.Toast.makeText(this@MainActivity, "Zapisano miejsce parkowania", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** Powiadomienie „Zaparkowano” / widżet: od razu nawigacja piesza do auta. */
    private fun walkFrom(i: Intent?) {
        if (i?.getBooleanExtra("walk_to_car", false) == true) {
            i.removeExtra("walk_to_car")
            WalkNav.start()
        }
        // ostatnia mila – prowadzenie pieszo do celu
        val n = i?.getStringExtra("walk_dest_n")
        if (n != null && i.hasExtra("walk_dest_lat")) {
            WalkNav.startToDest(n, i.getDoubleExtra("walk_dest_lat", 0.0), i.getDoubleExtra("walk_dest_lon", 0.0))
            i.removeExtra("walk_dest_n")
            Notifs.cancel(this, Notifs.ID_LASTMILE)
        }
    }

    /** Widżet może otworzyć konkretną zakładkę (np. ceny paliw → Auto). */
    /** Z alarmu „auto jedzie bez Ciebie”: przestań dzwonić; „Udostępnij link” – panel jazdy na żywo. */
    private fun guardFrom(i: Intent?) {
        val a = i?.getStringExtra("guard_action") ?: return
        i.removeExtra("guard_action")
        Guard.quiet(this, Garage.active.value)
        OpenTab.value = 0
        if (a == "share") Guard.askShare.value = true
    }

    /** Powiadomienie innego auta (alarm, serwis…) – wybierz to auto. */
    private fun carFrom(i: Intent?) {
        val id = i?.getStringExtra("car") ?: return
        i.removeExtra("car")
        Garage.select(this, id)
    }

    /** Dodawanie auta: do którego wrócić, gdy skanowanie anulowano. */
    private var addingFrom: String? = null

    override fun addCar() {
        addingFrom = Garage.add(this)
        scanQr()
    }

    private fun openTabFrom(i: Intent?) {
        val t = i?.getIntExtra("tab", -1) ?: -1
        if (t >= 0) OpenTab.value = t
    }

    /** „Udostępnij → Wyślij do auta” (tekst z Map Google) albo adres geo:. */
    private fun handleShare(i: Intent?) {
        when (i?.action) {
            Intent.ACTION_SEND -> {
                // Mapy Google: nazwa bywa tylko w temacie, a w tekście sam link
                val text = i.getStringExtra(Intent.EXTRA_TEXT)
                val subject = i.getStringExtra(Intent.EXTRA_SUBJECT)?.trim()
                val all = if (!subject.isNullOrBlank() && text?.contains(subject) != true) listOfNotNull(subject, text).joinToString("\n") else text
                all?.let { Share.incoming.value = it to null }
            }
            Intent.ACTION_VIEW -> i.data?.takeIf { it.scheme == "geo" }?.let { Share.incoming.value = null to it }
        }
    }

    /** Kod QR zawiera nazwę Bluetooth radia – znajdź je wśród sparowanych urządzeń. */
    @SuppressLint("MissingPermission")
    private fun matchCarByName() {
        if (Store.carMac.value != null || !perms.value.bt) return
        val name = Store.pairing.value?.btName ?: return
        try {
            val d = getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices?.firstOrNull { it.name == name } ?: return
            Store.setCar(d.address, d.name ?: name)
        } catch (_: Exception) {
        }
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    override fun refresh() {
        val pm = getSystemService(PowerManager::class.java)
        perms.value = Perms(
            bt = Build.VERSION.SDK_INT < 31 || granted(Manifest.permission.BLUETOOTH_CONNECT),
            loc = granted(Manifest.permission.ACCESS_FINE_LOCATION),
            bgLoc = Build.VERSION.SDK_INT < 29 || granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION),
            notif = Build.VERSION.SDK_INT < 33 || granted(Manifest.permission.POST_NOTIFICATIONS),
            battery = pm?.isIgnoringBatteryOptimizations(packageName) ?: true,
        )
    }

    /** Aplikacja otwarta w aucie: jeśli telefon już jest połączony z radiem, od razu śledź pozycję. */
    @SuppressLint("MissingPermission")
    private fun startIfCarConnected() {
        val mac = Store.carMac.value ?: return
        if (DriveService.running || !perms.value.bt || !perms.value.loc) return
        try {
            val d = getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices?.firstOrNull { it.address.equals(mac, true) } ?: return
            val connected = BluetoothDevice::class.java.getMethod("isConnected").invoke(d) as? Boolean ?: false
            if (connected) DriveService.start(this)
        } catch (_: Exception) {
        }
    }

    override fun requestBt() {
        if (Build.VERSION.SDK_INT >= 31) single.launch(Manifest.permission.BLUETOOTH_CONNECT)
    }


    override fun requestLoc() {
        multi.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    override fun requestBgLoc() {
        if (!perms.value.loc) { requestLoc(); return }
        if (Build.VERSION.SDK_INT >= 29) single.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    }

    override fun requestNotif() {
        if (Build.VERSION.SDK_INT >= 33) single.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    @SuppressLint("BatteryLife")
    override fun requestBattery() {
        try {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        } catch (_: Exception) {
            try { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } catch (_: Exception) {}
        }
    }

    /** Xiaomi / HyperOS: bez „Autostartu” system nie budzi aplikacji po połączeniu Bluetooth. */
    override fun openAutostart() {
        val tries = listOf(
            Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
            Intent("miui.intent.action.OP_AUTO_START").addCategory(Intent.CATEGORY_DEFAULT),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")),
        )
        for (i in tries) {
            try { startActivity(i); return } catch (_: Exception) {}
        }
    }

    @SuppressLint("MissingPermission")
    override fun pairedDevices(): List<Pair<String, String>> = try {
        val list = getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices?.toList().orEmpty()
        list.sortedByDescending {
            val c = it.bluetoothClass?.deviceClass
            c == android.bluetooth.BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO || c == android.bluetooth.BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE
        }.map { (it.name ?: it.address) to it.address }
    } catch (_: Exception) {
        emptyList()
    }
}
