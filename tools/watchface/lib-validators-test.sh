#!/usr/bin/env bash
# lib-validators.sh's tests, of how it fetches and pins Google's validators, with no network, no Java
# and none of Google's files: validate.sh and lib-validators.sh are copied into a scratch repository,
# and `validate.sh --schema-only` runs there with a scratch HOME and, first on PATH, a curl that
# serves a small jar made here and a java that keeps the jar it is given and passes the face. The
# scratch copy is pinned as a person pins the real one, with the value its own message gives. They
# hold that
#   - a checker that is not the pinned one is refused, and the message says to read what changed and
#     pin the new value, with that value, Google's version and the file to pin it in;
#   - a rebuild of the pinned checker passes: other times, other compression, another order of its
#     entries, another version, each alone and all together;
#   - java runs the very file whose SHA-256 is pinned, never the download, and that file holds every
#     entry of the jar, the manifest's "Version:" line alone in other words;
#   - a changed class, an added, a missing and a renamed entry, a name that goes on behind a NUL,
#     another Main-Class and an added Class-Path are each refused as not the pinned checker, and two
#     entries of one name, an encrypted entry, one that cannot be read and a file that is no jar each
#     for its own reason; java runs none of them;
#   - nothing is downloaded while the pinned copy is in the cache; half a copy is never run, and is
#     fetched again; a file under the name the cache had before this pin is neither run nor touched;
#     a changed checker's copy is kept, so that it runs with no second download once its value is
#     pinned, and the copy pinned before it still serves a checkout that pins that one; a download
#     that breaks off leaves nothing; two runs at once both pass;
#   - each python3 here (on a Mac, the system's 3.9 beside a newer one) makes the same copy;
#   - validator-push-cli is pinned by its file's own SHA-256, as it came.
#
#   tools/watchface/lib-validators-test.sh
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
WORK="$(cd "$(mktemp -d "${TMPDIR:-/tmp}/taqwa-lib-validators-test.XXXXXX")" && pwd)"
trap 'rm -rf "$WORK"' EXIT

FAILS=0
pass() { echo "ok - $*"; }
fail() { echo "FAIL: $*"; FAILS=$((FAILS + 1)); }
indent() { sed 's/^/    /'; }
sha() { shasum -a 256 "$1" | cut -d' ' -f1; }

# The scratch repository: the two scripts, and as much of a face as validate.sh reads.
REPO="$WORK/repo"
LIB="$REPO/tools/watchface/lib-validators.sh"
CACHE="$WORK/home/.cache/taqwa-watchface-tools"
mkdir -p "$REPO/tools/watchface" "$REPO/watchface/src/main/res/raw" "$WORK/path"
cp "$HERE/validate.sh" "$HERE/lib-validators.sh" "$REPO/tools/watchface/"
echo '<WatchFace/>' > "$REPO/watchface/src/main/res/raw/watchface.xml"
cat > "$REPO/watchface/src/main/AndroidManifest.xml" <<'EOF'
<property android:name="com.google.wear.watchface.format.version"
    android:value="2" />
EOF

# The curl: it notes each call and serves served.jar. With none there it fails as curl does without a
# network; beside a file named breaks-off it serves a part and fails; beside one named two-at-once it
# waits, before it serves, for a second curl to have been called.
cat > "$WORK/path/curl" <<'EOF'
#!/usr/bin/env bash
W="$(cd "$(dirname "$0")/.." && pwd)"
echo "$*" >> "$W/curl.log"
while [ "$#" -gt 1 ]; do
    if [ "$1" = -o ]; then out="$2"; fi
    shift
done
if [ ! -f "$W/served.jar" ]; then echo "curl: (6) Could not resolve host" >&2; exit 6; fi
if [ -f "$W/breaks-off" ]; then
    head -c 400 "$W/served.jar" > "$out"
    echo "curl: (18) transfer closed" >&2
    exit 18
fi
if [ -f "$W/two-at-once" ]; then
    for _ in $(seq 100); do
        if [ "$(grep -c . "$W/curl.log")" -ge 2 ]; then break; fi
        sleep 0.1
    done
fi
cat "$W/served.jar" > "$out"
EOF
# The java, called as `java -jar <jar> <format version> <watchface.xml>`: it notes which jar it was
# given, keeps a copy of it, and passes the face.
cat > "$WORK/path/java" <<'EOF'
#!/usr/bin/env bash
W="$(cd "$(dirname "$0")/.." && pwd)"
if [ "$#" -ne 4 ] || [ "$1" != -jar ]; then echo "java: $*" >&2; exit 1; fi
echo "$2" >> "$W/java.log"
cat "$2" > "$W/ran.jar"
echo "PASSED"
EOF
chmod +x "$WORK/path/curl" "$WORK/path/java"

# jar.py <out.jar> [<change>=<value>...]: a small checker's jar, made as Google's build makes the real
# one, with the changes named.
cat > "$WORK/jar.py" <<'EOF'
import sys
import warnings
import zipfile

warnings.simplefilter("ignore")  # zipfile's warning of a doubled name, which one jar has on purpose
out = sys.argv[1]
change = dict(word.split("=", 1) for word in sys.argv[2:])
CHECKER = b"how it checks a face. "
manifest = "Manifest-Version: 1.0\r\nMain-Class: %s\r\nVersion: %s\r\n" % (
    change.get("main", "example.Checker"), change.get("version", "1.7.1"))
if "classpath" in change:
    manifest += "Class-Path: %s\r\n" % change["classpath"]
entries = [
    ["META-INF/", b""],
    ["META-INF/MANIFEST.MF", (manifest + "\r\n").encode()],
    ["example/", b""],
    ["example/Log.class", b"how it says what it found. " * 9],
    ["example/Checker.class", change.get("checker", "").encode() or CHECKER * 9],
    ["schemas/docs.zip", b"the schemas it checks with. " * 9],
]
entries = [entry for entry in entries if entry[0] != change.get("missing")]
for entry in entries:
    if entry[0] == change.get("renamed"):
        entry[0] = "example/Renamed.class"
    if entry[0] == change.get("longer"):
        entry[0] += "~x"
if "added" in change:
    entries.append([change["added"], b"one more class"])
if change.get("order") == "other":
    entries.reverse()
stored = change.get("compression") == "none" or "spoilt" in change
with zipfile.ZipFile(out, "w") as jar:
    for name, data in entries:
        info = zipfile.ZipInfo(name, (int(change.get("year", 2026)), 12, 18, 8, 17, 10))
        info.compress_type = zipfile.ZIP_STORED if stored else zipfile.ZIP_DEFLATED
        jar.writestr(info, data)
        if name == change.get("encrypted"):
            info.flag_bits |= 1  # goes into the jar's list of its entries, written as it closes
if "spoilt" in change:  # the checker's class, once the jar has its CRC-32
    with open(out, "rb") as jar:
        whole = jar.read()
    with open(out, "wb") as jar:
        jar.write(whole.replace(CHECKER, CHECKER.upper()))
if "longer" in change:  # a name that goes on behind a NUL, where Python's `filename` ends it
    with open(out, "rb") as jar:
        whole = jar.read()
    name = change["longer"].encode()
    with open(out, "wb") as jar:
        jar.write(whole.replace(name + b"~x", name + b"\0x"))
EOF
# holds.py <ran.jar> <served.jar>: the two hold the same entries, but for the manifest's version.
cat > "$WORK/holds.py" <<'EOF'
import re
import sys
import zipfile


def held(path):
    with zipfile.ZipFile(path) as jar:
        return sorted((entry.filename, re.sub(rb"(?m)^Version: [^\r\n]+", b"", jar.read(entry)))
                      for entry in jar.infolist())


sys.exit(held(sys.argv[1]) != held(sys.argv[2]))
EOF

empty_cache() { rm -rf "$WORK/home"; mkdir -p "$WORK/home"; }
no_network() { rm -f "$WORK/served.jar"; }
# serve [<change>=<value>...]: the jar Google's release page serves from now on.
serve() { python3 -I "$WORK/jar.py" "$WORK/served.jar" "$@"; }
here() { (cd "$WORK" && HOME="$WORK/home" PATH="$WORK/path:$PATH" bash "$@"); }
validate() { here "$REPO/tools/watchface/validate.sh" --schema-only; }
forget() { rm -f "$WORK/curl.log" "$WORK/java.log" "$WORK/ran.jar"; }
# check: runs validate.sh; its exit status is in $STATUS, and what it said in out.txt.
check() {
    forget
    STATUS=0
    validate > "$WORK/out.txt" 2>&1 || STATUS=$?
}
# fresh [<change>=<value>...]: the check on a machine whose cache is empty, when that jar is served.
fresh() { empty_cache; serve "$@"; check; }

said() { grep -qF -- "$1" "$WORK/out.txt"; }
downloads() { { cat "$WORK/curl.log" 2> /dev/null || true; } | grep -c . || true; }
cached() { find "$WORK/home" -type f; }
ran_nothing() { [ ! -e "$WORK/java.log" ]; }
# ran <value>: validate.sh passed, and the jar java ran is the file whose SHA-256 is the value.
ran() { [ "$STATUS" -eq 0 ] && [ -f "$WORK/ran.jar" ] && [ "$(sha "$WORK/ran.jar")" = "$1" ]; }
# The new value the message gives, and a person's pin of a value in the scratch lib-validators.sh.
new_value() { { grep -o 'SHA-256 [0-9a-f]\{64\}' "$WORK/out.txt" || true; } | head -1 | cut -d' ' -f2; }
pin() { sed "s/^WFF_SHA256=.*/WFF_SHA256=$1/" "$HERE/lib-validators.sh" > "$LIB"; }

# One case's line, judged on the last check: passes <what> (the pinned file ran), refuses <what>
# <reason> (exit 1, the reason said, nothing run), or failed <what>, with what was run and said.
failed() {
    fail "$1: exit $STATUS, java ran $({ cat "$WORK/java.log" 2> /dev/null || echo nothing; } | xargs), and it said:"
    indent < "$WORK/out.txt"
}
passes() { if ran "$PIN"; then pass "$1"; else failed "$1"; fi; }
refuses() { if [ "$STATUS" -eq 1 ] && said "$2" && ran_nothing; then pass "$1"; else failed "$1"; fi; }
stop() { echo; echo "lib-validators-test.sh: $1, so nothing more is tested: $FAILS FAIL"; exit 1; }
NOT_PINNED="this script was written for"

# 1. A checker nobody has pinned, then pinned.
fresh
what="a checker that is not pinned is refused, with its version, its new value and where to pin it"
PIN="$(new_value)"
if [ "$STATUS" -eq 1 ] && ran_nothing && said "$NOT_PINNED" && said "read what changed" && said "pin the new value" \
    && said "version '1.7.1'" && [ -n "$PIN" ] && said "$LIB"; then pass "$what"; else failed "$what"; fi
[ -n "$PIN" ] || stop "the message gives no value to pin"
pin "$PIN"
fresh
passes "the checker passes once the value the message gave is pinned"
ran "$PIN" || stop "the pinned checker does not run"
JAR="$(cat "$WORK/java.log")"   # where the pinned copy is kept

# 2. What java ran there.
what="java runs the plain copy and never the download, and the copy holds every entry of the jar"
if ! cmp -s "$WORK/ran.jar" "$WORK/served.jar" && python3 -I "$WORK/holds.py" "$WORK/ran.jar" "$WORK/served.jar"; then
    pass "$what"
else
    failed "$what"
fi

# 3. Google builds the same checker again.
fresh year=2027
passes "a rebuild with other times passes"
fresh compression=none
passes "a rebuild with other compression passes"
fresh order=other
passes "a rebuild that lists its entries in another order passes"
fresh version=1.7.2
passes "a rebuild under another version passes"
fresh year=2027 compression=none order=other version=1.10.0
passes "a rebuild with all four passes"

# 4. Another checker: each of these is not the one that was read.
fresh checker="how it checks a face now."
refuses "a changed class is refused" "$NOT_PINNED"
CHANGED="$(new_value)"
fresh added=example/More.class
refuses "an added entry is refused" "$NOT_PINNED"
fresh missing=example/Log.class
refuses "a missing entry is refused" "$NOT_PINNED"
fresh renamed=example/Log.class
refuses "a renamed entry is refused" "$NOT_PINNED"
fresh longer=example/Checker.class
refuses "an entry whose name goes on behind a NUL is refused" "$NOT_PINNED"
fresh main=example.Other
refuses "another Main-Class is refused" "$NOT_PINNED"
fresh classpath=other.jar
refuses "an added Class-Path is refused" "$NOT_PINNED"

# 5. A jar that has no plain copy.
fresh added=example/Checker.class
refuses "two entries of one name are refused" "two entries named 'example/Checker.class'"
fresh encrypted=example/Checker.class
refuses "an encrypted entry is refused" "'example/Checker.class' is encrypted"
fresh spoilt=yes
refuses "an entry that cannot be read is refused" "'example/Checker.class' cannot be read"
empty_cache
echo '<html>Not Found</html>' > "$WORK/served.jar"
check
refuses "a file that is no jar is refused" "cannot be read as a jar"

# 6. The cache.
fresh
no_network
check
what="nothing is downloaded while the pinned copy is in the cache"
if ran "$PIN" && [ "$(downloads)" -eq 0 ]; then pass "$what"; else failed "$what"; fi

fresh
head -c 500 "$JAR" > "$WORK/half.jar"
mv "$WORK/half.jar" "$JAR"
no_network
check
what="half a copy in the cache is not run when there is no network to fetch it again"
if [ "$STATUS" -ne 0 ] && ran_nothing; then pass "$what"; else failed "$what"; fi
serve
check
passes "half a copy in the cache is fetched again"

FORMER="$CACHE/wff-validator-release/wff-validator.jar"
empty_cache
mkdir -p "$(dirname "$FORMER")"
echo "the file the cache held before this pin" > "$FORMER"
check
what="a file under the cache's former name is neither run nor touched"
if ran "$PIN" && [ "$(cat "$FORMER")" = "the file the cache held before this pin" ]; then pass "$what"; else failed "$what"; fi

fresh checker="how it checks a face now."
pin "$CHANGED"
no_network
check
what="a changed checker's copy is kept, and runs once its value is pinned, with no second download"
if ran "$CHANGED" && [ "$(downloads)" -eq 0 ]; then pass "$what"; else failed "$what"; fi

pin "$PIN"
fresh
pin "$CHANGED"
serve checker="how it checks a face now."
check
what="the pin moves on past a copy in the cache, which still serves a checkout that pins that one"
if ran "$CHANGED"; then
    pin "$PIN"
    no_network
    check
    if ran "$PIN" && [ "$(downloads)" -eq 0 ]; then pass "$what"; else failed "$what"; fi
else
    failed "$what"
fi
pin "$PIN"

empty_cache
serve
touch "$WORK/breaks-off"
check
rm "$WORK/breaks-off"
what="a download that breaks off is not taken for a jar, and leaves nothing in the cache"
if [ "$STATUS" -ne 0 ] && ran_nothing && ! said "is not used" && [ -z "$(cached)" ]; then
    pass "$what"
else
    failed "$what ($(cached | xargs))"
fi

empty_cache
forget
touch "$WORK/two-at-once"
validate > "$WORK/out.txt" 2>&1 &
ONE=$!
validate > "$WORK/out-two.txt" 2>&1 &
TWO=$!
STATUS=0
wait "$ONE" || STATUS=$?
wait "$TWO" || STATUS=$?
rm "$WORK/two-at-once"
cat "$WORK/out-two.txt" >> "$WORK/out.txt"
what="two runs at once both pass, and leave one whole copy"
if ran "$PIN" && [ "$(downloads)" -eq 2 ] && [ "$(grep -c . "$WORK/java.log")" -eq 2 ] \
    && [ "$(cached)" = "$JAR" ] && [ "$(sha "$JAR")" = "$PIN" ]; then pass "$what"; else failed "$what ($(cached | xargs))"; fi

# 7. Each python3 here: the system's, and the first on PATH when it is of another version.
TRIED=" "
for python in /usr/bin/python3 "$(command -v python3)"; do
    [ -x "$python" ] || continue
    version="$("$python" -I -c 'import platform; print(platform.python_version())')"
    case "$TRIED" in *" $version "*) continue ;; esac
    TRIED="$TRIED$version "
    printf '#!/bin/sh\necho used >> "%s"\nexec "%s" "$@"\n' "$WORK/python.log" "$python" > "$WORK/path/python3"
    chmod +x "$WORK/path/python3"
    rm -f "$WORK/python.log"
    fresh
    rm "$WORK/path/python3"
    what="Python $version makes the same copy"
    if ran "$PIN" && [ -f "$WORK/python.log" ]; then pass "$what"; else failed "$what"; fi
done

# 8. validator-push-cli, whose address never changes: the file is used as it came, under its own hash.
# push <sha256>: fetches it into an empty cache with that pin.
push() {
    empty_cache
    forget
    sed "s/^PUSH_SHA256=.*/PUSH_SHA256=$1/" "$HERE/lib-validators.sh" > "$LIB"
    STATUS=0
    here -c 'set -euo pipefail; source "$1"; need_push_validator; cp "$PUSH_JAR" ran.jar' push "$LIB" > "$WORK/out.txt" 2>&1 || STATUS=$?
}
serve
push "$(sha "$WORK/served.jar")"
what="validator-push-cli is used as it came when its SHA-256 is the pinned one"
if [ "$STATUS" -eq 0 ] && cmp -s "$WORK/ran.jar" "$WORK/served.jar"; then pass "$what"; else failed "$what"; fi
serve year=2027
push "$PIN"
refuses "another validator-push-cli is refused, with its SHA-256" "(SHA-256 $(sha "$WORK/served.jar"))"

echo
if [ "$FAILS" -eq 0 ]; then echo "lib-validators-test.sh: PASS"; else echo "lib-validators-test.sh: $FAILS FAIL"; exit 1; fi
