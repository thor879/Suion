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
adb shell am start -n $P/$A; sleep 25; shot home; echo "UI home"; texts
adb shell am start -a android.intent.action.VIEW -d "https://music.youtube.com/watch?v=dQw4w9WgXcQ" -n $P/$A; sleep 25; shot song; echo "UI song"; texts
B=$(adb shell cat /sdcard/ui.xml | grep -oE 'content-desc="(Volume|Position)"' | head -1)
if [ -z "$B" ]; then adb shell input tap $((W*35/100)) $((H*84/100)); sleep 5; fi
shot player; echo "UI player"; texts
b=$(adb shell cat /sdcard/ui.xml | grep -oE 'content-desc="Volume"[^>]*bounds="[^"]+"' | grep -oE 'bounds="[^"]+"' | grep -oE '[0-9]+' | tr '\n' ' ')
if [ -n "$b" ]; then
  set -- $b; Y=$((($2+$4)/2))
  adb shell input swipe $(($1+($3-$1)/3)) $Y $(($1+($3-$1)*2/3)) $Y 5000 & sleep 3.2; shot slider; wait
fi
for t in Lyrics Queue Cover; do
  b=$(adb shell cat /sdcard/ui.xml | grep -oE "content-desc=\"$t\"[^>]*bounds=\"[^\"]+\"" | tail -1 | grep -oE 'bounds="[^"]+"' | grep -oE '[0-9]+' | tr '\n' ' ')
  if [ -n "$b" ]; then set -- $b; adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); sleep 2; shot "$t"; fi
done
sleep 3; shot rest
adb logcat -d -s AndroidRuntime:E | tail -40
exit 0
