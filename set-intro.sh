#!/bin/bash
# Puts your own start-up video on the unit (plays full screen, sound off, then logo + "Drive safe").
#   ./set-intro.sh ~/Downloads/city-intro.mp4
#   ./set-intro.sh --remove        (back to the drawn car animation)
# If ffmpeg is installed (brew install ffmpeg) the video is first made unit-friendly:
# 1280x720, H.264, 30 fps, no sound, max 8 s.
cd "$(dirname "$0")"
ADB=$PWD/platform-tools/adb; S=${2:-172.20.10.6}:5555
"$ADB" connect $S >/dev/null; "$ADB" -s $S get-state >/dev/null || { echo "### NOT CONNECTED"; exit 1; }
if [ "$1" = "--remove" ]; then
  "$ADB" -s $S shell rm -f /sdcard/GlassHome/startup.mp4 && echo "### intro video removed"
else
  [ -f "$1" ] || { echo "usage: ./set-intro.sh /path/to/video.mp4"; exit 1; }
  SRC="$1"
  if command -v ffmpeg >/dev/null; then
    ffmpeg -y -loglevel error -i "$1" -t 8 -an -vf "scale=1280:720:force_original_aspect_ratio=decrease,pad=1280:720:(ow-iw)/2:(oh-ih)/2:black,fps=30" \
      -c:v libx264 -profile:v baseline -level 3.1 -pix_fmt yuv420p -crf 20 -movflags +faststart /tmp/glass-intro.mp4 && SRC=/tmp/glass-intro.mp4
  fi
  "$ADB" -s $S shell mkdir -p /sdcard/GlassHome
  "$ADB" -s $S push "$SRC" /sdcard/GlassHome/startup.mp4 && echo "### intro video set"
  "$ADB" -s $S shell am start -n com.glasshome.launcher/.MainActivity --es screen welcome-test >/dev/null
fi
"$ADB" disconnect $S >/dev/null 2>&1
