#!/bin/bash
# Próba zoptymalizowanej (R8) wersji z Google Play na emulatorze telefonu: przywitanie, zakładki, losowe klikanie, dziennik błędów.
APP=com.caros.connect
S=/tmp/shots
pref() { # nazwa pliku, zawartość <map>
  U=$(adb shell stat -c %U /data/data/$APP | tr -d '\r'); D=/data/data/$APP/shared_prefs
  printf '<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map>\n%s\n</map>\n' "$2" > /tmp/p.xml
  adb shell mkdir -p $D; adb push /tmp/p.xml $D/$1.xml > /dev/null; adb shell chown -R $U:$U $D; adb shell chmod 771 $D; adb shell chmod 660 $D/$1.xml; adb shell restorecon -R $D
}
start() { adb shell am start -W -n $APP/pl.mati.carosconnect.MainActivity | grep -E "Status|TotalTime"; }
cap() { adb exec-out screencap -p > $S/$1.png; adb shell pidof $APP > /dev/null || echo "NIE DZIAŁA po: $1" | tee -a $S/smoke.txt; }
tap() { adb shell input tap $1 $2; sleep ${3:-5}; }

adb install -g -r "$(find app/build/outputs/apk/release -name '*.apk')"
# 1) przywitanie
start; sleep 14; cap c-01-przywitanie
seen() { adb shell cat /data/data/$APP/shared_prefs/changelog.xml | grep seen | tr -s ' ' | tr '\n' ' '; echo; }
echo "pierwsza instalacja, zapamiętana wersja: $(seen)" | tee -a $S/smoke.txt
adb shell am force-stop $APP
# 1c) wybór ekranu głównego: sprężysta animacja zaznaczenia (w 2.1 i 2.2-beta.1 aplikacja się tu wyłączała)
pick() { pref welcome '<boolean name="done" value="false" /><int name="step" value="5" />'; adb logcat -c; start; sleep 12; cap $1-1
  for k in 1 2 3; do for x in 790 290; do for y in 900 1100 1300 1500; do adb shell input tap $x $y; done; sleep 2; done; done; cap $1-2
  echo "wybór ekranu głównego ($1): pid $(adb shell pidof $APP), awarie: $(adb logcat -d | grep -c 'FATAL EXCEPTION')" | tee -a $S/smoke.txt; adb logcat -d | grep -A2 'FATAL EXCEPTION' | head -3 | cut -c1-220 | tee -a $S/smoke.txt; adb shell am force-stop $APP; }
pick c-55-wybor
# 2) zakładki
pref welcome '<boolean name="done" value="true" /><int name="step" value="-1" />'
pref parking '<boolean name="skip_pair" value="true" />'
pref lang "<string name=\"lang\">${1:-pl}</string>"
# 1b) aktualizacja z 2.0: „Co nowego”, pełna lista, a po zamknięciu już się nie pokazuje
pref changelog '<int name="seen_code" value="200004" /><boolean name="cards" value="true" />'
start; sleep 16; cap c-50-nowosci
tap 540 2070 4; cap c-51-lista
adb shell input swipe 540 1700 540 600 300; sleep 3; cap c-52-lista
for k in 1 2 3 4 5 6 7 8 9 10; do adb shell input swipe 540 1800 540 400 120; done; sleep 4; cap c-53-koniec-listy
tap 540 2255 5; cap c-54-po-zamknieciu; echo "po zamknięciu: $(seen)" | tee -a $S/smoke.txt
adb shell am force-stop $APP
start; sleep 16; cap c-02-start
n=3
for x in 108 324 540 756 972; do tap $x ${TABY:-2270} 8; cap c-$(printf %02d $n)-zakladka-$x; n=$((n+1)); done
echo "zakładki gotowe, pid: $(adb shell pidof $APP)" | tee -a $S/smoke.txt
# 2b) alarm auta: zaszyfrowana wiadomość jak z radia przez przekaźnik → powiadomienie (czuwanie włączone)
pip install -q cryptography --break-system-packages 2>/dev/null || pip install -q cryptography
KEY=$(python3 -c 'import os,base64;print(base64.b64encode(os.urandom(32)).decode())')
adb shell am force-stop $APP
pref parking "<boolean name=\"skip_pair\" value=\"true\" /><string name=\"pairing\">PAIRING</string>"
python3 - "$KEY" <<'P' > /tmp/pair.xml
import sys, json, html
print('<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map>\n<boolean name="skip_pair" value="true" />\n<string name="pairing">' + html.escape(json.dumps({"k": sys.argv[1], "bt": "", "car": "Auto testowe", "drv": ""})) + '</string>\n</map>')
P
D=/data/data/$APP/shared_prefs; U=$(adb shell stat -c %U /data/data/$APP | tr -d '\r')
adb push /tmp/pair.xml $D/parking.xml > /dev/null; adb shell chown $U:$U $D/parking.xml; adb shell chmod 660 $D/parking.xml; adb shell restorecon -R $D
adb logcat -c; start; sleep 14
cat > /tmp/alarm.py <<'P'
import sys, json, time, os, base64, hashlib, urllib.request
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
key = base64.b64decode(sys.argv[1]); kind, v, lim = sys.argv[2], float(sys.argv[3]), float(sys.argv[4])
m = {"type": "alarm", "k": kind, "v": v, "lim": lim, "t": int(time.time() * 1000), "spd": 92, "n": "Nowy alarm", "h": "Rada z radia"}
iv = os.urandom(12); body = base64.b64encode(iv + AESGCM(key).encrypt(iv, json.dumps(m).encode(), None))
topic = "caros_" + hashlib.sha256(key).hexdigest()[:28]
print(kind, urllib.request.urlopen(urllib.request.Request("https://ntfy.sh/" + topic, data=body, method="POST"), timeout=20).status)
P
adb shell input keyevent HOME; sleep 2
python3 /tmp/alarm.py "$KEY" heat 118 115 | tee -a $S/smoke.txt; python3 /tmp/alarm.py "$KEY" charge 11.9 12.9 | tee -a $S/smoke.txt; python3 /tmp/alarm.py "$KEY" nieznany 1 2 | tee -a $S/smoke.txt
sleep 12; adb shell dumpsys notification --noredact | grep -E "channel=car_alarm|android.title=|android.bigText=" | grep -A2 "car_alarm" | sort | uniq -c | tee -a $S/smoke.txt
echo "powiadomień alarmu: $(adb shell dumpsys notification --noredact | grep -c 'NotificationRecord.*car_alarm')" | tee -a $S/smoke.txt
cap c-60-powiadomienie; adb shell cmd statusbar expand-notifications; sleep 3; cap c-61-powiadomienia; adb shell cmd statusbar collapse; sleep 1
# to samo drugi raz przy odświeżeniu aplikacji – nie może się powtórzyć
adb shell service call notification 1 > /dev/null 2>&1; start; sleep 15
echo "po odświeżeniu alarmów w dzienniku: $(adb shell cat /data/data/$APP/shared_prefs/car.xml 2>/dev/null | grep -o 'alarm_seen[^/]*' | head -1)" | tee -a $S/smoke.txt
adb shell am force-stop $APP; pref parking '<boolean name="skip_pair" value="true" />'; start; sleep 10

# 3) losowe klikanie
adb shell monkey -p $APP --pct-touch 70 --pct-motion 22 --pct-nav 0 --pct-majornav 0 --pct-syskeys 0 --pct-appswitch 8 --throttle 110 -s 11 --ignore-crashes --ignore-timeouts --ignore-security-exceptions -v 3500 > /tmp/monkey.txt 2>&1
grep -E "CRASH|NOT RESPONDING|Events injected|short Msg|long Msg" /tmp/monkey.txt | sort | uniq -c | tee -a $S/smoke.txt
cap c-30-po-klikaniu
# 4) zadanie w tle (WorkManager) i widżety
adb shell dumpsys jobscheduler | grep -c "$APP" | sed 's/^/zadania w systemie: /' | tee -a $S/smoke.txt
# 5) ile kodu ma skrócone nazwy
A=$(find app/build/outputs/apk/release -name '*.apk'); D=$(ls -d $ANDROID_HOME/build-tools/* | tail -1)
mkdir -p /tmp/dex && unzip -qo "$A" '*.dex' -d /tmp/dex; ls -la /tmp/dex | tee -a $S/smoke.txt
for f in /tmp/dex/*.dex; do $D/dexdump "$f" | grep "Class descriptor"; done | sed "s/.*'L//; s/;'//" > /tmp/classes.txt
awk -F/ '{if (length($NF)<=3) o++; t++} END {printf "klasy: %d, skrócone nazwy: %d (%.0f%%)\n", t, o, 100*o/t}' /tmp/classes.txt | tee -a $S/smoke.txt
