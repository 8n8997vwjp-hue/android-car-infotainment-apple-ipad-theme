#!/bin/bash
# Read-only: lists what the Mac sees on USB, to tell whether the head unit shows up at all.
cd "$(dirname "$0")"
{ echo "### $(date)"; system_profiler SPUSBDataType 2>/dev/null | grep -vE '^\s*$'; system_profiler SPUSBHostDataType 2>/dev/null | grep -vE '^\s*$'; platform-tools/adb devices -l; } 2>&1 | tee logs/usb-check.log
