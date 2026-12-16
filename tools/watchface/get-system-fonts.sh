#!/usr/bin/env bash
# The watch's own fonts the fit tools measure with, pinned by SHA-256:
#
#   tools/watchface/get-system-fonts.sh          # fetches any missing one (see below), checks each
#   tools/watchface/get-system-fonts.sh --check  # checks the cache alone, and touches no device
#
# The face bundles Manrope and Noto Sans Arabic (watchface/src/main/res/font), but a Bengali run is
# drawn in the watch's own Noto Sans Bengali UI and a Devanagari run in its Noto Sans Devanagari UI,
# which the face does not bundle (Wear OS 6's /system/etc/fonts.xml lists each script's "compact"
# family, the UI font, after its "elegant" one, the same for both scripts). hijri-fit.py,
# window-fit.py, moon-fit.py and date-fit.py read them with fonts=<dir>. Their Bengali measures were
# calibrated on the copy in emulator-5558's /system/fonts (Taqwa_Wear_OS_6). The Devanagari file is
# the same system image's, pinned on 7 December 2026 and never read from emulator-5558; Hindi forms
# were first drawn on an emulator of that image (an AVD of the Lead's) that day and looked at, but
# none is measured among moon-fit.py's CALIBRATION yet, so Hindi takes each curve's widest reading.
# The copies they measure with are these, and no others. This keeps them in ~/.cache/taqwa-watchface-tools/fonts (TAQWA_SYSTEM_FONTS),
# never in the repository, and checks each file against the SHA-256 written below.
# scripts/face-gate.sh runs --check, and refuses to start while a font is missing or changed.
#
# A missing font is taken from the first of these that holds it with the pinned SHA-256:
# 1. Android Studio's layoutlib fonts (TAQWA_LAYOUTLIB_FONTS, by default the folder named below),
#    which hold both files byte for byte as the watch has them, so no device is needed;
# 2. emulator-5558's /system/fonts (lib.sh's need_emulator: emulator-5558, the Taqwa AVD), so take
#    the wear-5558 lock for it; a pull changes nothing on the watch.
# A file that is not the pinned one is never kept: the watch's font changed, and the fit tools must be
# measured again on the new one before its hash is pinned here.
#
# Exits 0 when every font is in the cache and pinned, 1 otherwise, 2 on a wrong argument.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
DEST="${TAQWA_SYSTEM_FONTS:-$HOME/.cache/taqwa-watchface-tools/fonts}"
LAYOUTLIB="${TAQWA_LAYOUTLIB_FONTS:-/Applications/Android Studio.app/Contents/plugins/design-tools/resources/layoutlib/data/fonts}"

# name, its SHA-256. Bengali: emulator-5558's /system/fonts on 25 October 2026, the copy plan 2's fit
# reports measured (docs/superpowers/reports/2026-10-23-phone-forms-fit.md, "SHA-256 2df70a74…").
# Devanagari: read on 7 December 2026 from the Wear OS 6 system image the emulator boots (the SDK's
# system-images/android-36/android-wear-signed/arm64-v8a/system.img, its /system/fonts, read as
# files, no emulator started), where the Bengali file is the pinned one byte for byte too, and the
# same bytes as Android Studio's layoutlib copy.
FONTS=(
    "NotoSansBengaliUI-VF.ttf 2df70a74abd7c41da37684d212700bae874c2e10b0e432120c3fc6f7cdfdd621"
    "NotoSansDevanagariUI-VF.ttf bff82fa98d2a3d3b664f7d9df3265c3acb35848bafa61249f041df989bc230d7"
)

CHECK_ONLY=0
case "${1:-}" in
    "") ;;
    --check) CHECK_ONLY=1 ;;
    *) echo "usage: $0 [--check]" >&2; exit 2 ;;
esac

sha() { shasum -a 256 "$1" | cut -d' ' -f1; }

status=0
for entry in "${FONTS[@]}"; do
    name="${entry% *}"
    pinned="${entry#* }"
    file="$DEST/$name"
    if [ -f "$file" ] && [ "$(sha "$file")" = "$pinned" ]; then
        echo "$name: pinned ($pinned)"
        continue
    fi
    if [ -f "$file" ]; then
        what="changed: $file has SHA-256 $(sha "$file"), not the pinned $pinned"
    else
        what="missing: $file"
    fi
    if [ "$CHECK_ONLY" -eq 1 ]; then
        echo "$name: $what (tools/watchface/get-system-fonts.sh takes it from Android Studio's layoutlib" \
            "fonts, or pulls it with emulator-5558 up)" >&2
        status=1
        continue
    fi
    mkdir -p "$DEST"
    rm -f "$file.part"
    if [ -f "$LAYOUTLIB/$name" ]; then
        got="$(sha "$LAYOUTLIB/$name")"
        if [ "$got" = "$pinned" ]; then
            cp "$LAYOUTLIB/$name" "$file.part"
            mv "$file.part" "$file"
            echo "$name: copied from $LAYOUTLIB, pinned ($pinned)"
            continue
        fi
        echo "$name: $LAYOUTLIB holds SHA-256 $got, not the pinned $pinned; not taken" >&2
    fi
    # shellcheck source=lib.sh
    source "$HERE/lib.sh"
    need_emulator
    wadb pull "/system/fonts/$name" "$file.part" > /dev/null
    got="$(sha "$file.part")"
    if [ "$got" != "$pinned" ]; then
        rm -f "$file.part"
        echo "$name: changed on $SERIAL: SHA-256 $got, not the pinned $pinned; not kept." \
            "Measure the fit tools on it again before pinning its hash in $0" >&2
        status=1
        continue
    fi
    mv "$file.part" "$file"
    echo "$name: pulled from $SERIAL, pinned ($pinned)"
done
exit "$status"
