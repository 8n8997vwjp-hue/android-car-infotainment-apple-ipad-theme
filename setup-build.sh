#!/bin/bash
# One-time: downloads a Java JDK and Google's Android build tools into car-headunit/tools.
# Nothing is installed system-wide; delete the tools folder to remove everything.
set -e
cd "$(dirname "$0")"
mkdir -p tools logs
T=$PWD/tools
ARCH=$(uname -m); [ "$ARCH" = arm64 ] && JA=aarch64 || JA=x64
exec > >(tee logs/setup-build.log) 2>&1

if [ ! -x "$T/jdk/Contents/Home/bin/java" ]; then
  echo "### downloading Java 17 (Eclipse Temurin, $JA)"
  curl -fL -o jdk.tgz "https://api.adoptium.net/v3/binary/latest/17/ga/mac/$JA/jdk/hotspot/normal/eclipse"
  mkdir -p "$T/jdk-x" && tar -xzf jdk.tgz -C "$T/jdk-x" && rm jdk.tgz
  mv "$T"/jdk-x/*/ "$T/jdk" && rmdir "$T/jdk-x"
fi
export JAVA_HOME=$T/jdk/Contents/Home
"$JAVA_HOME/bin/java" -version

if [ ! -x "$T/sdk/cmdline-tools/latest/bin/sdkmanager" ]; then
  echo "### downloading Android command-line tools"
  curl -fL -o clt.zip https://dl.google.com/android/repository/commandlinetools-mac-11076708_latest.zip
  mkdir -p "$T/sdk/cmdline-tools" && unzip -q -o clt.zip -d "$T/sdk/cmdline-tools" && rm clt.zip
  mv "$T/sdk/cmdline-tools/cmdline-tools" "$T/sdk/cmdline-tools/latest"
fi
SDKM="$T/sdk/cmdline-tools/latest/bin/sdkmanager --sdk_root=$T/sdk"

echo
echo "### Google's Android SDK licence will now be shown. Read it and type  y  to accept (your choice)."
$SDKM --licenses

echo "### downloading Android 8.1 platform + build tools"
$SDKM "platforms;android-27" "build-tools;34.0.0"

ls "$T/sdk/platforms/android-27/android.jar" "$T/sdk/build-tools/34.0.0/d8" "$T/sdk/build-tools/34.0.0/aapt2" \
  && echo "### SETUP DONE"
