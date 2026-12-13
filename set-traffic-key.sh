#!/bin/bash
# Puts your free TomTom key into Glass Home (glasshome/assets/traffic-key.txt) for live traffic, then installs.
# Usage:  bash set-traffic-key.sh YOUR_KEY        (remove:  bash set-traffic-key.sh --remove)
cd "$(dirname "$0")"
F=glasshome/assets/traffic-key.txt
if [ "$1" = "--remove" ]; then : > "$F"; echo "Traffic key removed (after ./install-test.sh the map has no traffic)."; exit 0; fi
K="$(echo "$1" | tr -d '[:space:]')"
if [ ${#K} -lt 20 ]; then echo "That key looks too short. Usage: bash set-traffic-key.sh YOUR_TOMTOM_KEY"; exit 1; fi
printf '%s' "$K" > "$F"
echo "Key saved in $F (only on this Mac and inside the app). Installing..."
./install-test.sh
