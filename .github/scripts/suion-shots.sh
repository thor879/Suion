#!/usr/bin/env bash
# Opens a song and prints small screenshots into the job log.
P=com.suion.music.debug
A=com.convx.music.MainActivity
# The software renderer is slow and animations never settle, so every call has a limit.
LIMIT=40
adb() { timeout -k 5 "$LIMIT" "$(type -P adb)" "$@" < /dev/null; }
shot() {
  echo "STEP $1 $(date +%T)"
  adb exec-out screencap -p > "$1.png"
  convert "$1.png" -resize 640x -quality 82 "$1.jpg"
  echo "SHOT $1 BEGIN"; base64 -w 200 "$1.jpg"; echo "SHOT $1 END"
}
texts() {
  adb shell uiautomator dump /sdcard/ui.xml 2>&1 | tail -1
  adb shell cat /sdcard/ui.xml | grep -oE '(text|content-desc)="[^"]+"[^>]*bounds="[^"]+"' | sed -E 's/ .*bounds=/ /' | head -50
}
which convert > /dev/null || sudo apt-get install -y -qq imagemagick > /dev/null
LIMIT=240
adb install -r -g app/build/outputs/apk/x86_64Foss/debug/*.apk
LIMIT=40
read -r W H < <(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1 | tr x ' ')
echo "SIZE $W $H"
adb shell wm size 720x1600; adb shell wm density 280; W=720; H=1600; sleep 3
tap() { # taps the last element with this description or text
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  local b; b=$(adb shell cat /sdcard/ui.xml | grep -oE "(content-desc|text)=\"$1\"[^>]*bounds=\"[^\"]+\"" | tail -1 | grep -oE 'bounds="[^"]+"' | grep -oE '[0-9]+' | tr '\n' ' ')
  [ -n "$b" ] || { echo "NOT FOUND $1"; return 1; }
  set -- $b; adb shell input tap $((($1+$3)/2)) $((($2+$4)/2))
}
adb root; sleep 4; adb shell cmd uimode night yes
adb shell am start -n $P/com.convx.music.WelcomeActivity --ez FORCE_SHOW true; sleep 14; shot welcome
adb shell am start -n $P/$A; sleep 22; shot home
for s in Radio Library Explore Search; do tap "$s"; sleep 6; shot "$s"; done
adb shell am force-stop $P; adb shell am start -n $P/$A; sleep 14; tap Library; sleep 3; tap Playlists; sleep 5; shot playlists
adb shell am force-stop $P; adb shell am start -n $P/$A; sleep 14; tap Account || tap Settings; sleep 5; shot settings
adb shell cmd uimode night no; sleep 4; shot settings-light
adb shell am force-stop $P; adb shell am start -n $P/$A; sleep 16; shot home-light; tap Search; sleep 6; shot search-light
adb shell cmd uimode night yes; sleep 2
adb shell am start -a android.intent.action.VIEW -d "https://music.youtube.com/watch?v=dQw4w9WgXcQ" -n $P/$A; sleep 20; shot mini; tap "Never Gonna Give You Up"; sleep 6; shot player
adb logcat -d -s AndroidRuntime:E | tail -40
exit 0
