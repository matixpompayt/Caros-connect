# CAR OS Connect w Google Play

## Teksty do sklepu

**Nazwa:** CAR OS Connect

**Krótki opis (PL):** Gdzie stoi auto, trasa do radia, tankowania i serwis. Do radia z CAR OS.

**Pełny opis (PL):**

CAR OS Connect łączy telefon z radiem samochodowym, na którym działa CAR OS. Do pełnego działania potrzebujesz radia z Androidem i zainstalowanym CAR OS.

Co potrafi:
- zapisuje, gdzie stoi auto, i prowadzi do niego pieszo
- wysyła trasę z telefonu do radia i pokazuje pogodę po drodze
- pokazuje korki na trasie, jeśli dodasz własny klucz TomTom
- pokazuje zasięg, paliwo, przebieg i stan akumulatora
- włącza alarm, gdy auto jedzie bez Ciebie
- udostępnia jazdę bliskim szyfrowanym linkiem
- liczy tankowania i spalanie, przypomina o serwisie i wyjeździe do pracy
- ma widżety na ekran główny
- za Twoją zgodą sam włącza hotspot, gdy telefon połączy się z radiem (używa do tego Ułatwień dostępu)

Telefon łączysz z radiem kodem QR, a dane między nimi są szyfrowane. Bez kont i bez reklam. Aplikacja działa po polsku i angielsku.

Lokalizacja w tle służy do zapisania miejsca parkowania i jazdy, gdy telefon łączy się z radiem lub rozłącza. Możesz ją wyłączyć.

**Short description (EN):** Find your car, send routes, track fuel and service. For CAR OS head units.

**Full description (EN):**

CAR OS Connect links your phone with a car head unit running CAR OS. To use all features you need an Android head unit with CAR OS installed.

What it does:
- saves where the car is parked and guides you back on foot
- sends a route from the phone to the head unit and shows weather on the way
- shows traffic on the route if you add your own TomTom key
- shows range, fuel, mileage and battery condition
- sounds an alarm when the car drives without you
- shares a live drive with family through an encrypted link
- tracks refuelling and consumption, reminds you about service and leaving for work
- has home screen widgets
- with your consent, turns on the hotspot when your phone connects to the head unit (uses the Accessibility service)

You pair the phone with a QR code and the data between them is encrypted. No accounts and no ads. The app is in Polish and English.

Background location is used to save the parking spot and the drive when the phone connects to or disconnects from the head unit. You can turn it off.

## Formularze w Play Console

- **Kategoria:** Samochody. **Aplikacja**, darmowa. **Reklamy:** nie. **Grupa wiekowa:** 18+.
- **Polityka prywatności:** https://matixpompayt.github.io/Car-lanchuer/privacy/
- **Dostęp do aplikacji:** logowania nie ma, część funkcji wymaga radia z CAR OS. Bez radia: na kroku z kodem QR wybierz „Połączę później”.
- **Bezpieczeństwo danych:** dokładna lokalizacja, używana do działania aplikacji, przesyłana szyfrowanym połączeniem do usług map i pogody. Dane auta idą do radia szyfrowane od końca do końca. Kont nie ma.
- **Lokalizacja w tle:** automatyczny zapis miejsca parkowania po rozłączeniu Bluetooth z radiem. Film: okno „Lokalizacja w tle” → zgoda → zgaszenie auta → zapisane miejsce.
- **Usługa na pierwszym planie – lokalizacja:** zapis trasy, gdy telefon jest połączony z radiem.
- **Usługa na pierwszym planie – specjalne użycie:** czuwanie do alarmu „auto jedzie bez Ciebie”. Film: włączenie w Ustawienia → Powiadomienia i działający alarm.
- **Ułatwienia dostępu (AccessibilityService), od 2.2:** aplikacja nie jest narzędziem ułatwień dostępu (`isAccessibilityTool` nie jest ustawione). Cel: App functionality. Dane zbierane lub udostępniane przez tę usługę: nie. Opis po angielsku:
  > Car hotspot automation chosen by the user. When the phone connects to the user's own car head unit over Bluetooth, the service opens Quick Settings (or the hotspot screen in Settings) and taps the Hotspot tile, so the head unit gets internet. Two minutes after the phone disconnects from the car it taps the tile again to turn the hotspot off. It is a fixed rule (if the car connects, tap Hotspot), off by default, and enabled only after an in-app disclosure and consent. The service reads only the names and state of Quick Settings tiles and hotspot switches. Nothing is collected, sent or shared.
  Film: nagranie z `tools/emulator-film.sh` (opis zgody, odmowa, zgoda, włączenie i wyłączenie hotspotu).
- **Powiadomienie na cały ekran:** ten sam alarm. Aplikacja nie jest budzikiem ani telefonem, więc zgodę włącza użytkownik.

## Wysyłanie nowych wersji

Sekrety repo (Settings → Secrets and variables → Actions): `UPLOAD_KEYSTORE`, `UPLOAD_PASSWORD`, `PLAY_SERVICE_ACCOUNT`.
Potem Actions → „Google Play” → Run workflow → `internal`, `alpha` (test zamknięty) albo `production`.
Opis nowości: pierwszy wpis w `app/src/play/assets/changelog.txt` (polski ¦ angielski, najwyżej 500 znaków); `python3 play/notes.py` wypisuje go w formacie Play Console. Numer wersji: `playVersion` w `gradle.properties`.
