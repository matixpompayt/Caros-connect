#!/bin/bash
# Film do zgłoszenia „Ułatwień dostępu” w Play Console (po angielsku): opis zgody, odmowa, zgoda, działanie hotspotu.
# Kawałki nagrania k-1…k-4.mp4 i czas.txt (co kiedy się dzieje) trafiają na gałąź emu-film; napisy i sklejanie robi się osobno.
APP=com.caros.connect; P=pl.mati.carosconnect; S=/tmp/shots; D=/data/data/$APP/shared_prefs
T0=0; say() { echo "$(python3 -c "import time;print('%.1f'%(time.time()-$T0))") $*" | tee -a $S/czas.txt; }
rec() { adb shell rm -f /sdcard/$1.mp4; adb shell screenrecord --size 720x1600 --bit-rate 6000000 --time-limit 170 /sdcard/$1.mp4 & sleep 2; T0=$(python3 -c 'import time;print(time.time())'); echo "== $1" | tee -a $S/czas.txt; }
cut_() { adb shell pkill -INT screenrecord; sleep 4; adb pull /sdcard/$1.mp4 $S/$1.mp4 > /dev/null; }
find_() { adb shell uiautomator dump /sdcard/u.xml > /dev/null 2>&1; adb pull /sdcard/u.xml /tmp/u.xml > /dev/null 2>&1; python3 - "$1" <<'Q'
import re,sys
s=open('/tmp/u.xml',encoding='utf8').read(); w=sys.argv[1]; r=[]
import html
for m in re.finditer(r'<node [^>]*>',s):
    t=m.group(0); g=lambda a:html.unescape((re.search(r' '+a+r'="([^"]*)"',t) or [0,''])[1])
    if g('text')==w or g('content-desc')==w:
        a=list(map(int,re.findall(r'\d+',g('bounds')))); r.append(((a[0]+a[2])//2,(a[1]+a[3])//2))
if r: print(*r[-1] if w.startswith('Use ') else r[0])
Q
}
tapt() { for i in 1 2 3 4 5; do XY=$(find_ "$1"); [ -n "$XY" ] && { say "dotykam: $1 ($XY)"; adb shell input tap $XY; return 0; }; sleep 1; done; say "NIE MA: $1"; grep -oE 'text="[^"]+"' /tmp/u.xml | head -40 | tr '\n' ' ' >> $S/czas.txt; adb exec-out screencap -p > $S/brak-$RANDOM.png; return 1; }
pref() { U=$(adb shell stat -c %U /data/data/$APP | tr -d '\r'); printf '<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map>\n%s\n</map>\n' "$2" > /tmp/p.xml
  adb shell mkdir -p $D; adb push /tmp/p.xml $D/$1.xml > /dev/null; adb shell chown -R $U:$U $D; adb shell chmod 771 $D; adb shell chmod 660 $D/$1.xml; adb shell restorecon -R $D; }
link() { adb shell am start-foreground-service -n $APP/$P.DriveService > /dev/null; }
gone() { adb shell am start-service -n $APP/$P.DriveService -a $P.CAR_GONE > /dev/null; }

adb install -g -r "$(find app/build/outputs/apk/release -name '*.apk')"
adb shell cmd wifi start-softap CarHotspot wpa2 carosradio1; sleep 12; adb shell cmd wifi stop-softap; sleep 4
pref welcome '<boolean name="done" value="true" /><int name="step" value="-1" />'
pref lang '<string name="lang">en</string>'
KEY=$(python3 -c 'import os,base64;print(base64.b64encode(os.urandom(32)).decode())')
pref parking "<boolean name=\"skip_pair\" value=\"true\" /><string name=\"pairing\">{&quot;k&quot;:&quot;$KEY&quot;,&quot;bt&quot;:&quot;AA:BB:CC:11:22:33&quot;,&quot;car&quot;:&quot;My car&quot;}</string><string name=\"car_mac\">AA:BB:CC:11:22:33</string><string name=\"car_name\">My car</string><string name=\"winter\">off</string><int name=\"new_year_shown\" value=\"2027\" />"
pref changelog '<int name="seen_code" value="2147483647" /><string name="seen_ver">9.9</string>'
adb shell am start -W -n $APP/$P.MainActivity > /dev/null; sleep 14; adb exec-out screencap -p > $S/f-start.png; adb shell input keyevent HOME; sleep 3
# ikona aplikacji na pulpicie nie jest potrzebna: otwieramy listę aplikacji i stamtąd program
rec k-1; sleep 1; adb shell input swipe 540 1900 540 600 250; sleep 3; say "lista aplikacji"; tapt "CAR OS Connect" || adb shell am start -n $APP/$P.MainActivity > /dev/null
sleep 6; say "ekran Start"; tapt "Set up"; sleep 9; say "opis zgody"; tapt "Not now"; sleep 3; say "odmowa: nic się nie włącza"
tapt "Set up"; sleep 7; say "opis drugi raz"; tapt "I agree"; sleep 5; say "ustawienia systemu"
tapt "CAR OS Connect: hotspot for the head unit"; sleep 3; tapt "Use CAR OS Connect: hotspot for the head unit" || tapt "Use service"; sleep 3; say "pytanie systemu"; tapt "Allow"; sleep 3; say "zgoda włączona"
adb shell input keyevent BACK; sleep 2; adb shell input keyevent BACK; sleep 2; adb shell am start -n $APP/$P.MainActivity > /dev/null; sleep 5; say "strona hotspotu"; cut_ k-1
adb shell dumpsys accessibility | grep -iE "Bound services" | head -2 | tee -a $S/czas.txt
XY=$(find_ "Check now"); echo "Check now: $XY" | tee -a $S/czas.txt; sleep 8; adb exec-out screencap -p > $S/f-strona.png
rec k-2; sleep 2; say "Check now"; adb shell input tap ${XY:-540 1000}; sleep 16; say "wynik"; cut_ k-2; adb exec-out screencap -p > $S/f-wynik.png
adb shell input keyevent HOME; sleep 3
rec k-3; sleep 3; say "połączenie z radiem"; link; sleep 15; say "hotspot działa"; adb shell cmd statusbar expand-settings; sleep 4; adb shell cmd statusbar collapse; sleep 1; cut_ k-3
gone; sleep 112
rec k-4; sleep 1; say "2 minuty po wyjściu z auta"; sleep 24; say "hotspot wyłączony"; cut_ k-4
adb shell dumpsys wifi | grep -c curState=StartedState | sed 's/^/hotspot działa na końcu: /' | tee -a $S/czas.txt
ls -la $S
