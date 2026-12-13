#!/bin/bash
# Builds and installs Glass Walls (the wallpaper app) on the unit, and lets it write the wallpaper for Glass Home.
cd "$(dirname "$0")"
ADB=$PWD/platform-tools/adb; S=${1:-172.20.10.6}:5555; P=com.glasshome.walls
bash build-walls.sh || { echo "### BUILD FAILED - nothing installed"; exit 1; }
exec > >(tee logs/install-walls.log) 2>&1
IP=${S%:5555}
if ! nc -z -G 2 -w 2 $IP 5555 >/dev/null 2>&1; then
  echo "### unit not at $IP - looking for it on this Wi-Fi..."
  NET=$(ipconfig getifaddr en0 | cut -d. -f1-3); IP=""
  for i in $(seq 1 254); do
    ( nc -z -G 1 -w 1 $NET.$i 5555 >/dev/null 2>&1 && echo $NET.$i > /tmp/glass-car-ip ) &
    (( i % 64 == 0 )) && wait
  done; wait
  [ -f /tmp/glass-car-ip ] && IP=$(cat /tmp/glass-car-ip) && rm -f /tmp/glass-car-ip
  [ -z "$IP" ] && { echo "### CAR NOT FOUND on this Wi-Fi (car on, same hotspot, wireless ADB on)"; exit 1; }
  echo "### found the unit at $IP"; S=$IP:5555
fi
"$ADB" connect $S
"$ADB" -s $S get-state || { echo "### NOT CONNECTED (allow the 'USB debugging' pop-up on the car screen, then run again)"; exit 1; }
echo "### installing"
"$ADB" -s $S install -r GlassWalls.apk || { sleep 2; "$ADB" -s $S install --no-streaming -r GlassWalls.apk; } || exit 1
echo "### permissions"
for perm in WRITE_EXTERNAL_STORAGE READ_EXTERNAL_STORAGE; do "$ADB" -s $S shell pm grant $P android.permission.$perm; done
"$ADB" -s $S shell mkdir -p /sdcard/GlassHome
echo "### DONE: open Glass Walls from Apps, or Appearance > Wallpaper > More... on Glass Home"
