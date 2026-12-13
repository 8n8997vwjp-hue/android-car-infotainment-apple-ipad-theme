#!/bin/bash
# Builds Glass Walls (glasswalls/) into GlassWalls.apk with the same tools as build.sh. Touches nothing on the car unit.
set -e
cd "$(dirname "$0")"
# build-release.sh points these at a cleaned copy; normally they are the usual folders
SRC=${GW_SRC:-glasswalls}; APK=${GW_APK:-GlassWalls.apk}
T=$PWD/tools; SDK=$T/sdk; BT=$SDK/build-tools/34.0.0; JAR=$SDK/platforms/android-27/android.jar
# signing: your own keystore password lives in signing.local (never committed): KS_PASS=...
[ -f signing.local ] && . ./signing.local
KS_PASS=${KS_PASS:-android}
export JAVA_HOME=$T/jdk/Contents/Home; export PATH=$JAVA_HOME/bin:$PATH
O=${GW_BUILD:-build-walls}; rm -rf $O; mkdir -p $O/classes logs
exec > >(tee logs/build-walls.log) 2>&1
VC=$(date +%y%m%d%H)
echo "### 1/5 resources"
"$BT/aapt2" compile --dir $SRC/res -o $O/res.zip
"$BT/aapt2" link -o $O/base.apk -I "$JAR" --manifest $SRC/AndroidManifest.xml -R $O/res.zip $( [ -d $SRC/assets ] && echo "-A $SRC/assets" ) --auto-add-overlay \
  --min-sdk-version 21 --target-sdk-version 27 --version-code $VC --version-name "1.$VC"
echo "### 2/5 compile java"
javac -source 8 -target 8 -bootclasspath "$JAR" -Xlint:-options -encoding UTF-8 -d $O/classes $(find $SRC/src -name '*.java')
echo "### 3/5 dex"
"$BT/d8" --release --min-api 21 --lib "$JAR" --output $O $(find $O/classes -name '*.class')
echo "### 4/5 package"
cp $O/base.apk $O/unsigned.apk
(cd $O && zip -q unsigned.apk classes.dex)
"$BT/zipalign" -f -p 4 $O/unsigned.apk $O/aligned.apk
echo "### 5/5 sign"
"$BT/apksigner" sign --ks glasshome.jks --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" --out "$APK" $O/aligned.apk
ls -la "$APK"
echo "### BUILD DONE (version $VC)"
