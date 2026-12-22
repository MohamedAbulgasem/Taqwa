#!/usr/bin/env bash
# The tests of the sample feed's broadcast (lib.sh store_feed), as feed.sh and shoot.sh send it, with
# no emulator and no device: the scripts are copied into a scratch repository whose SDK holds a fake
# adb, which records every call and keeps the clock it is set. They run with a scratch HOME and,
# first on PATH, an adb that only records that it ran and fails, so a bare `adb` never reaches the
# real one beside the phone plugged in. They hold that
#   - without IQAMA the broadcast is, whole, what it was before there was one, with SAMPLE and without;
#   - IQAMA=10 adds `--ei iqama 10` to it and nothing else, beside SAMPLE or alone, for feed.sh and for
#     shoot.sh awake and always-on, and feed.sh says so;
#   - an IQAMA that is not a whole number of minutes, 1 or more, is refused with nothing sent;
#   - every adb call but `devices` names emulator-5558, and none is a bare adb.
#
#   tools/watchface/feed-test.sh
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
WORK="$(cd "$(mktemp -d "${TMPDIR:-/tmp}/taqwa-feed-test.XXXXXX")" && pwd)"
trap 'rm -rf "$WORK"' EXIT

FAILS=0
pass() { echo "ok - $*"; }
fail() { echo "FAIL: $*"; FAILS=$((FAILS + 1)); }

REPO="$WORK/repo"
SDK="$WORK/sdk"
mkdir -p "$REPO/tools/watchface" "$SDK/platform-tools" "$WORK/home" "$WORK/path"
cp "$HERE/lib.sh" "$HERE/feed.sh" "$HERE/shoot.sh" "$REPO/tools/watchface/"
cat > "$SDK/platform-tools/adb" <<'EOF_ADB'
#!/usr/bin/env bash
F="$(cd "$(dirname "$0")/.." && pwd)"
echo "$*" >> "$F/calls.log"
trap '' PIPE
case "$*" in
    devices) printf 'List of devices attached\nKB2604110095\tdevice\nemulator-5558\tdevice\n' 2> /dev/null || true ;;
    *" emu avd name") printf 'Taqwa_Wear_OS_6\nOK\n' 2> /dev/null || true ;;
    # The clock runs a minute ahead of what it is set to, so that shoot.sh never waits.
    *" cmd alarm set-time "*) ms="${!#}"; echo $((ms / 1000 + 60)) > "$F/clock" ;;
    *" shell date +%s") cat "$F/clock" ;;
esac
exit 0
EOF_ADB
cat > "$WORK/path/adb" <<EOF_BARE
#!/usr/bin/env bash
echo "\$*" >> "$SDK/bare-adb.log"
exit 1
EOF_BARE
chmod +x "$SDK/platform-tools/adb" "$WORK/path/adb"

# Runs a script ($1, with its arguments) with the settings before `--`, for a minute at most (one that
# waits for ever fails with 142); its exit code is in $CODE, its output in $WORK/out.txt, and the
# broadcasts it sent in $SENT.
run() {
    local settings=()
    while [ "$1" != -- ]; do settings+=("$1"); shift; done
    shift
    rm -f "$SDK/calls.log" "$SDK/bare-adb.log" "$SDK/clock"
    touch "$SDK/calls.log"
    CODE=0
    env -u SAMPLE -u IQAMA -u KEEP_FEED ${settings[@]+"${settings[@]}"} PATH="$WORK/path:$PATH" HOME="$WORK/home" \
        ANDROID_HOME="$SDK" perl -e 'alarm shift; exec @ARGV' 60 \
        bash "$REPO/tools/watchface/$1" "${@:2}" > "$WORK/out.txt" 2>&1 || CODE=$?
    SENT="$(grep -F 'am broadcast' "$SDK/calls.log" || true)"
    if [ -e "$SDK/bare-adb.log" ]; then fail "$1 ran a bare adb: $(head -1 "$SDK/bare-adb.log")"; fi
    if grep -v -x 'devices' "$SDK/calls.log" | grep -v -q '^-s emulator-5558 '; then
        fail "$1 made a call that does not name emulator-5558"
    fi
}
# $1 what is held, $2 the broadcasts expected, one a line.
sends() {
    if [ "$CODE" -eq 0 ] && [ "$SENT" = "$2" ]; then
        pass "$1"
    else
        fail "$1 (exit $CODE)"
        printf 'expected %s\nsent     %s\n' "$2" "$SENT" | sed 's/^/    /'
        sed 's/^/    /' "$WORK/out.txt"
    fi
}

FEED="-s emulator-5558 shell am broadcast --include-stopped-packages -n world.taqwa.app/world.taqwa.app.wear.DebugFeedReceiver -a world.taqwa.app.wear.DEBUG_FEED --el epoch"
AT_1458=1792328280   # 14:58 on Sunday 18 October 2026 in Cape Town
AT_1613=1792332780   # 16:13

# 1. Without IQAMA, as it always was.
run -- feed.sh
sends "a plain feed.sh sends what it always sent" "$FEED $AT_1458"
if [ "$(cat "$WORK/out.txt")" = "sample feed stored for the day of 14:58" ]; then
    pass "and says what it always said"
else
    fail "a plain feed.sh says: $(cat "$WORK/out.txt")"
fi
run SAMPLE=ar-sa -- feed.sh 16:13
sends "SAMPLE= sends what it always sent" "$FEED $AT_1613 --es sample ar-sa"
run IQAMA= -- feed.sh 16:13
sends "an empty IQAMA is none" "$FEED $AT_1613"

# 2. With it.
run IQAMA=10 -- feed.sh 16:13
sends "IQAMA=10 gives the sample an iqama ten minutes after each adhan" "$FEED $AT_1613 --ei iqama 10"
if grep -q -x -F 'sample feed stored for the day of 16:13, an iqama 10 min after each adhan' "$WORK/out.txt"; then
    pass "and feed.sh says so"
else
    fail "feed.sh says: $(cat "$WORK/out.txt")"
fi
run IQAMA=5 SAMPLE=ar-ly12 -- feed.sh 16:13
sends "beside SAMPLE=, both are sent" "$FEED $AT_1613 --es sample ar-ly12 --ei iqama 5"
run IQAMA=10 SAMPLE=ar-ly12 -- shoot.sh "$WORK/shots" window 16:13
sends "shoot.sh sends the same, for the awake picture and for the always-on one" \
    "$(printf '%s\n%s' "$FEED $AT_1613 --es sample ar-ly12 --ei iqama 10" "$FEED $AT_1613 --es sample ar-ly12 --ei iqama 10")"

# 3. An IQAMA that is no number of minutes.
for bad in 0 -5 ten 1.5 '10 20' '10;reboot'; do
    run "IQAMA=$bad" -- feed.sh 16:13
    if [ "$CODE" -eq 2 ] && [ -z "$SENT" ]; then
        pass "IQAMA='$bad' is refused, and nothing is sent"
    else
        fail "IQAMA='$bad': exit $CODE, sent: ${SENT:-nothing}"
    fi
done

if [ "$FAILS" -eq 0 ]; then echo "feed-test.sh: PASS"; else echo "feed-test.sh: $FAILS FAIL"; exit 1; fi
