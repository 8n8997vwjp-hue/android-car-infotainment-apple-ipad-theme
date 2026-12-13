#!/bin/bash
# Finds the car head unit on this Wi-Fi/hotspot (ADB port 5555) and reads its real model/Android version. Read-only.
cd "$(dirname "$0")"
T=$HOME/Documents/cleanyourtv/tools
NET=$(ipconfig getifaddr en0 | cut -d. -f1-3)
{
echo "### mac ip: $(ipconfig getifaddr en0)"
echo "### scanning $NET.1-254 for port 5555"
for i in $(seq 1 254); do
  ( ip=$NET.$i; nc -z -G 1 -w 1 $ip 5555 >/dev/null 2>&1 && echo "FOUND $ip" ) &
  (( i % 64 == 0 )) && wait
done; wait
echo "### arp"; arp -an | grep -v incomplete
for ip in $(grep -h '^FOUND' logs/scan.tmp 2>/dev/null); do :; done
echo "### done"
} 2>&1 | tee logs/scan.tmp
for ip in $(grep '^FOUND' logs/scan.tmp | awk '{print $2}'); do
  echo "### probing $ip (allow the popup on the car screen if it appears)"
  TV_HOST=$ip $T/venv/bin/python -I $T/tv.py --probe
done 2>&1 | tee -a logs/scan.tmp
mv logs/scan.tmp logs/find-car.log
