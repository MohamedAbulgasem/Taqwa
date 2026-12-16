#!/usr/bin/env bash
# Tests tools/watchface/get-system-fonts.sh in scratch folders, with no device: ANDROID_HOME points
# nowhere, so its emulator fallback can never reach a running emulator.
#   - --check refuses an empty cache, naming both pinned fonts, and a changed font;
#   - a fetch takes each font from a layoutlib folder (TAQWA_LAYOUTLIB_FONTS) that holds it with the
#     pinned SHA-256, and --check then passes;
#   - a layoutlib file with another SHA-256 is not taken, nothing is left in the cache for it, and
#     the run exits 1 (the emulator fallback finds no emulator);
#   - an unknown argument exits 2.
# The real files come from Android Studio's layoutlib fonts or the fit tools' cache, whichever holds
# them pinned.
#
#   bash tools/watchface/get-system-fonts-test.sh
set -uo pipefail
cd "$(dirname "$0")/../.."

SCRIPT=tools/watchface/get-system-fonts.sh
NAMES=(NotoSansBengaliUI-VF.ttf NotoSansDevanagariUI-VF.ttf)
CANDIDATES=("${TAQWA_LAYOUTLIB_FONTS:-/Applications/Android Studio.app/Contents/plugins/design-tools/resources/layoutlib/data/fonts}"
            "${TAQWA_SYSTEM_FONTS:-$HOME/.cache/taqwa-watchface-tools/fonts}")
WORK=$(mktemp -d "${TMPDIR:-/tmp}/taqwa-system-fonts-test.XXXXXX")
trap 'rm -rf "$WORK"' EXIT

FAILS=0
pass() { echo "ok - $*"; }
fail() { echo "FAIL: $*"; FAILS=$((FAILS + 1)); }
indent() { sed 's/^/    /'; }
fonts() { # cache, layoutlib, then the script's arguments
    local cache="$1" lib="$2"
    shift 2
    TAQWA_SYSTEM_FONTS="$cache" TAQWA_LAYOUTLIB_FONTS="$lib" ANDROID_HOME=/nonexistent bash "$SCRIPT" "$@" 2>&1
}
pinned() { grep -o "\"$1 [0-9a-f]*\"" "$SCRIPT" | tr -d '"' | cut -d' ' -f2; }

# the real files, each from the first candidate that holds it pinned
mkdir -p "$WORK/real"
for name in "${NAMES[@]}"; do
    for dir in "${CANDIDATES[@]}"; do
        if [ -f "$dir/$name" ] && [ "$(shasum -a 256 "$dir/$name" | cut -d' ' -f1)" = "$(pinned "$name")" ]; then
            cp "$dir/$name" "$WORK/real/"
            break
        fi
    done
    [ -f "$WORK/real/$name" ] || fail "no pinned $name in Android Studio's layoutlib fonts or the fit tools' cache"
done

mkdir -p "$WORK/empty" "$WORK/none"
status=0
out=$(fonts "$WORK/empty" "$WORK/none" --check) || status=$?
[ "$status" -eq 1 ] && grep -q NotoSansBengaliUI-VF.ttf <<< "$out" && grep -q NotoSansDevanagariUI-VF.ttf <<< "$out" \
    && pass "--check refuses an empty cache, naming both fonts" \
    || { fail "--check on an empty cache exits $status:"; echo "$out" | indent; }

mkdir -p "$WORK/changed"
cp "$WORK/real/"* "$WORK/changed/" 2> /dev/null
printf 'not the watch font\n' > "$WORK/changed/NotoSansDevanagariUI-VF.ttf"
status=0
out=$(fonts "$WORK/changed" "$WORK/none" --check) || status=$?
[ "$status" -eq 1 ] && grep -q 'NotoSansDevanagariUI-VF.ttf: changed' <<< "$out" \
    && pass "--check refuses a changed NotoSansDevanagariUI-VF.ttf" \
    || { fail "--check on a changed font exits $status:"; echo "$out" | indent; }

status=0
out=$(fonts "$WORK/fetched" "$WORK/real") || status=$?
[ "$status" -eq 0 ] && [ "$(grep -c 'copied from' <<< "$out")" -eq 2 ] \
    && cmp -s "$WORK/fetched/NotoSansBengaliUI-VF.ttf" "$WORK/real/NotoSansBengaliUI-VF.ttf" \
    && cmp -s "$WORK/fetched/NotoSansDevanagariUI-VF.ttf" "$WORK/real/NotoSansDevanagariUI-VF.ttf" \
    && pass "a fetch takes both fonts from a layoutlib folder that holds them pinned, with no device" \
    || { fail "a fetch from the layoutlib folder exits $status:"; echo "$out" | indent; }
status=0
out=$(fonts "$WORK/fetched" "$WORK/none" --check) || status=$?
[ "$status" -eq 0 ] && pass "--check passes on the fetched fonts" \
    || { fail "--check on the fetched fonts exits $status:"; echo "$out" | indent; }

mkdir -p "$WORK/wronglib" "$WORK/partial"
cp "$WORK/real/NotoSansBengaliUI-VF.ttf" "$WORK/wronglib/" 2> /dev/null
printf 'another font\n' > "$WORK/wronglib/NotoSansDevanagariUI-VF.ttf"
status=0
out=$(fonts "$WORK/partial" "$WORK/wronglib") || status=$?
[ "$status" -eq 1 ] && grep -q 'NotoSansDevanagariUI-VF.ttf: .* not taken' <<< "$out" \
    && [ ! -e "$WORK/partial/NotoSansDevanagariUI-VF.ttf" ] && [ ! -e "$WORK/partial/NotoSansDevanagariUI-VF.ttf.part" ] \
    && pass "a layoutlib file that is not the pinned one is not taken, and the run fails without an emulator" \
    || { fail "a wrong layoutlib file exits $status, or was kept:"; echo "$out" | indent; ls "$WORK/partial" | indent; }

status=0
out=$(fonts "$WORK/empty" "$WORK/none" --help) || status=$?
[ "$status" -eq 2 ] && pass "an unknown argument exits 2" || { fail "--help exits $status:"; echo "$out" | indent; }

echo
if [ "$FAILS" -gt 0 ]; then
    echo "get-system-fonts-test.sh: $FAILS FAILED"
    exit 1
fi
echo "get-system-fonts-test.sh: all passed"
