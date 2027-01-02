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
