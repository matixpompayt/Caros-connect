# CAR OS Connect – aplikacja na telefon do CAR OS

**CAR OS Connect** to darmowa aplikacja na telefon (Android 8.0+) współpracująca z **[CAR OS](https://github.com/matixpompayt/Car-lanchuer)** – własnym systemem dla radia samochodowego z Androidem. Telefon i radio łączą się przez kod QR, a dane między nimi są szyfrowane (AES-GCM).

👉 **Strona projektu:** https://matixpompayt.github.io/Car-lanchuer/
👉 **Pobierz:** [najnowsza wersja (Releases)](https://github.com/matixpompayt/Caros-connect/releases/latest) – plik `CarOS-Connect-*.apk`

## Funkcje

- **Gdzie zaparkowałem** – miejsce zapisuje się samo po zgaszeniu auta (telefon + pozycja z radia); mapa, kompas, prowadzenie pieszo, notatka i zdjęcie miejsca, historia
- **Wyślij do auta** – trasa na mapie 3D z korkami i pogodą, do 100 punktów po drodze
- **Jazda na żywo** – szyfrowany link, bliscy widzą auto na mapie w przeglądarce
- **Alarm** – gdy auto jedzie bez Ciebie
- **Kilka aut** z CAR OS w jednej aplikacji
- **Auto na żywo** – gdy ktoś jedzie Twoim autem, widzisz je na mapie; powiadomienie „Auto ruszyło”
- **Tankowania i spalanie** – dopisywanie z telefonu, synchronizacja z radiem
- **Serwis** – przypomnienia o przeglądzie, oleju, filtrach
- **Akumulator** – wynik pomiaru z CAR OS i ostrzeżenie o słabym akumulatorze
- **Grafik pracy** – przypomnienie, kiedy wyjechać na zmianę (z czasem dojazdu)
- **Dom i praca** – adresy synchronizowane z nawigacją w radiu
- **Widżet** – gdzie stoi auto, zasięg, wyjazd do pracy
- Mróz / szron przy aucie, kopia ustawień CAR OS, raport danych z radia (CAN), motyw jasny / ciemny, język polski albo angielski

## Instalacja

1. Pobierz `CarOS-Connect-*.apk` z [Releases](https://github.com/matixpompayt/Caros-connect/releases/latest) i zainstaluj.
2. W radiu: CAR OS → Ustawienia → Połączenia → CAR OS Connect – zeskanuj kod QR telefonem.

Wydania robi GitHub Actions („Build APK”): każdy push na `beta` = wersja testowa, a oficjalną wydaje się ręcznie (rodzaj `stable`, opis w `release/<wersja>.txt`).

## English

**CAR OS Connect** is the free companion phone app for **CAR OS**, a custom launcher for Android car head units. Pair via QR code; end-to-end encrypted. Find my parked car, live car location while someone else drives, fuel log, service and battery reminders, work-shift departure reminder, home-screen widget. UI in Polish and English.
