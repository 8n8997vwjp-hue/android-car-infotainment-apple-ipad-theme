#!/bin/bash
# Sets your own picture as the Glass Home background.
#   bash set-wallpaper.sh ~/Pictures/my-photo.jpg          -> car unit
#   bash set-wallpaper.sh ~/Pictures/my-photo.jpg emu      -> Mac emulator
#   bash set-wallpaper.sh reset [emu]                      -> back to the built-in background
cd "$(dirname "$0")"
ADB=$PWD/platform-tools/adb; P=com.glasshome.launcher; D=/sdcard/GlassHome
if [ "$2" = emu ] || [ "$1" = emu ]; then S=$("$ADB" devices | awk '/^emulator-/{print $1; exit}'); else S=172.20.10.6:5555; "$ADB" connect $S >/dev/null; fi
"$ADB" -s $S shell mkdir -p $D
"$ADB" -s $S shell pm grant $P android.permission.READ_EXTERNAL_STORAGE 2>/dev/null
"$ADB" -s $S shell rm -f $D/wallpaper.jpg $D/wallpaper.jpeg $D/wallpaper.png $D/wallpaper.webp
if [ "$1" != reset ]; then
  [ -f "$1" ] || { echo "### picture not found: $1"; exit 1; }
  ext=$(echo "${1##*.}" | tr 'A-Z' 'a-z'); [ "$ext" = heic ] && { sips -s format jpeg "$1" --out /tmp/gh-wall.jpg >/dev/null; set -- /tmp/gh-wall.jpg; ext=jpg; }
  "$ADB" -s $S push "$1" $D/wallpaper.$ext >/dev/null && echo "### wallpaper copied"
fi
"$ADB" -s $S shell am force-stop $P
"$ADB" -s $S shell am start -n $P/.MainActivity >/dev/null
sleep 4
"$ADB" -s $S shell screencap -p /sdcard/w.png && "$ADB" -s $S pull /sdcard/w.png logs/wallpaper-check.png >/dev/null && "$ADB" -s $S shell rm /sdcard/w.png
echo "### DONE (screenshot: logs/wallpaper-check.png)"
