# Google's two validators for the Taqwa face, pinned (sourced by validate.sh, push-token.sh and
# check-bundle.sh, never run):
#
#   1. wff-validator (github.com/google/watchface): watchface.xml against the Watch Face Format
#      schema of a format version.
#   2. validator-push-cli (Google Maven, com.google.android.wearable.watchface.validator): the
#      checks Watch Face Push makes before it installs a face, which on success print the face's
#      validation token for the package that pushes it.
#
# They are dev tools, fetched once into ~/.cache/taqwa-watchface-tools (never into the repository)
# and held to the two SHA-256s below, the only record of which validators passed the face. Neither
# is run from inside the repository.
#
# validator-push-cli has an address of its own for each version, where the file never changes, so
# its pin is the file's SHA-256. wff-validator has none: Google publishes it only under the "release"
# and "latest" tags, which it moves, and since December 2026 it builds the jar again at every push to
# its repository, whether the checker changed or not. So wff-validator is pinned by what it holds:
# plain_copy (below) writes the jar's entries out in one fixed form, the pin is that copy's SHA-256,
# and that copy is what java runs, never the download. A rebuild passes. A checker that changed stops
# CI, and every machine that does not hold the pinned copy yet, until a person has read what changed
# and pinned it here: on purpose. Where the copy is in the cache, it goes on being used.
# lib-validators-test.sh is its test.
VALIDATORS_LIB="${BASH_SOURCE[0]}"
VALIDATOR_CACHE="$HOME/.cache/taqwa-watchface-tools"

PUSH_VERSION=1.1.0-alpha01
PUSH_JAR="$VALIDATOR_CACHE/validator-push-cli-$PUSH_VERSION/validator-push-cli-$PUSH_VERSION.jar"
PUSH_URL="https://dl.google.com/android/maven2/com/google/android/wearable/watchface/validator/validator-push-cli/$PUSH_VERSION/validator-push-cli-$PUSH_VERSION.jar"
PUSH_SHA256=04dc20a0994df3eaebf025e107f7589c147b2ce8a2c628745e01a5c0a63fe4dd

WFF_URL="https://github.com/google/watchface/releases/download/release/wff-validator.jar"
# The SHA-256 of wff-validator's plain copy. The jars read so far, by the day Google published each,
# and what had changed in it:
#   16 October 2026, 1.7.0 (formats 1 to 5): the first one pinned.
#   27 November 2026, 1.7.0: only times and order, in the jar and in the zip of schemas inside it.
#   18 December 2026, 1.7.1 (google/watchface 97e9025): that zip lies in a folder, its times and order
#     now fixed, and the one class that opens it looks there; the schemas and the checks are the same.
#   31 December 2026, 1.7.2 (google/watchface 1cd0154fe): only times and the version, so this is the
#     plain copy of both December jars.
# To read a new one, run `HOME="$(mktemp -d)" tools/watchface/validate.sh --schema-only`: that cache
# is empty, so it downloads the jar, and its message says where the plain copy is. Then
# `diff <(unzip -v <the pinned copy>) <(unzip -v <the new one>)` names each entry that changed.
WFF_SHA256=96efac6d6b8677a59707c02297c27a9034f492b933bf393a953187a7767e98fd
# Each plain copy is kept under its own SHA-256, so checkouts that pin different ones share the cache.
WFF_COPIES="$VALIDATOR_CACHE/wff-validator-plain"
WFF_JAR="$WFF_COPIES/$WFF_SHA256.jar"

# The package of the app that installs the face through Watch Face Push: the watch app's. A token
# is for this package alone.
CLIENT_PACKAGE=world.taqwa.app

sha256_of() { shasum -a 256 "$1" | cut -d' ' -f1; }

fetch() { # url, file, sha256
    if [ ! -f "$2" ]; then
        mkdir -p "$(dirname "$2")"
        echo "fetching $(basename "$2") from $1"
        curl -s -f -L -o "$2.part" "$1"
        mv "$2.part" "$2"
    fi
    local got
    got="$(sha256_of "$2")"
    if [ "$got" != "$3" ]; then
        echo "$(basename "$2") is not the copy this script was written for (SHA-256 $got);" \
            "read what changed, then pin the new hash in $VALIDATORS_LIB" >&2
        exit 1
    fi
}

need_push_validator() { fetch "$PUSH_URL" "$PUSH_JAR" "$PUSH_SHA256"; }

# Writes the plain copy of a jar, and prints the version Google gives the jar. The copy holds the
# jar's own entries, so it runs as the jar does, in a form that is the same, byte for byte, for every
# build of one checker, as long as the zip of schemas inside it is packed alike, as it has been since
# 18 December 2026:
#   - sorted by name: Google's build lists its own classes as its machine finds them, in another order
#     in each of October, November and December 2026, and Java asks for an entry by its name;
#   - uncompressed, and every entry with the same time and attributes;
#   - with the same words on the manifest's "Version:" line, which the checker prints at every run.
# An entry changed, added, missing or renamed, another Main-Class or a Class-Path makes another copy.
# A jar with two entries of one name, an encrypted one or one that cannot be read has no plain copy:
# this says why, and fails. The zip is written field by field, so that its bytes, and the pin, depend
# on nothing but these lines: not on how one version of Python or another writes a zip.
plain_copy() { # jar, its copy
    python3 -I - "$1" "$2" <<'PY'
import re
import struct
import sys
import zipfile
import zlib


def refuse(why):
    sys.exit("wff-validator.jar is not used: " + why)


try:
    jar = zipfile.ZipFile(sys.argv[1])
except Exception as error:
    refuse("it cannot be read as a jar (%s)" % error)

version = "unknown"
entries, listing, names = bytearray(), bytearray(), set()
# orig_filename is the name as it stands in the jar: Python tidies `filename` up, each version in its own way.
for entry in sorted(jar.infolist(), key=lambda entry: entry.orig_filename):
    if entry.orig_filename in names:
        refuse("it holds two entries named %a" % entry.orig_filename)
    names.add(entry.orig_filename)
    if entry.flag_bits & 1:
        refuse("its entry %a is encrypted" % entry.orig_filename)
    try:
        data = jar.read(entry)  # which checks it against the jar's own CRC-32 of it
    except Exception as error:
        refuse("its entry %a cannot be read (%s)" % (entry.orig_filename, error))
    if entry.orig_filename == "META-INF/MANIFEST.MF":
        line = re.compile(rb"^Version: ([^\r\n]*)", re.MULTILINE)
        found = line.search(data)
        if found:
            version = ascii(found[1].decode("latin-1"))
        data = line.sub(b"Version: as pinned in lib-validators.sh", data)
    name = entry.orig_filename.encode()
    # Version 2.0 of the format, names in UTF-8, uncompressed, midnight on 1 January 1980.
    fields = struct.pack("<5H3L2H", 20, 0x800, 0, 0, 0x21, zlib.crc32(data), len(data), len(data), len(name), 0)
    listing += b"PK\1\2" + struct.pack("<H", 20) + fields + struct.pack("<3H2L", 0, 0, 0, 0, len(entries)) + name
    entries += b"PK\3\4" + fields + name + data
end = b"PK\5\6" + struct.pack("<4H2LH", 0, 0, len(names), len(names), len(listing), len(entries), 0)
with open(sys.argv[2], "wb") as copy:
    copy.write(entries + listing + end)
print(version)
PY
}

# Leaves the pinned plain copy at $WFF_JAR, and downloads the jar only when it is not there whole. The
# download and its copy are made in a folder of this run's own, and the copy is then moved into place
# in one step, so neither a run that is cut short nor another beside it leaves half a copy. A changed
# checker's copy is kept too, under its own SHA-256, to be read: nothing runs it until it is pinned.
need_wff_validator() {
    if [ -f "$WFF_JAR" ] && [ "$(sha256_of "$WFF_JAR")" = "$WFF_SHA256" ]; then return; fi
    echo "fetching wff-validator.jar from $WFF_URL"
    mkdir -p "$WFF_COPIES"
    ( # a shell of its own, so that its trap is not the caller's
        new="$(mktemp -d "$WFF_COPIES/new.XXXXXX")" || exit 1
        trap 'rm -rf "$new"' EXIT
        curl -sS -f -L -o "$new/download.jar" "$WFF_URL" || exit 1
        version="$(plain_copy "$new/download.jar" "$new/plain.jar")" || exit 1
        got="$(sha256_of "$new/plain.jar")" || exit 1
        mv -f "$new/plain.jar" "$WFF_COPIES/$got.jar" || exit 1
        if [ "$got" != "$WFF_SHA256" ]; then
            echo "wff-validator.jar is not the checker this script was written for (Google's version $version," \
                "its plain copy's SHA-256 $got); read what changed, then pin the new value as WFF_SHA256 in" \
                "$VALIDATORS_LIB. The plain copy is $WFF_COPIES/$got.jar" >&2
            exit 1
        fi
        echo "it is Google's version $version, and the checker pinned here"
    ) || exit 1
}

# The Push validator's whole output for the APK at the absolute path $1, for CLIENT_PACKAGE, run from
# the cache, so that nothing it writes lands in the repository. The validator exits 0 whatever it
# finds, so its verdict is in its output: the line "Validation is successful", and on that line's
# heels "No failing checks detected, generated token: <the token>".
run_push_validator() {
    (cd "$VALIDATOR_CACHE" && java -jar "$PUSH_JAR" --apk_path="$1" --package_name="$CLIENT_PACKAGE" 2>&1)
}
