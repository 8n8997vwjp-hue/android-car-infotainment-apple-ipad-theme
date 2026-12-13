#!/bin/bash
# One-time: creates an Android emulator on this Mac with the head unit's screen (1280x720, 160 dpi),
# so Glass Home can be previewed here before installing it in the car. Everything stays in car-headunit/tools.
set -e
cd "$(dirname "$0")"
T=$PWD/tools; export JAVA_HOME=$T/jdk/Contents/Home; export ANDROID_SDK_ROOT=$T/sdk ANDROID_HOME=$T/sdk
export ANDROID_AVD_HOME=$T/avd; mkdir -p "$ANDROID_AVD_HOME" logs
SDKM="$T/sdk/cmdline-tools/latest/bin/sdkmanager --sdk_root=$T/sdk"
[ "$(uname -m)" = arm64 ] && ABI=arm64-v8a || ABI=x86_64
IMG="system-images;android-30;google_apis;$ABI"
exec > >(tee logs/setup-emulator.log) 2>&1
echo "### Google's licences may be shown again: type  y  to accept each one (your choice)."
$SDKM --licenses
echo "### downloading the emulator and an Android system image (about 1.5 GB, takes a while)"
$SDKM "emulator" "platform-tools" "$IMG"
echo "### creating the 'carunit' emulator"
echo no | "$T/sdk/cmdline-tools/latest/bin/avdmanager" create avd -n carunit -k "$IMG" -d "pixel" --force
CFG=$ANDROID_AVD_HOME/carunit.avd/config.ini
sed -i '' -e '/^hw.lcd.width/d' -e '/^hw.lcd.height/d' -e '/^hw.lcd.density/d' -e '/^skin\./d' -e '/^hw.initialOrientation/d' "$CFG"
cat >> "$CFG" <<CONF
hw.lcd.width=1280
hw.lcd.height=720
hw.lcd.density=160
hw.initialOrientation=landscape
skin.dynamic=yes
hw.keyboard=yes
hw.gps=yes
CONF
echo "### EMULATOR READY"
