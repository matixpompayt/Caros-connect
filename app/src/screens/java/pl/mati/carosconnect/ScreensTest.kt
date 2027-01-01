package pl.mati.carosconnect

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.maplibre.android.geometry.LatLng
import kotlin.math.sin

/** Zrzuty nowego wyglądu (bez emulatora) – ./gradlew :app:recordPaparazziDebug -Pscreens */
class ScreensTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6, theme = "android:Theme.Material.NoActionBar", maxPercentDifference = 1.0, useDeviceResolution = true)

    private val perms = Perms()
    private val actions = object : Actions {
        override fun requestBt() {}
        override fun requestLoc() {}
        override fun requestBgLoc() {}
        override fun requestNotif() {}
        override fun requestBattery() {}
        override fun openAutostart() {}
        override fun pairedDevices(): List<Pair<String, String>> = emptyList()
        override fun refresh() {}
        override fun scanQr() {}
        override fun refreshFromCar() {}
        override suspend fun syncNow(): String = ""
    }
    private val now = System.currentTimeMillis()
    private val spot get() = Store.Spot(52.5884, 14.6456, now - 25 * 60_000, 8f, "ul. Polna 12, Poznań", src = Store.SRC_CAR)

    @Before
    fun data() {
        Store.pairing.value = Link.Pairing(ByteArray(32), "Touran", "VW Touran", "Mati")
        Store.carName.value = "Touran"
        Store.spot.value = spot
        CarData.carBody.value = "van"
        CarData.carPaint.value = 0xFF1F4E8C.toInt()
        CarData.status.value = CarData.Status(
            now, "VW Touran", "Mati", 214_380, 18_400.0, 96_000.0, 412_000.0, emptyList(), emptyList(), "2.0-beta.4",
            fuel = CarData.Fuel(60, emptyList(), 6.4, 540.0, 0.42, false, 34.6, true),
        )
    }

    private fun pal(light: Boolean) { C.pal = if (light) C.LIGHT else C.DARK }

    @Composable
    private fun Screen(content: @Composable () -> Unit) {
        Column(Modifier.fillMaxSize().background(C.Bg)) {
            Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { content() }
            FloatingTabBar(TAB_ITEMS, 0) {}
        }
    }

    private fun home(light: Boolean) {
        pal(light)
        paparazzi.snapshot { CompositionLocalProvider(LocalInspectionMode provides true) {
            Screen {
                HomeHero(perms, actions, spot, null, false)
                Label("Gdzie stoi auto")
                Card {
                    Text("ul. Polna 12, Poznań", fontSize = 20.sp, color = C.Text)
                    Text("dziś, 14:05 · 25 min temu", fontSize = 14.sp, color = C.Muted)
                }
            }
        }
    }}

    private fun welcome(step: Int, light: Boolean = false, paired: Boolean = false, p: Perms = Perms(bgLoc = false, notif = false, battery = false)) {
        pal(light)
        if (!paired) Store.pairing.value = null
        paparazzi.snapshot { CompositionLocalProvider(LocalInspectionMode provides true) { WelcomeScreen(step, false, p, actions) {} } }
    }
    @Test fun wHello() = welcome(Welcome.HELLO)
    @Test fun wHelloLight() = welcome(Welcome.HELLO, light = true)
    @Test fun wAbout() = welcome(Welcome.ABOUT)
    @Test fun wConnect() = welcome(Welcome.CONNECT)
    @Test fun wPaired() = welcome(Welcome.CONNECT, paired = true)
    @Test fun wPerms() = welcome(Welcome.PERMS)
    @Test fun wLook() = welcome(Welcome.LOOK, light = true)
    private fun un(s: String) = s.replace("\\n", "\n").replace("\\\"", "\"")
    private fun english(run: () -> Unit) {
        Lang.load(Regex("^\"((?:[^\"\\\\]|\\\\.)*)\": \"((?:[^\"\\\\]|\\\\.)*)\"", RegexOption.MULTILINE)
            .findAll(java.io.File("src/main/assets/en.json").readText()).associate { un(it.groupValues[1]) to un(it.groupValues[2]) }, on = true)
        try { run() } finally { Lang.off() }
    }
    @Test fun wLang() = welcome(Welcome.LANG)
    @Test fun enLang() = english { welcome(Welcome.LANG) }
    @Test fun enAbout() = english { welcome(Welcome.ABOUT) }
    @Test fun enPerms() = english { welcome(Welcome.PERMS) }
    @Test fun enConnect() = english { welcome(Welcome.CONNECT) }
    @Test fun enSettings() = english { settings(false) }
    @Test fun enSetLang() = english { settings(true, "lang") }
    @Test fun enNotif() = english { settings(false, "fuel") }
    @Test fun enSearch() = english { settings(false, q = "frost") }
    @Test fun enHome() = english { home(false) }
    @Test fun enAuto() = english { autoTab() }
    @Test fun enPlanner() = english { planner(false) }
    @Test fun enFuel() = english { fuelSheet() }
    @Test fun enNews() = english { newsCards() }
    @Test fun wHome() = welcome(Welcome.HOME, paired = true)
    private fun settings(light: Boolean, page: String? = null, q: String = "") {
        pal(light)
        SettingsNav.page.value = page
        paparazzi.snapshot { CompositionLocalProvider(LocalInspectionMode provides true) { Screen { if (q.isEmpty()) SettingsTab(perms, actions, {}, {}) else SettingsHome(q) } } }
        SettingsNav.page.value = null
    }
    @Test fun setHome() = settings(false)
    private fun hotspot(light: Boolean, allowed: Boolean, last: Hotspot.Last? = null, cars: Int = 1) {
        pal(light)
        Hotspot.enabled.value = true; Hotspot.last.value = last
        val before = Garage.cars.value
        if (cars > 1) Garage.cars.value = listOf(Garage.Car(Garage.FIRST, "VW Touran"), Garage.Car("c2", "Dodge Charger"))
        paparazzi.snapshot { CompositionLocalProvider(LocalInspectionMode provides true) { Screen { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { SettingsPageHeader("Hotspot dla radia"); HotspotPage(allowed) } } } }
        Hotspot.enabled.value = false; Hotspot.last.value = null; Garage.cars.value = before
    }
    @Test fun hsAsk() = hotspot(false, false)
    @Test fun hsReady() = hotspot(true, true, cars = 2)
    @Test fun hsOk() = hotspot(false, true, Hotspot.Last(now, true, "Działa też na zablokowanym telefonie. Włączył się w 2,4 s", ""))
    @Test fun hsBad() = hotspot(false, true, Hotspot.Last(now, false, Hotspot.reason(Hotspot.Out.LOCK), ""))
    @Test fun setHomeLight() = settings(true)
    @Test fun setSearch() = settings(false, q = "sniezn")
    @Test fun setSearch2() = settings(false, q = "mroz")
    @Test fun setMap() = settings(false, "map")
    @Test fun setLook() = settings(true, "home")
    @Test fun setSys() = settings(false, "sys")
    @Test fun wDone() = welcome(Welcome.DONE, paired = true)
    @Test fun wWalk() { pal(false); paparazzi.snapshot { CompositionLocalProvider(LocalInspectionMode provides true) { Column(Modifier.background(C.Bg).padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) { WalkHero(); PhoneHero(true) } } } }

    @Test fun homeDark() = home(false)
    @Test fun homeLight() = home(true)

    private fun map(light: Boolean) {
        pal(light)
        paparazzi.snapshot { CompositionLocalProvider(LocalInspectionMode provides true) {
            Box(Modifier.fillMaxSize().background(C.Bg)) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(C.Accent.copy(alpha = 0.25f), C.Raised, C.Bg))))
                MapSearchPill(Modifier.align(Alignment.TopCenter).padding(horizontal = 16.dp, vertical = 40.dp).fillMaxWidth())
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(520.dp)
                        .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)).background(C.Bg).padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 4.dp).height(5.dp).fillMaxWidth(0.12f).clip(RoundedCornerShape(3.dp)).background(C.Muted))
                    MapSheetHeader(perms, actions, spot, null, false)
                    CarDashboard(CarData.status.value!!)
                }
                Box(Modifier.align(Alignment.BottomCenter)) { FloatingTabBar(TAB_ITEMS, 0) {} }
            }
        }
    }}

    @Test fun mapDark() = map(false)
    @Test fun mapLight() = map(true)

    @Test fun autoTab() {
        pal(false)
        paparazzi.snapshot { CompositionLocalProvider(LocalInspectionMode provides true) {
            Column(Modifier.fillMaxSize().background(C.Bg)) {
                Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Auto", fontSize = 32.sp, color = C.Text)
                    CarDashboard(CarData.status.value!!)
                    Label("Serwis")
                    SettingItem(Icons.Rounded.Info, "Olej i filtry", "za 2 400 km albo 3 miesiące") {}
                    PrimaryButton("Prowadź do auta", Icons.Rounded.Info) {}
                }
                FloatingTabBar(TAB_ITEMS, 1) {}
            }
        }
    }}

    @Test fun settingsLook() {
        pal(false)
        paparazzi.snapshot { CompositionLocalProvider(LocalInspectionMode provides true) {
            Column(Modifier.fillMaxSize().background(C.Bg)) {
                Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Label("Wygląd")
                    LayoutChooser()
                    SettingItem(Icons.Rounded.Palette, "Motyw", "Ciemny") {}
                }
                FloatingTabBar(TAB_ITEMS, 3) {}
            }
        }
    }}

    @Test fun modelsGallery() {
        pal(false)
        val types = listOf("hatchback", "sedan", "kombi", "suv", "minivan", "van", "pickup", "coupe")
        val paints = listOf(0xFF1F4E8C, 0xFFB71C1C, 0xFFE8EAED, 0xFF2E2F33, 0xFF1F4E8C, 0xFF8A9199, 0xFF2E5E3E, 0xFFF2A900).map { it.toInt() }
        paparazzi.snapshot { CompositionLocalProvider(LocalInspectionMode provides true) {
            Column(Modifier.fillMaxSize().background(C.Bg).padding(8.dp)) {
                types.chunked(2).forEachIndexed { r, row ->
                    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().weight(1f)) {
                        row.forEachIndexed { c, t ->
                            val b = pl.mati.caros.core.Model3D.carIcon(t, paints[r * 2 + c], 212.0, 20.0, 420, outline = false)
                            androidx.compose.foundation.Image(b.asImageBitmap(), t, Modifier.weight(1f).fillMaxSize())
                        }
                    }
                }
            }
        }}
    }

    @Test fun mapHidden() {
        pal(false)
        paparazzi.snapshot { CompositionLocalProvider(LocalInspectionMode provides true) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(C.Accent.copy(alpha = 0.25f), C.Raised, C.Bg)))) {
                MapSearchPill(Modifier.align(Alignment.TopCenter).padding(horizontal = 16.dp, vertical = 40.dp).fillMaxWidth())
                Column(Modifier.align(Alignment.BottomCenter)) {
                    MiniSheetBar {}
                    FloatingTabBar(TAB_ITEMS, 0) {}
                }
            }
        }}
    }

    /** „Wyślij do auta” na pełnym ekranie – trasa z wariantami → Berlin z wariantami, korkami i pogodą. */
    private fun planner(light: Boolean, border: BorderInfo.Info? = null, parks: ParkList? = null) {
        pal(light)
        fun line(n: Int, bend: Double) = (0..n).map { i ->
            val t = i / n.toDouble()
            LatLng(52.744 + (52.520 - 52.744) * t + sin(t * Math.PI) * bend, 14.602 + (13.405 - 14.602) * t)
        }
        val main = line(60, 0.05)
        val alt1 = line(60, 0.16)
        val alt2 = line(60, -0.10)
        val jams = listOf(
            RoutePreview.Jam(main.subList(30, 35), 240, 2, "JAM"),
            RoutePreview.Jam(main.subList(50, 53), 90, 1, "JAM"),
        )
        val r = RoutePreview.Result(
            main, 125_000.0, 6_500.0, 6_780, 280, jams, null,
            listOf(RoutePreview.Wx("frost", "Mróz", 0.0, 125.0, now + 3_600_000, 0, 0.0)), 1.0, now,
            alts = listOf(
                RoutePreview.Alt(main, 125_000.0, 6_500.0, 6_780, 280, jams, null),
                RoutePreview.Alt(alt1, 143_000.0, 7_600.0, 7_620, 60, emptyList(), null),
                RoutePreview.Alt(alt2, 161_000.0, 8_100.0, 8_160, 0, emptyList(), null),
            ),
            altIndex = 0, savedS = 240,
        )
        paparazzi.snapshot { CompositionLocalProvider(LocalInspectionMode provides true) {
            RoutePlannerScreen(CarData.Place("Berlin", "Niemcy", 52.520, 13.405), false, null, emptyList(), null, {}, preview = r, previewBorder = border, previewParks = parks)
        } }
    }

    @Test fun plannerDark() = planner(false)
    @Test fun plannerLight() = planner(true)

    // ---------- 2.1: parkingi przy celu i „Za granicą” ----------

    private val rules by lazy {
        pl.mati.caros.core.Abroad.parse(
            listOf("caros-core-src", "../caros-core-src", "../../caros-core-src").map { java.io.File("$it/core/src/main/assets/abroad.json") }.first { it.exists() }.readText(),
        )
    }
    private fun stop(iso: String, km: Double, need: pl.mati.caros.core.Abroad.Need) = BorderInfo.Stop(rules.countries[iso]!!, km, need)
    private fun parks(): ParkList {
        val la = 52.520; val lo = 13.405
        fun p(id: Int, dy: Int, dx: Int, t: String) = """{"type":"way","id":$id,"center":{"lat":${la + dy / 110540.0},"lon":${lo + dx / 68000.0}},"tags":{"amenity":"parking",$t}}"""
        val js = org.json.JSONObject(
            """{"elements":[${p(1, 120, 60, "\"fee\":\"Mo-Fr 08:00-18:00\",\"capacity\":\"48\"")},${p(2, -160, 190, "\"fee\":\"no\",\"capacity\":\"120\"")},
            ${p(3, 260, -150, "\"fee\":\"yes\",\"parking\":\"underground\",\"name\":\"Parkhaus Mitte\",\"capacity\":\"340\"")},${p(4, -60, -240, "\"access\":\"customers\",\"name\":\"Supermarkt\",\"maxstay\":\"2 hours\"")},${p(5, 30, 380, "\"parking\":\"surface\"")}]}""",
        )
        return ParkList(CarData.Place("Berlin", "Niemcy", la, lo), false, pl.mati.caros.core.Parkings.parse(js, la, lo), false)
    }

    @Test fun plannerParks() = planner(false, parks = parks())
    @Test fun enPlannerParks() = english { planner(true, parks = parks()) }

    private fun border(light: Boolean) {
        pal(light)
        val y = pl.mati.caros.core.Abroad.Need.YES; val m = pl.mati.caros.core.Abroad.Need.MAYBE
        BorderInfo.vignettes.value = mapOf("CZ" to now + 9 * 86_400_000L)
        val z = pl.mati.caros.core.Zones.Entry(pl.mati.caros.core.Zones.Zone("r1", "DE", "Umweltzone Berlin", listOf(doubleArrayOf(52.0, 13.0, 52.0, 13.1, 52.1, 13.1, 52.0, 13.0))), 1000.0)
        paparazzi.snapshot { CompositionLocalProvider(LocalInspectionMode provides true) {
            Column(Modifier.fillMaxSize().background(C.Bg).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                BorderCard(BorderInfo.Info(listOf(stop("CZ", 341.0, m), stop("DE", 82.0, m), stop("RO", 41.0, y)), listOf(z)))
                CountryRow(stop("AT", 75.0, m), startOpen = true)
                CountryRow(stop("DE", 75.0, m), startOpen = true)
            }
        } }
    }
    @Test fun borderDark() = border(false)
    @Test fun borderEn() = english { border(true) }

    // ---------- panele od dołu ----------

    private fun sheet(content: @Composable () -> Unit) {
        pal(false)
        paparazzi.snapshot { CompositionLocalProvider(LocalInspectionMode provides true) {
            Box(Modifier.fillMaxSize().background(C.Bg)) { content() }
        } }
    }

    @Test fun tankSheet() = sheet { TankSheet(60, {}) {} }

    @Test fun noteSheet() = sheet { NoteSheet("Poziom -2, miejsce 47", "ul. Polna 12, Poznań", null, {}, {}, {}) {} }

    @Test fun radioSheet() {
        Store.carMac.value = "41:42:43:44:45:46"
        sheet {
            RadioPickerSheet(
                listOf("JBL Flip 5" to "11:22:33:44:55:66", "TS10 CAR" to "41:42:43:44:45:46", "Galaxy Buds2" to "AA:BB:CC:DD:EE:FF"), {},
            )
        }
    }

    private fun news(from: Int, light: Boolean, list: Boolean) {
        pal(light)
        val e = listOf(
            Changelog.Entry("2.0-beta.54", "2026-12-27", "Nowe przywitanie", listOf("Zgody jednym przyciskiem", "Po połączeniu pokazuje się Twoje auto 3D")),
            Changelog.Entry("2.0-beta.52", "2026-12-27", "CamSam usunięty", listOf("Aplikacja nie potrzebuje już dostępu do powiadomień")),
        )
        paparazzi.snapshot { CompositionLocalProvider(LocalInspectionMode provides true) { NewsScreen(Changelog.News(Highlights.ALL.drop(from), e), list) {} } }
    }
    @Test fun newsCards() = news(0, false, false)
    @Test fun newsStore() = news(1, true, false)
    @Test fun newsEvents() = news(3, false, false)
    @Test fun newsList() = news(0, false, true)

    @Test fun addressPicker() = address(1f, null)

    @Test fun addressPickerFrames() { for (f in listOf(0.25f, 0.45f, 0.65f, 0.85f)) address(f, "p${(f * 100).toInt()}") }

    private fun address(progress: Float, name: String?) {
        pal(false)
        val pr = androidx.compose.runtime.mutableFloatStateOf(progress)
        paparazzi.snapshot(name) { CompositionLocalProvider(LocalInspectionMode provides true) {
            AddressPickerScreen(
                false, CarData.Addr("ul. Polna 12, Poznań", 52.7440, 14.6020), {},
                previewResults = listOf(
                    CarData.Place("ul. Ogrodowa 5", "Tarnowo, wielkopolskie", 52.7440, 14.6020),
                    CarData.Place("ul. Ogrodowa 5", "Poznań, wielkopolskie", 52.7378, 14.6990),
                ),
                previewAddr = "ul. Ogrodowa 5, Tarnowo", p = pr,
            )
        } }
    }

    @Test fun walkNav() = walk(1f, null)

    /** Klatki animacji wejścia (postęp 0..1) – podgląd, jak elementy wlatują po kolei. */
    @Test fun walkNavFrames() { for (f in listOf(0.25f, 0.45f, 0.65f, 0.85f)) walk(f, "p${(f * 100).toInt()}") }

    private fun walk(progress: Float, name: String?) {
        pal(false)
        Store.spotNote.value = "Poziom -2, miejsce 47, przy windzie"
        val pts = (0..20).map { LatLng(52.5884 - (20 - minOf(it, 10) - 10) * 0.0002 - 0.002 + minOf(it, 10) * 0.0002, 14.6456 - (20 - it).coerceAtMost(10) * 0.0003) }
        val cum = DoubleArray(pts.size) { it * 22.0 }
        val steps = listOf(
            WalkNav.Step(0, "depart", "", "Jana Pawła II", pts[0].latitude, pts[0].longitude),
            WalkNav.Step(10, "turn", "right", "Wincentego Witosa", pts[10].latitude, pts[10].longitude),
            WalkNav.Step(20, "arrive", "", "", pts[20].latitude, pts[20].longitude),
        )
        val route = WalkNav.Route(pts, cum, steps)
        val me = android.location.Location("gps").apply { latitude = pts[0].latitude; longitude = pts[0].longitude; accuracy = 6f }
        val pr = androidx.compose.runtime.mutableFloatStateOf(progress)
        paparazzi.snapshot(name) { CompositionLocalProvider(LocalInspectionMode provides true) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(C.Accent.copy(alpha = 0.25f), C.Raised, C.Bg)))) {
                WalkNavUi(
                    spot, false, me, 20f, route, pts, emptyList(), true, {}, false, 380.0, 440.0, steps[1], 220.0,
                    routingFirst = false, noRoute = false, error = "", along = 0.0, source = "chodniki OSM", voice = true, onVoice = {}, p = pr,
                )
            }
        } }
    }

    /** Nowe tankowanie: cena z ostatniego tankowania + wpisana kwota → litry obliczone. */
    @Test fun fuelSheet() {
        val st = CarData.status.value!!
        CarData.status.value = st.copy(
            fuel = st.fuel!!.copy(fills = listOf(CarData.Fill("a", now - 9 * 86_400_000L, 213_650, 52.4, 329.6, true))),
        )
        sheet { FuelSheet(214_380, {}, previewCost = "200") {} }
    }

    @Test fun shareSheet() = sheet { LiveSharePicker {} }

    @Test fun serviceSheet() = sheet {
        ServiceEditDialog(CarData.SvcItem("cabin", "Filtr kabinowy", 15_000, 12, 200_000, now - 200 * 86_400_000L)) {}
    }

    @Test fun odoSheet() = sheet { OdoDialog(214_380) {} }

    @Test fun rangeSheet() = sheet {
        RangeSheet(CarData.status.value!!.fuel!!.copy(rk = 0.92, rangeRaw = 838.0, range = 771.0), {}) { _, _ -> }
    }

    // ---------- zrzuty do Google Play (neutralne dane) ----------

    private fun storeData() {
        val car = Lang.tr("Moje auto")
        Store.pairing.value = Link.Pairing(ByteArray(32), car, car, "Anna")
        Store.carName.value = car
        val items = listOf(
            CarData.SvcItem("cabin", Lang.tr("Filtr kabinowy"), 15_000, 12, 200_000, now - 200 * 86_400_000L),
            CarData.SvcItem("oil", Lang.tr("Olej silnikowy i filtr"), 15_000, 12, 206_800, now - 270 * 86_400_000L),
            CarData.SvcItem("brakes", Lang.tr("Płyn hamulcowy"), 0, 24, 190_000, now - 400 * 86_400_000L),
        )
        CarData.status.value = CarData.Status(
            now, car, "Anna", 214_380, 18_400.0, 96_000.0, 412_000.0, emptyList(), emptyList(), "2.0", items = items,
            fuel = CarData.Fuel(60, listOf(CarData.Fill("a", now - 9 * 86_400_000L, 213_650, 52.4, 329.6, true)), 6.4, 540.0, 0.42, false, 34.6, true),
        )
    }

    private fun storeTab(tab: Int, light: Boolean = false, content: @Composable () -> Unit) {
        pal(light)
        paparazzi.snapshot { CompositionLocalProvider(LocalInspectionMode provides true) {
            Column(Modifier.fillMaxSize().background(C.Bg)) {
                Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { content() }
                FloatingTabBar(TAB_ITEMS, tab) {}
            }
        } }
    }

    private fun sHome() { storeData(); storeTab(0) { HomeHero(perms, actions, spot, null, false); SpotCard() } }

    /** Ta sama karta co w zakładce Start (tam jest częścią prywatnej funkcji). */
    @Composable
    private fun SpotCard() = Card {
        androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(44.dp).clip(androidx.compose.foundation.shape.CircleShape).background(C.Accent), contentAlignment = Alignment.Center) {
                pl.mati.carosconnect.Text("P", fontSize = 24.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = C.Bg)
            }
            Column(Modifier.weight(1f)) {
                pl.mati.carosconnect.Text(Lang.raw("ul. Polna 12, Poznań").orEmpty(), fontSize = 20.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = C.Text)
                pl.mati.carosconnect.Text("${whenText(spot.time)} · ${agoText(spot.time)} · ±8 m", fontSize = 14.sp, color = C.Muted)
            }
        }
        pl.mati.carosconnect.Text("Zapisane przez CAR OS w aucie", fontSize = 13.sp, color = C.Muted)
    }
    private fun sAuto() { storeData(); kotlinx.coroutines.runBlocking { FuelPrices.refresh(paparazzi.context, true) }; storeTab(1) { CarTab(actions) } }
    private fun sFuel() { storeData(); sheet { FuelSheet(214_380, {}, previewCost = "150") {} } }
    private fun sShare() { storeData(); sheet { LiveSharePicker {} } }
    private fun sService() { storeData(); sheet { ServiceEditDialog(CarData.status.value!!.items[0]) {} } }

    @Test fun storePlHome() = sHome()
    @Test fun storePlAuto() = sAuto()
    @Test fun storePlFuel() = sFuel()
    @Test fun storePlShare() = sShare()
    @Test fun storePlService() = sService()
    @Test fun storeEnHome() = english { sHome() }
    @Test fun storeEnAuto() = english { sAuto() }
    @Test fun storeEnFuel() = english { sFuel() }
    @Test fun storeEnShare() = english { sShare() }
    @Test fun storeEnService() = english { sService() }
}
