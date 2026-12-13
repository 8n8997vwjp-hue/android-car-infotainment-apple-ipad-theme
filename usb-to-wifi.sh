#!/bin/bash
# One-time: over the USB cable, switch the head unit's ADB to Wi-Fi (port 5555). Changes nothing else on the unit.
cd "$(dirname "$0")"
ADB=$(command -v adb)
if [ -z "$ADB" ]; then
  if [ ! -x platform-tools/adb ]; then
    echo "### downloading Google's adb (platform-tools)"
    curl -sL -o pt.zip https://dl.google.com/android/repository/platform-tools-latest-darwin.zip && unzip -q -o pt.zip && rm pt.zip
  fi
  ADB=$PWD/platform-tools/adb
fi
{
echo "### adb: $ADB"
"$ADB" start-server
echo "### waiting for the unit on USB (tap ALLOW on the car screen if asked)"
for i in $(seq 1 30); do
  "$ADB" devices | grep -qw device$ && break; sleep 2
done
"$ADB" devices -l
if ! "$ADB" devices | grep -qw device$; then echo "### NOT FOUND on USB"; exit 1; fi
echo "### unit info"
"$ADB" shell getprop ro.build.version.release
"$ADB" shell getprop ro.product.model
"$ADB" shell getprop ro.build.display.id
IP=$("$ADB" shell ip -4 addr show wlan0 | awk '/inet /{print $2}' | cut -d/ -f1 | tr -d '\r')
echo "### unit wifi ip: $IP"
echo "### switching ADB to Wi-Fi"
"$ADB" tcpip 5555; sleep 4
"$ADB" connect "$IP:5555"; sleep 2
"$ADB" devices -l
echo "UNIT_IP=$IP" > unit-ip.txt
echo "### done - you can unplug the cable now"
} 2>&1 | tee logs/usb-to-wifi.log
