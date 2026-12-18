#!/usr/bin/env bash
# ScummVM Duo: screenshot checks on a dual-screen device over adb.
#
# Starts each game of a list at one of its saves, takes a screenshot of both
# screens and compares them with earlier ones, so a change to the dual-screen
# code can be checked in many games at once.
#
#   screenshots.sh capture <list> <dir>       screenshots of every line of <list> into <dir>
#   screenshots.sh compare <reference> <new>  compares two such folders (SSIM, with ffmpeg)
#
# <list> has one shot per line: name, ScummVM target, save slot, and optionally
# seconds to wait after the start (default 10) and keys to press then, comma-separated
# Android key names, for example to close a notice the game shows at the start (the
# shot is taken 5 seconds later). '#' starts a comment.
#
#   dott-laundry   tentacle   1
#   mi2-start      monkey2    3   15
#   zak-towns      zak-fm     1   10   ENTER
#
# Needs adb (one device connected) and ffmpeg. The app is stopped before each
# shot, so anything not saved in a running game is lost. Set TOP_DISPLAY and
# BOTTOM_DISPLAY to SurfaceFlinger display ids if the guess below is wrong;
# THRESHOLD is the lowest SSIM that counts as unchanged (default 0.98).

set -euo pipefail

APP=app.scummvmduo
SPLASH=$APP/org.scummvm.scummvm.SplashActivity

usage() {
	sed -n '2,/^$/s/^# \{0,1\}//p' "$0"
	exit 2
}

# The internal display (HWC display 0) is the upper screen, the next one the lower
displays() {
	if [ -n "${TOP_DISPLAY:-}" ] && [ -n "${BOTTOM_DISPLAY:-}" ]; then
		echo "$TOP_DISPLAY $BOTTOM_DISPLAY"
		return
	fi
	adb shell dumpsys SurfaceFlinger --display-id | sed -n 's/^Display \([0-9]*\) .*/\1/p' | head -2 | tr '\n' ' '
}

wait_for_game() {
	for _ in $(seq 1 60); do
		if adb shell dumpsys activity activities | grep -q 'topResumedActivity.*ScummVMActivity'; then
			return 0
		fi
		sleep 1
	done
	return 1
}

capture() {
	local list=$1 dir=$2
	[ -f "$list" ] || { echo "No list: $list" >&2; exit 2; }
	mkdir -p "$dir"
	read -r top bottom <<<"$(displays)"
	[ -n "$bottom" ] || { echo "Found no second display" >&2; exit 1; }
	adb shell svc power stayon true
	trap 'adb shell svc power stayon false' EXIT

	local failed=0
	# The list on descriptor 3: adb reads standard input
	while read -r name target slot wait keys _ <&3; do
		case "$name" in ''|'#'*) continue ;; esac
		echo "== $name ($target, slot $slot)"
		adb shell am force-stop "$APP"
		adb logcat -b crash -c
		# Quoted for the device's shell, where '#' would start a comment
		adb shell "am start -a android.intent.action.VIEW -n $SPLASH -d 'scummvm:$target#slot=$slot'" >/dev/null
		if ! wait_for_game; then
			echo "   the game did not start" >&2
			failed=1
			continue
		fi
		sleep "${wait:-10}"
		if [ -n "$keys" ]; then
			for key in ${keys//,/ }; do
				adb shell input keyevent "KEYCODE_$key"
				sleep 1
			done
			sleep 5
		fi
		if adb logcat -d -b crash | grep -q "$APP"; then
			echo "   crashed:" >&2
			adb logcat -d -b crash | grep -m5 -A3 'FATAL\|Fatal signal' >&2 || true
			failed=1
			continue
		fi
		adb exec-out screencap -p -d "$top" >"$dir/$name-top.png"
		adb exec-out screencap -p -d "$bottom" >"$dir/$name-bottom.png"
	done 3<"$list"
	adb shell am force-stop "$APP"
	return $failed
}

ssim() {
	ffmpeg -hide_banner -nostats -i "$1" -i "$2" -lavfi ssim -f null - 2>&1 |
		sed -n 's/.*All:\([0-9.]*\).*/\1/p'
}

compare() {
	local ref=$1 new=$2 threshold=${THRESHOLD:-0.98} failed=0
	for img in "$new"/*.png; do
		local name
		name=$(basename "$img")
		if [ ! -f "$ref/$name" ]; then
			echo "new      $name"
			continue
		fi
		local score
		score=$(ssim "$ref/$name" "$img")
		if [ -z "$score" ]; then
			echo "SIZE     $name (the images differ in size)"
			failed=1
		elif awk -v s="$score" -v t="$threshold" 'BEGIN { exit !(s < t) }'; then
			echo "CHANGED  $name (SSIM $score)"
			failed=1
		else
			echo "ok       $name (SSIM $score)"
		fi
	done
	for img in "$ref"/*.png; do
		[ -f "$new/$(basename "$img")" ] || echo "missing  $(basename "$img")"
	done
	return $failed
}

case "${1:-}" in
	capture) [ $# -eq 3 ] || usage; capture "$2" "$3" ;;
	compare) [ $# -eq 3 ] || usage; compare "$2" "$3" ;;
	*) usage ;;
esac
