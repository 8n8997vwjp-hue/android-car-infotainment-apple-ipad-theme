#!/bin/bash
# Puts your Google Maps Platform key into Glass Home (glasshome/assets/maps-key.txt), then rebuilds + installs.
# Usage:  bash set-maps-key.sh AIza....        (remove it again:  bash set-maps-key.sh --remove)
cd "$(dirname "$0")"
F=glasshome/assets/maps-key.txt
if [ "$1" = "--remove" ]; then
  : > "$F"; echo "Key removed: the map goes back to OpenStreetMap after ./install-test.sh"; exit 0
fi
K="$(echo "$1" | tr -d '[:space:]')"
case "$K" in
  AIza*) ;;
  *) echo "That doesn't look like a Google key (it should start with AIza). Usage: bash set-maps-key.sh AIza..."; exit 1 ;;
esac
printf '%s' "$K" > "$F"
echo "Key saved in $F (only on this Mac and inside the app)."
echo "Now installing..."
./install-test.sh
