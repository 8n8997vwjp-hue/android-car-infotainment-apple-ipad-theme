#!/bin/bash
# Runs adb jobs on the car through this Mac, while this window stays open.
# A helper drops a one-line job in relay/jobs/; this script runs it here and writes the
# answer to relay/out/. Only these jobs are allowed - nothing else ever runs:
#   adb <args>              -> platform-tools/adb -s <car> <args>   (args are not run by this Mac's shell)
#   screenshot <name>       -> relay/out/<name>.png of the car's screen
#   build.sh | install-test.sh | test-weather.sh  [args]
# Stop it any time with Ctrl+C.
cd "$(dirname "$0")"
ADB=$PWD/platform-tools/adb; S=${1:-172.20.10.6}:5555
mkdir -p relay/jobs relay/out relay/done
trap 'echo; echo "### relay stopped"; "$ADB" disconnect $S >/dev/null 2>&1; rm -f relay/RUNNING; exit 0' INT TERM
connect() { "$ADB" connect $S 2>&1 | grep -v "already connected" ; }
connect
echo "$S $(date +%s)" > relay/RUNNING
echo "### relay ON for $S - jobs in relay/jobs now run on the car. Ctrl+C to stop."
while true; do
  date +%s > relay/ALIVE
  for f in relay/jobs/*.job; do
    [ -e "$f" ] || continue
    id=$(basename "$f" .job); line=$(head -n 1 "$f"); mv "$f" relay/done/
    out=relay/out/$id.txt
    # split the line into words the way a shell would (quotes kept), without running it
    args=(); while IFS= read -r -d '' a; do args+=("$a"); done < <(printf '%s' "$line" | xargs printf '%s\0' 2>/dev/null)
    cmd=${args[0]}; rest=("${args[@]:1}")
    echo "[$(date +%H:%M:%S)] $id: $line"
    case "$cmd" in
      adb) connect >/dev/null
           perl -e 'alarm shift; exec @ARGV' 150 "$ADB" -s $S "${rest[@]}" > $out 2>&1; rc=$? ;;
      screenshot) n=${rest[0]//[^A-Za-z0-9_-]/}; [ -z "$n" ] && n=$id; connect >/dev/null
           perl -e 'alarm shift; exec @ARGV' 30 "$ADB" -s $S exec-out screencap -p > relay/out/$n.png 2> $out; rc=$?
           echo "relay/out/$n.png $(wc -c < relay/out/$n.png) bytes" >> $out ;;
      build.sh|install-test.sh|test-weather.sh|build-walls.sh|install-walls.sh|build-release.sh)
           perl -e 'alarm shift; exec @ARGV' 600 bash "./$cmd" "${rest[@]}" > $out 2>&1; rc=$? ;;
      *)   echo "refused: only adb / screenshot / build.sh / install-test.sh / test-weather.sh" > $out; rc=126 ;;
    esac
    echo "### EXIT $rc" >> $out
    echo "           -> exit $rc"
  done
  sleep 1
done
