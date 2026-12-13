#!/bin/bash
# Puts the original home screen back and removes Glass Home. Run any time.
cd "$(dirname "$0")"
ADB=$PWD/platform-tools/adb; S=${1:-172.20.10.6}:5555
"$ADB" connect $S
"$ADB" -s $S shell pm enable com.dofun.variety
"$ADB" -s $S shell cmd package set-home-activity com.dofun.variety/com.dofun.overseasvariety.Launcher
"$ADB" -s $S uninstall com.glasshome.launcher
"$ADB" -s $S shell input keyevent KEYCODE_HOME
echo "### ORIGINAL HOME RESTORED"
