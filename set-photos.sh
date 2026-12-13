#!/bin/bash
# Copies photos for the StandBy "Photos" page to the car: bash set-photos.sh ~/Pictures/car/*.jpg   (reset: bash set-photos.sh reset)
cd "$(dirname "$0")"
ADB=$PWD/platform-tools/adb; S=${CAR:-172.20.10.6:5555}; D=/sdcard/GlassHome/photos
"$ADB" connect $S >/dev/null 2>&1
if [ "$1" = reset ]; then "$ADB" -s $S shell rm -rf $D; echo "photos removed"; exit 0; fi
[ $# -gt 0 ] || { echo "usage: bash set-photos.sh photo1.jpg photo2.jpg ..."; exit 1; }
"$ADB" -s $S shell mkdir -p $D
for f in "$@"; do
  case "$f" in
    *.heic|*.HEIC) sips -s format jpeg "$f" --out /tmp/gh-photo.jpg >/dev/null && "$ADB" -s $S push /tmp/gh-photo.jpg "$D/$(basename "${f%.*}").jpg" >/dev/null ;;
    *) "$ADB" -s $S push "$f" "$D/" >/dev/null ;;
  esac && echo "  added $(basename "$f")"
done
"$ADB" -s $S shell pm grant com.glasshome.launcher android.permission.READ_EXTERNAL_STORAGE 2>/dev/null
echo "Done. Open StandBy and swipe to the Photos page."
