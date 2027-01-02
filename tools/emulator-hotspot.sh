#!/bin/bash
# Hotspot dla radia (zoptymalizowana wersja z Google Play) na emulatorze telefonu: włączanie kafelkiem, zablokowany ekran, wyłączanie po 2 min, słaba bateria.
APP=com.caros.connect; P=pl.mati.carosconnect; SVC=$APP/$P.HotspotService; S=/tmp/shots; R=$S/hotspot.txt
say() { echo "$*" | tee -a $R; }
wake() { adb shell dumpsys power | tr -d '\r' | grep -m1 mWakefulness=; }
state() { case "$(adb shell dumpsys wifi)" in *curState=StartedState*) X="HOTSPOT DZIAŁA";; *) X="hotspot wyłączony";; esac; say "   >>> $X, $(wake)"; }
tr_() { adb logcat -d -s CarOsHotspot:I | grep -v 'beginning of' | sed 's/^[0-9-]* \([0-9:.]*\).*CarOsHotspot: /   \1 /' | tail -${1:-12} | tee -a $R; adb logcat -c; }
link() { adb shell am start-foreground-service -n $APP/$P.DriveService > /dev/null; }
gone() { adb shell am start-service -n $APP/$P.DriveService -a $P.CAR_GONE > /dev/null; }
cap() { adb exec-out screencap -p > $S/$1.png; }
notes() { adb shell dumpsys notification --noredact | tr -d '\r' | grep -A25 "channel=hotspot" | grep -E "android.title=|android.text=" | sort -u | tee -a $R; }
pref() { U=$(adb shell stat -c %U /data/data/$APP | tr -d '\r'); D=/data/data/$APP/shared_prefs
  printf '<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map>\n%s\n</map>\n' "$2" > /tmp/p.xml
  adb shell mkdir -p $D; adb push /tmp/p.xml $D/$1.xml > /dev/null; adb shell chown -R $U:$U $D; adb shell chmod 771 $D; adb shell chmod 660 $D/$1.xml; adb shell restorecon -R $D; }

adb install -g -r "$(find app/build/outputs/apk/release -name '*.apk')"
say "Android $(adb shell getprop ro.build.version.release | tr -d '\r'), język $(adb shell getprop persist.sys.locale | tr -d '\r')"
adb shell locksettings set-disabled false > /dev/null 2>&1
T=$(adb shell settings get secure sysui_qs_tiles | tr -d '\r'); say "kafelki: $T"
adb shell settings put secure sysui_qs_tiles "internet,bt,flashlight,dnd,alarm,airplane,rotation,battery,cast,screenrecord,hotspot,mictoggle"; sleep 5
say "kafelki teraz: $(adb shell settings get secure sysui_qs_tiles | tr -d '\r')"
adb shell cmd statusbar expand-settings; sleep 4; cap h-01-panel
adb shell uiautomator dump /sdcard/u.xml > /dev/null 2>&1; adb pull /sdcard/u.xml $S/panel.xml > /dev/null 2>&1; adb shell cmd statusbar collapse
pref welcome '<boolean name="done" value="true" /><int name="step" value="-1" />'
pref parking '<boolean name="skip_pair" value="true" />'
pref hotspot '<boolean name="on" value="true" />'
adb shell am start -W -n $APP/$P.MainActivity > /dev/null; sleep 12; adb shell input keyevent HOME
adb shell settings put secure enabled_accessibility_services $SVC; adb shell settings put secure accessibility_enabled 1; sleep 6
adb shell dumpsys accessibility | tr -d '\r' | grep -iE "Bound services|label=CAR" | head -3 | tee -a $R
adb logcat -c

say "== 0. pierwszy raz, kafelka może nie być (Android 16 dodaje go sam po włączeniu hotspotu)"; link; sleep 40; tr_ 20; state; gone; sleep 175; tr_ 20; state
say "== 1. odblokowany telefon: połączenie z radiem"; state; link; sleep 4; cap h-02-w-trakcie; sleep 14; tr_; state; cap h-03-po
say "== 2. wyjście z auta: po 60 s dalej działa, po 2,5 min wyłączony"; gone; sleep 60; state; sleep 100; tr_; state
say "== 3. zgaszony i zablokowany (bez kodu)"; adb shell input keyevent 223; sleep 8; state; link; sleep 5; cap h-04-blokada; sleep 17; tr_; state
say "== 4. powrót do auta w ciągu 2 min – hotspot zostaje"; gone; sleep 50; link; sleep 100; tr_; state; gone; sleep 180; tr_; state
say "== 5. zablokowany kodem PIN"; adb shell input keyevent 224; adb shell input keyevent 82; adb shell locksettings set-pin 1234; sleep 2; adb shell input keyevent 223; sleep 8; link; sleep 5; cap h-05-pin; sleep 20; tr_ 16; state; notes
say "== 6. test przyciskiem na zablokowanym"; gone; sleep 175; adb logcat -c; adb shell input keyevent 224; adb shell input keyevent 82; sleep 2; adb shell input text 1234; adb shell input keyevent 66; sleep 3
adb shell am broadcast -n $APP/$P.HotspotReceiver -a test_locked > /dev/null; sleep 40; tr_ 20; state; notes; adb shell cat /data/data/$APP/shared_prefs/hotspot.xml | grep -E "last_ok|last_text" | tee -a $R
say "== 7. bez kafelka w panelu, odblokowany: przez ustawienia"; adb shell input keyevent 224; adb shell input keyevent 82; sleep 2; adb shell input text 1234; adb shell input keyevent 66; sleep 3
adb shell settings put secure sysui_qs_tiles "internet,bt,flashlight,dnd"; sleep 4; link; sleep 12; cap h-06-ustawienia; sleep 20; tr_ 20; state; cap h-07-po-ustawieniach
gone; sleep 190; tr_ 20; state
say "== 8. bez kafelka, zablokowany: powiadomienie i druga próba po odblokowaniu"; adb shell input keyevent 223; sleep 8; adb logcat -c; link; sleep 55; tr_ 20; state; notes
adb shell input keyevent 224; adb shell input keyevent 82; sleep 2; adb shell input text 1234; adb shell input keyevent 66; sleep 35; cap h-08-po-odblokowaniu; tr_ 20; state
gone; sleep 200; tr_ 8; state
say "== 9. bateria 10%, bez ładowarki, potem ładowarka"; adb shell settings put secure sysui_qs_tiles "internet,bt,flashlight,dnd,hotspot"; adb shell dumpsys battery unplug; adb shell dumpsys battery set level 10; sleep 3
link; sleep 12; tr_; state; notes; adb shell dumpsys battery set ac 1; sleep 18; tr_; state; adb shell dumpsys battery reset
adb shell am start -W -n $APP/$P.MainActivity > /dev/null; sleep 6; cap h-09-aplikacja
