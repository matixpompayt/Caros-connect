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
