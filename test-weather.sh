#!/bin/bash
# Shows every weather effect of Glass Home one after another, and takes a screenshot of each.
#   ./test-weather.sh              all effects, 12 s each, on the emulator (or the car if no emulator runs)
#   ./test-weather.sh rain         just one:  sun clouds partly night fog drizzle light-rain rain heavy-rain
#                                             storm hail light-snow snow heavy-snow
#   ./test-weather.sh real         back to the real weather
#   SECS=20 ./test-weather.sh      stay longer on each
# Build and install first (./preview.sh for the emulator, ./install-test.sh for the car).
cd "$(dirname "$0")"
T=$PWD/tools; ADB=$T/sdk/platform-tools/adb; [ -x "$ADB" ] || ADB=$PWD/platform-tools/adb
P=com.glasshome.launcher; SECS=${SECS:-12}
D=$("$ADB" devices | awk '/^emulator-/{print $1; exit}')
[ -z "$D" ] && D=$("$ADB" devices | awk 'NR>1 && $2=="device"{print $1; exit}')
[ -z "$D" ] && { echo "### no emulator or car connected (run ./preview.sh or ./install-test.sh first)"; exit 1; }
echo "### testing on $D"
"$ADB" -s $D logcat -c 2>/dev/null
dumplog() { sleep 6; "$ADB" -s $D logcat -d -v time -s GlassHome:* AndroidRuntime:E > logs/weather/logcat.txt 2>/dev/null; echo "  (log: logs/weather/logcat.txt)"; }
mkdir -p logs/weather

# name  open-meteo code  night?
ALL="sun:0:0 partly:2:0 clouds:3:0 night:0:1 fog:45:0 drizzle:53:0 light-rain:61:0 rain:63:0 heavy-rain:65:0
storm:95:0 hail:96:0 light-snow:71:0 snow:73:0 heavy-snow:75:0 night-rain:63:1 night-storm:95:1"

show() {   # name code night
  local n=$1 c=$2 nt=false; [ "$3" = 1 ] && nt=true
  "$ADB" -s $D shell am start -n $P/.MainActivity --ei wx $c --ez night $nt >/dev/null
  echo "  $n  (code $c$([ $nt = true ] && echo ', night'))"
}
shot() {
  "$ADB" -s $D shell screencap -p /sdcard/wx.png && "$ADB" -s $D pull /sdcard/wx.png "logs/weather/$1.png" >/dev/null
}

if [ "$1" = real ]; then
  "$ADB" -s $D shell am start -n $P/.MainActivity --ei wx -1 >/dev/null; echo "### back to the real weather"; exit 0
fi
for e in $ALL; do
  IFS=: read n c nt <<<"$e"
  [ -n "$1" ] && [ "$1" != "$n" ] && continue
  show $n $c $nt
  sleep 4; shot $n                       # effects need a moment to build up (drops on the glass, snow on icons)
  [ -n "$1" ] && { dumplog; echo "### showing '$n' - it stays until ./test-weather.sh real"; exit 0; }
  sleep $((SECS - 4))
done
dumplog
echo "### done - screenshots in logs/weather/   (./test-weather.sh real  = back to the real weather)"
