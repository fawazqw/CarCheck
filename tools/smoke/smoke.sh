#!/usr/bin/env bash
# Runs on the CI emulator (Android 10, 1920x720 like the head unit). Installs the launcher and
# the cameras app, opens every screen like a first-time user (no permissions yet), imports a
# sites file, then drives a test route on the Hail–Jouf highway past four test sites while
# taking screenshots. Fails when either app crashed.
set -u
DIR="$(cd "$(dirname "$0")" && pwd)"
OUT="${SMOKE_OUT:-$PWD/smoke-out}"
HOME_APK="${HOME_APK:-$PWD/CarHome.apk}"
CAMS_APK="${CAMS_APK:-$PWD/CarCams.apk}"
CHECK_APK="${CHECK_APK:-$PWD/CarCheck.apk}"
FAKE_APK="${FAKE_APK:-$PWD/FakeUnit.apk}"
PKG=com.carunit.cams
mkdir -p "$OUT"
n=0

step() { echo; echo "=== $*"; }
shot() {
    n=$((n + 1))
    local f
    f=$(printf '%s/%02d-%s.png' "$OUT" "$n" "$1")
    adb exec-out screencap -p > "$f" 2>/dev/null
    echo "shot $(basename "$f")"
}
dump() {
    local i
    for i in 1 2 3; do
        # A screen that keeps moving gives no dump, and the last file would be read as this one.
        adb shell rm -f /sdcard/ui.xml > /dev/null 2>&1
        if adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 && adb shell ls /sdcard/ui.xml > /dev/null 2>&1; then
            adb shell cat /sdcard/ui.xml > "$OUT/ui.xml" 2> /dev/null && return 0
        fi
        sleep 1
    done
    return 1
}
tap() {
    dump || { echo "no UI dump"; return 1; }
    local xy
    if ! xy=$(python3 "$DIR/find.py" "$OUT/ui.xml" "$1" "${2:-exact}"); then
        echo "NOT ON SCREEN: $1"
        cp "$OUT/ui.xml" "$OUT/missing-$n.xml"
        return 1
    fi
    echo "tap «$1» at $xy"
    adb shell input tap $xy
    sleep 2
}
alive() {
    if adb shell pidof $PKG > /dev/null 2>&1; then echo "process: running"; else echo "PROCESS NOT RUNNING"; fi
}
crashed() {
    adb logcat -d -b crash 2> /dev/null | grep -c "Process: com.carunit"
}
back() { adb shell input keyevent KEYCODE_BACK; sleep 1.5; }
hold() { # a long press on a node found by its text
    dump || { echo "no UI dump"; return 1; }
    local xy
    if ! xy=$(python3 "$DIR/find.py" "$OUT/ui.xml" "$1" "${2:-exact}"); then
        echo "NOT ON SCREEN: $1"
        cp "$OUT/ui.xml" "$OUT/missing-$n.xml"
        return 1
    fi
    echo "hold «$1» at $xy"
    adb shell input swipe $xy $xy 1200
    sleep 2
}

GEO_FULL=1
geo() { # lat lng; the emulator passes the speed on as metres a second: 35 is 126 km/h
    if [ "$GEO_FULL" = 1 ]; then
        local r
        r=$(adb emu geo fix "$2" "$1" 700 10 35 2>&1)
        if echo "$r" | grep -q KO; then
            GEO_FULL=0
            echo "geo fix with speed not supported ($r), sending position only"
            adb emu geo fix "$2" "$1" > /dev/null 2>&1
        fi
    else
        adb emu geo fix "$2" "$1" > /dev/null 2>&1
    fi
}

step "Device"
adb root > /dev/null 2>&1; sleep 3; adb wait-for-device
adb shell wm size
adb shell wm density 240
size=$(adb shell wm size | tr -d '\r' | awk '/Physical/{print $3}')
if [ "$size" != "1920x720" ]; then adb shell wm size 1920x720; fi
adb shell settings put system screen_off_timeout 1800000
adb shell svc power stayon true
adb shell input keyevent KEYCODE_WAKEUP
adb logcat -c; adb logcat -b crash -c

step "Update over an older version: the sites stay and are put on their roads"
if curl -fsSL --max-time 120 -o /tmp/old-cams.apk https://github.com/fawazqw/CarCheck/releases/download/v30/CarCams.apk; then
    adb install -r /tmp/old-cams.apk
    adb shell pm grant $PKG android.permission.READ_EXTERNAL_STORAGE
    adb push "$DIR/sites.xlsx" /sdcard/Download/sites.xlsx > /dev/null
    adb shell am start -a android.intent.action.VIEW -d file:///sdcard/Download/sites.xlsx \
        -t application/vnd.openxmlformats-officedocument.spreadsheetml.sheet -n $PKG/.MainActivity > /dev/null
    sleep 9
    adb install -r "$CAMS_APK"
    adb shell am start -n $PKG/.MainActivity > /dev/null 2>&1
    sleep 8
    shot updated-over-v30
    adb shell cat /data/data/$PKG/files/events.txt 2> /dev/null | grep -E "بدأ|ربطت|الخريطة|خطأ" | tail -8
    adb uninstall $PKG > /dev/null
fi

step "Install"
adb install -r "$HOME_APK"
adb install -r "$CAMS_APK"
adb install -r "$CHECK_APK"
adb shell dumpsys package $PKG | grep -E "versionCode|versionName" | head -2

step "First start, no permissions (what crashed on the unit)"
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1
sleep 7
shot first-start
alive
back
shot main-empty
alive

step "Settings and drive screens without GPS"
if tap "الإعدادات"; then
    shot settings
    tap "الافتراضي" && shot sound-picker && back
    adb shell input swipe 1600 620 1600 120 500; sleep 1; shot settings-scrolled
    adb shell input swipe 1600 620 1600 120 500; sleep 1; shot settings-scrolled-more
    back
fi
tap "وضع القيادة" && shot drive-no-gps && { tap "خروج" || back; }
tap "إضافة يدوي" && shot add-site && { tap "إلغاء" || back; }
alive

step "Import a sites file with 'open with'"
adb shell pm grant $PKG android.permission.READ_EXTERNAL_STORAGE
adb push "$DIR/sites.xlsx" /sdcard/Download/sites.xlsx > /dev/null
adb shell am start -a android.intent.action.VIEW -d file:///sdcard/Download/sites.xlsx \
    -t application/vnd.openxmlformats-officedocument.spreadsheetml.sheet -n $PKG/.MainActivity > /dev/null
sleep 5
shot import-summary
tap "تمام" || back
shot main-with-sites
tap "موقع 501" && shot site-callout
tap "حزام" && shot filter-belt
tap "الكل"
alive

step "Import new types and directions (fixed, limit points, the «اتجاهين» column)"
adb push "$DIR/sites2.xlsx" /sdcard/Download/sites2.xlsx > /dev/null
adb shell am start -a android.intent.action.VIEW -d file:///sdcard/Download/sites2.xlsx \
    -t application/vnd.openxmlformats-officedocument.spreadsheetml.sheet -n $PKG/.MainActivity > /dev/null
sleep 5
shot import2-summary
tap "تمام" || back
tap "حد سرعة" && shot filter-limit
tap "سرعة" && shot filter-speed
tap "موقع 701" && shot site-callout-fixed
tap "الكل"
alive

step "Location and «display over other apps» (no accessibility service)"
for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION ACCESS_BACKGROUND_LOCATION; do
    adb shell pm grant $PKG android.permission.$p
done
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
adb shell appops set com.carunit.home SYSTEM_ALERT_WINDOW allow
adb shell am start -n $PKG/.SetupActivity > /dev/null 2>&1
sleep 4
shot cams-setup
back
alive

step "Ask about potential sites every time (the default is never)"
adb shell am start -n $PKG/.SettingsActivity > /dev/null 2>&1
sleep 3
adb shell input swipe 1600 620 1600 120 500; sleep 1
adb shell input swipe 1600 620 1600 120 500; sleep 1
tap "كل مرة" && shot ask-every-time
back

step "Bubble shapes from the settings"
geo 28.151079 40.847055
adb shell am start -n $PKG/.SettingsActivity > /dev/null 2>&1
sleep 3
tap "شريط" && sleep 1 && shot preview-bar
tap "لوحة" && sleep 1 && shot preview-sign
tap "كبير" && sleep 1 && shot preview-sign-large
tap "وسط"
tap "حلقة" && sleep 1 && shot preview-ring
back

step "Launcher with the camera card, clock faces and weather"
adb shell pm grant com.carunit.home android.permission.ACCESS_FINE_LOCATION
adb shell pm grant com.carunit.home android.permission.ACCESS_COARSE_LOCATION
adb shell cmd package set-home-activity com.carunit.home/.HomeActivity
adb shell input keyevent KEYCODE_HOME
sleep 4
back
sleep 8
shot launcher
adb shell am start -n com.carunit.home/.SetupActivity > /dev/null 2>&1
sleep 3
adb shell input swipe 960 620 960 140 400
sleep 2
shot launcher-settings-clock
adb shell input swipe 960 620 960 200 400
sleep 2
shot launcher-settings-clock-2
adb shell input swipe 960 620 960 200 400
sleep 2
shot launcher-settings-clock-3
tap "شكل الساعة قلاب" && back && sleep 2 && shot launcher-flip
# The other new faces, chosen in the saved settings.
face() {
    adb shell am force-stop com.carunit.home
    local f=/data/data/com.carunit.home/shared_prefs/home.xml
    adb shell "sed -i '/name=\"clockStyle\"/d; s#</map>#<int name=\"clockStyle\" value=\"$1\" /></map>#' $f"
    adb shell input keyevent KEYCODE_HOME
    sleep 5
    shot "face-$2"
}
face 12 sky
face 13 words
face 15 chrono
face 17 star
face 23 moon
face 4 rings
adb shell cat /data/data/com.carunit.home/shared_prefs/home.xml 2> /dev/null | grep -E "wText|wTemp|wTime|clockStyle" | tee "$OUT/launcher-prefs.txt"

step "No position: the card says it is looking for it"
adb shell settings put secure location_mode 0
sleep 16
shot card-searching
adb shell settings put secure location_mode 3
sleep 4

step "Drive the test route"
mapfile -t ROUTE < "$DIR/route.txt"
for i in "${!ROUTE[@]}"; do
    start=$(date +%s%N)
    read -r lat lng <<< "${ROUTE[$i]}"
    geo "$lat" "$lng"
    case $i in
        8) shot launcher-card-far ;;
        24) shot launcher-card-near ;;
        38) shot launcher-card-close ;;
        44) adb shell am start -a android.settings.SETTINGS > /dev/null 2>&1 ;;
        50) shot sign-over-other-app ;;
        61) shot belt-bubble ;;
        64) adb shell input swipe 130 110 130 110 950 & ;;  # held: "not on my road"
        66) shot bubble-held ;;
        67) adb shell input tap 170 403 ;;  # «رجوع»
        75) shot maybe-bubble ;;
        84) adb shell am start -n $PKG/.DriveActivity > /dev/null 2>&1 ;;
        88) shot drive-screen ;;
        91) adb shell am start -a android.settings.SETTINGS > /dev/null 2>&1 ;;
        97) shot asked-after-passing ;;
        99) adb shell input tap 405 403 ;;  # «فيه كاميرا» on the question
        100) shot answered ;;
    esac
    took=$(( ($(date +%s%N) - start) / 1000000 ))
    if [ "$took" -lt 1000 ]; then sleep "$(awk "BEGIN{print (1000-$took)/1000}")"; fi
done
alive
sleep 2
adb shell am start -n $PKG/.MainActivity > /dev/null 2>&1
sleep 3
shot main-after-drive
alive

step "The position goes while driving: a sound and a note over the app in front, and again when it is back"
adb shell am start -a android.settings.SETTINGS > /dev/null 2>&1
read -r lat lng <<< "${ROUTE[60]}"; geo "$lat" "$lng"; sleep 1
read -r lat lng <<< "${ROUTE[61]}"; geo "$lat" "$lng"; sleep 1
read -r lat lng <<< "${ROUTE[62]}"; geo "$lat" "$lng"; sleep 1
adb shell settings put secure location_mode 0
sleep 21
shot no-position-note
adb shell settings put secure location_mode 3
sleep 2
for i in 63 64 65 66; do
    read -r lat lng <<< "${ROUTE[$i]}"; geo "$lat" "$lng"; sleep 1
done
sleep 3
shot position-back-note
adb shell cat /data/data/$PKG/files/events.txt 2> /dev/null | grep -E "التنبيهات واقفة|رجعت التنبيهات" | tail -4

step "The rear camera without reverse: from the dock, then held on the floating button over another app"
adb shell pm grant com.carunit.home android.permission.CAMERA
adb shell input keyevent KEYCODE_HOME
sleep 3
tap "الكاميرا الخلفية" && sleep 5 && shot rear-camera
tap "ملء الشاشة" && shot rear-camera-fill
tap "ملء الشاشة"
tap "إغلاق" && sleep 2 && shot rear-closed
adb shell am start -a android.settings.SETTINGS > /dev/null 2>&1
sleep 2
adb shell input swipe 40 360 40 360 1000
sleep 6
shot rear-over-app
adb shell input tap 1000 600
sleep 3
shot rear-back-to-app
adb shell ps -A 2> /dev/null | grep "carunit.home"
adb shell cat /data/data/com.carunit.home/files/events.txt 2> /dev/null | grep "الخلفية" | tail -6

step "The unit maker's own service (a stand-in for it): reverse closes the rear camera, and it waits for a picture"
adb install -r "$FAKE_APK"
adb shell input keyevent KEYCODE_HOME
sleep 3
tap "الكاميرا الخلفية" && sleep 4
adb shell am broadcast -a com.syu.ms.TEST --ei reverse 1 > /dev/null 2>&1
sleep 3
shot rear-gone-in-reverse
adb shell am start -n com.carunit.home/.RearCamActivity --ei blank 16 2>&1 | tail -1
sleep 9
shot rear-waiting
sleep 11
shot rear-picture-came
tap "إغلاق"
sleep 2
adb shell cat /data/data/com.carunit.home/files/events.txt 2> /dev/null | grep "الخلفية" | tail -6
adb logcat -d -s FakeUnit 2> /dev/null | tail -20

step "«Something happened now»: the mark in both diaries and the drive around it"
adb shell input tap 40 360
sleep 2
shot panel
adb shell input tap 318 480
sleep 24
shot marked
adb shell cat /data/data/com.carunit.home/files/events.txt 2> /dev/null | grep "صار شي" | tail -2
adb shell cat /data/data/$PKG/files/events.txt 2> /dev/null | grep "صار شي" | tail -2
adb shell head -c 700 /data/data/$PKG/files/tracks.txt 2> /dev/null; echo
adb shell grep -c . /data/data/$PKG/files/tracks.txt 2> /dev/null

step "The unit's own log, with the permission a command gives"
adb shell am start -n $PKG/.SetupActivity > /dev/null 2>&1
sleep 3
for k in 1 2; do adb shell input swipe 960 620 960 140 400; sleep 1; done
shot setup-no-log
tap "افتحه" && shot setup-doors
adb shell cat /data/data/$PKG/files/events.txt 2> /dev/null | grep "شاشات المسجل" | tail -1
adb shell pm grant $PKG android.permission.READ_LOGS
adb shell appops set $PKG GET_USAGE_STATS allow
sleep 4
adb shell input keyevent KEYCODE_HOME
sleep 30
alive
adb shell am start -n $PKG/.SetupActivity > /dev/null 2>&1
sleep 3
for k in 1 2; do adb shell input swipe 960 620 960 140 400; sleep 1; done
shot setup-log
adb shell ls -l /data/data/$PKG/files/
adb shell cat /data/data/$PKG/files/boots.txt 2> /dev/null | head -20
adb shell tail -5 /data/data/$PKG/files/syslog.txt 2> /dev/null
adb shell input keyevent KEYCODE_HOME

step "Speed limit sheet: drive mode's big button, then a long press on the launcher's card"
# Standing at the end of the route, a fresh fix every second (nothing alerting or flashing,
# so the screens can be read).
read -r lat lng <<< "${ROUTE[$((${#ROUTE[@]} - 1))]}"
( for k in $(seq 1 120); do adb emu geo fix "$lng" "$lat" 700 10 0 > /dev/null 2>&1; sleep 1; done ) &
standing=$!
sleep 3
adb shell am start -n $PKG/.DriveActivity > /dev/null 2>&1
sleep 3
shot drive-buttons
# The drive screen's map keeps moving, so it may give no dump: then press where things show.
tap "حد سرعة" || { echo "pressing the button where it shows"; adb shell input tap 456 643; }
sleep 2
shot limit-sheet
tap "90" || adb shell input tap 829 269
sleep 1
shot limit-chosen
tap "حفظ" || adb shell input tap 696 595
sleep 1
shot limit-saved
tap "تراجع" || adb shell input tap 688 424
sleep 1
shot limit-undone
sleep 2
back
adb shell input keyevent KEYCODE_HOME
sleep 3
shot launcher-standing
if ! hold "كرت الكاميرات"; then
    echo "card not in the dump: pressing where it shows"
    adb shell input swipe 440 611 440 611 1200
    sleep 2
fi
shot limit-from-card
tap "حفظ" && shot limit-from-card-saved && tap "تم"
sleep 1
shot launcher-after-limit
kill "$standing" 2> /dev/null
adb shell cat /data/data/$PKG/files/events.txt 2> /dev/null | grep -E "حد سرعة|ضغطة طويلة" | tail -10
adb shell cat /data/data/com.carunit.home/files/events.txt 2> /dev/null | grep -E "ضغطة طويلة|نافذة حد" | tail -3

step "Speed sign only: the countdown inside the sign"
adb shell am start -n $PKG/.SettingsActivity > /dev/null 2>&1
sleep 3
shot settings-last-alert
tap "لوحة السرعة بس"
adb shell am start -a android.settings.SETTINGS > /dev/null 2>&1
sleep 2
for i in $(seq 0 30); do
    start=$(date +%s%N)
    read -r lat lng <<< "${ROUTE[$i]}"
    geo "$lat" "$lng"
    if [ "$i" = 24 ]; then shot sign-countdown; fi
    took=$(( ($(date +%s%N) - start) / 1000000 ))
    if [ "$took" -lt 1000 ]; then sleep "$(awk "BEGIN{print (1000-$took)/1000}")"; fi
done
adb shell input keyevent KEYCODE_HOME
sleep 3
shot launcher-rings
alive

step "«Close all apps»: the cameras app comes back by itself and the card shows again"
adb shell am force-stop $PKG
sleep 1
echo "cams pid after force-stop: '$(adb shell pidof $PKG)'"
for i in $(seq 0 14); do
    read -r lat lng <<< "${ROUTE[$i]}"
    geo "$lat" "$lng"
    sleep 1
done
echo "cams pid 15 s later: '$(adb shell pidof $PKG)'"
shot after-close-all
alive

# Logs so far (a restart clears them).
adb logcat -d -b crash > "$OUT/crash.txt" 2> /dev/null
adb logcat -d -v threadtime 2> /dev/null | grep -E "carunit|AndroidRuntime|ActivityManager: (ANR|Process com.carunit)|FATAL" | tail -400 > "$OUT/logcat.txt"
c1=$(crashed)
a1=$(grep -c "ANR in com.carunit" "$OUT/logcat.txt")

step "Restart the unit: the card and the weather come back by themselves"
adb reboot
sleep 10
adb wait-for-device
for i in $(seq 1 60); do
    [ "$(adb shell getprop sys.boot_completed 2> /dev/null | tr -d '\r')" = "1" ] && break
    sleep 3
done
echo "booted after restart"
adb root > /dev/null 2>&1; sleep 3; adb wait-for-device
sleep 8
adb shell input keyevent 82
adb shell input keyevent KEYCODE_HOME
for i in $(seq 0 39); do
    read -r lat lng <<< "${ROUTE[$i]}"
    geo "$lat" "$lng"
    sleep 1
    if [ "$i" = 15 ]; then shot after-restart-15s; fi
done
shot after-restart-40s
alive
echo "--- cameras diary"
adb shell cat /data/data/$PKG/files/events.txt 2> /dev/null | tail -40
echo "--- launcher diary"
adb shell cat /data/data/com.carunit.home/files/events.txt 2> /dev/null | tail -40

step "What was kept of the run before the restart, and why the system says it started"
sleep 55
adb shell ls -l /data/data/$PKG/files/
adb shell cat /data/data/$PKG/files/boots.txt 2> /dev/null | tail -60 | cut -c1-200
adb shell "cat /data/data/$PKG/files/before-*.txt" 2> /dev/null | tail -12 | cut -c1-200
adb shell tail -8 /data/data/$PKG/files/syslog.txt 2> /dev/null | cut -c1-200

step "Export the report from the launcher settings: one file with both apps"
adb shell am start -n com.carunit.home/.SetupActivity --ez export true > /dev/null 2>&1
sleep 14
shot report-ready
adb shell ls -l /sdcard/Download/CarUnit/ 2>&1 | tail -3
rf=$(adb shell ls /sdcard/Download/CarUnit/ 2> /dev/null | tr -d '\r' | grep carunit-report | tail -1)
if [ -n "$rf" ]; then
    adb shell cat "/sdcard/Download/CarUnit/$rf" > "$OUT/report.txt" 2> /dev/null
    echo "report $rf: $(wc -c < "$OUT/report.txt") bytes, $(wc -l < "$OUT/report.txt") lines"
    grep -n "^## \|^=== \|^(not installed\|^(couldn't" "$OUT/report.txt" | head -60
    echo "--- what the maker's service said (expect 0:12, 0:50, 7:27, 7:1000), its apps, the firmware"
    grep -E "^(0|7):[0-9]+ = |^com\.syu|^trouble" "$OUT/report.txt" | head
    grep -A6 "the unit's firmware" "$OUT/report.txt" | head -8
else
    echo "NO REPORT IN DOWNLOADS"
fi
tap "مشاركة" && sleep 3 && shot report-share
adb shell input keyevent KEYCODE_BACK
sleep 1
adb shell input keyevent KEYCODE_BACK
sleep 1
step "Export from the cameras setup screen too"
adb shell am start -n $PKG/.SetupActivity --ez export true > /dev/null 2>&1
sleep 14
shot report-ready-cams
adb shell ls -l /sdcard/Download/CarUnit/ 2>&1 | tail -3
adb shell input keyevent KEYCODE_BACK
sleep 1
adb shell input keyevent KEYCODE_HOME
alive

step "Launcher settings: the cameras section with the reopen switch"
adb shell am start -n com.carunit.home/.SetupActivity > /dev/null 2>&1
sleep 3
for k in 1 2 3 4 5 6; do adb shell input swipe 960 620 960 140 400; sleep 1; done
shot launcher-settings-cams
adb shell input keyevent KEYCODE_BACK
sleep 1

step "The unit closed the cameras app and blocks every way back but its screens: the launcher reopens it"
# Link (binding) and Tracker (its service) refused, as the unit's power manager does.
adb shell pm disable com.carunit.cams/.Link > /dev/null 2>&1
adb shell pm disable com.carunit.cams/.Tracker > /dev/null 2>&1
adb shell am force-stop $PKG
sleep 2
adb shell input keyevent KEYCODE_HOME
sleep 10
shot kick-first-try
adb shell dumpsys activity activities 2> /dev/null | grep -m2 "mResumedActivity\|topResumedActivity"
alive
echo "-- launcher diary:"; adb shell cat /data/data/com.carunit.home/files/events.txt 2> /dev/null | tail -8
echo "-- cameras diary:"; adb shell cat /data/data/$PKG/files/events.txt 2> /dev/null | tail -5
# Now its service may start (as on the unit after a tap): the next try, a minute on, brings it back.
adb shell pm enable com.carunit.cams/.Tracker > /dev/null 2>&1
sleep 64
shot kick-second-try
adb shell dumpsys activity activities 2> /dev/null | grep -m2 "mResumedActivity\|topResumedActivity"
alive
echo "-- launcher diary:"; adb shell cat /data/data/com.carunit.home/files/events.txt 2> /dev/null | tail -10
echo "-- cameras diary:"; adb shell cat /data/data/$PKG/files/events.txt 2> /dev/null | tail -8
adb shell pm enable com.carunit.cams/.Link > /dev/null 2>&1
sleep 8
shot kick-linked-again

step "The check app: summary and the page of sudden restarts"
adb shell am start -n com.carunit.check/.MainActivity > /dev/null 2>&1
sleep 9
shot check-summary
tap "الانطفاء" && shot check-reboots
adb shell cat /data/data/$PKG/files/reboots.txt 2> /dev/null
adb shell input keyevent KEYCODE_HOME

step "Logs"
adb logcat -d -b crash >> "$OUT/crash.txt" 2> /dev/null
adb logcat -d -v threadtime 2> /dev/null | grep -E "carunit|AndroidRuntime|ActivityManager: (ANR|Process com.carunit)|FATAL" | tail -400 >> "$OUT/logcat.txt"
adb shell dumpsys window windows 2> /dev/null | grep -E "Window #|carunit" | grep -B1 carunit | head -40 > "$OUT/windows.txt"
rm -f "$OUT/ui.xml"
c=$(( c1 + $(crashed) ))
a=$(grep -c "ANR in com.carunit" "$OUT/logcat.txt")
echo "crashes: $c, not responding: $a"
if [ "$c" != "0" ] || [ "$a" != "0" ]; then
    cat "$OUT/crash.txt"
    exit 1
fi
echo "SMOKE OK"
