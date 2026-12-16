#!/bin/bash
# Frames the captured languages for both stores into docs/store/screenshots, which is checked
# in: Play at 1080x1920 for the ten languages (8 per language, Play's limit: no Tasbeeh, whose
# place the Adhkar took in 1.1.0), the App Store at 1320x2868 for nine (8 per language, no Qibla:
# the simulator has no compass). App Store Connect offers no Persian localization, so a Persian
# iPhone capture is never framed. Captions come from docs/store/listing/<lang>.md.
#
# Only what build/store-shots holds is framed, each capture over its own picture, and nothing is
# deleted: a language with no captures there, or a shot with no capture, keeps its framed file as
# it is. So a checkout that holds some languages' captures (or a few shots re-taken with ONLY=)
# never wipes the other pictures.
#
# The sets live in the repo so that a feature which changes a screen changes its store shot in
# the same commit: re-shoot that screen (ONLY="2-notifications" tools/store/capture-android.sh …,
# and capture-ios.sh), run this, commit, and upload the changed files to each store by hand.
# `git status docs/store/screenshots` is the list of what to upload.
#
#   tools/store/assemble.sh
ROOT=$(cd "$(dirname "$0")/../.." && pwd); IN=$ROOT/build/store-shots; OUT=$ROOT/docs/store/screenshots
PLAY_LANGS="en ar fr tr id ur bn fa ms hi"
APPSTORE_LANGS="en ar fr tr id ur bn ms hi"

# frame <store> <lang> <captures> <WxH> <left out>: frames that language's captures for the store,
# all but the one the store leaves out; with none, says so and leaves its pictures alone.
frame() {
  local store=$1 lang=$2 src=$3 size=$4 skip=$5 tmp f n=0
  tmp=$(mktemp -d)
  for f in "$src"/*.png; do
    [ -f "$f" ] || continue
    [ "$(basename "$f")" = "$skip" ] && continue
    cp "$f" "$tmp/"; n=$((n + 1))
  done
  if [ "$n" = 0 ]; then
    echo "$store $lang: no captures in build/store-shots, its pictures kept as they are"
  elif ! python3 "$ROOT/tools/store/frame.py" "$lang" "$tmp" "$OUT/$store/$lang" "$size"; then
    rm -rf "$tmp"; echo "frame.py failed for $store $lang" >&2; exit 1
  fi
  rm -rf "$tmp"
}

for L in $PLAY_LANGS; do frame play "$L" "$IN/android/$L" 1080x1920 7-tasbeeh.png; done
for L in $APPSTORE_LANGS; do frame appstore "$L" "$IN/ios/$L" 1320x2868 6-qibla.png; done
if [ -d "$IN/ios/fa" ]; then echo "appstore fa: not framed, App Store Connect has no Persian localization"; fi
echo "play: $(find "$OUT/play" -name '*.png' 2>/dev/null | wc -l | tr -d ' ') files, appstore: $(find "$OUT/appstore" -name '*.png' 2>/dev/null | wc -l | tr -d ' ') files, $(du -sh "$OUT" | cut -f1)"
