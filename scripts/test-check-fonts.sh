#!/usr/bin/env bash
# Tests scripts/check-fonts.sh on scratch copies of the files it reads, never on the repository
# itself. One planted fault per rule, each on a fresh copy, and the check has to exit 1 naming the
# planted file; then the untouched copy, which has to exit 0 once the sweep is done:
#   rule 1: a differing byte in wearApp/.../manrope_light.ttf (and in the face's and the site's);
#   rule 2: an extra Manrope-Medium.ttf, a missing weight, a stray face;
#   rule 3: a TextStyle(, FontFamily.Default, BasicText( or BasicTextField( with no `// face:`
#           comment; the same with a comment on the line, or four lines above (clean), or five
#           lines above (a fault), counted from the last line of a comment of several; design/Type.kt and comment lines are not looked at;
#   rule 4: a `.font(.system(size: 12))`, `.font(.headline)` or `.font(.caption2.weight(…))` in
#           iosApp/TaqwaWidget/ with no `// face:` comment; the same with a comment on the line, or
#           two lines above (clean), or three lines above (a fault), counted from the last line of a
#           comment of several; TaqwaWidgetFont, TaqwaHafs and tokens in comments are not looked at.
set -euo pipefail

ROOT=$(cd "$(dirname "$0")/.." && pwd)
cd "$ROOT"

WORK=$(mktemp -d "${TMPDIR:-/tmp}/taqwa-fonts-test.XXXXXX")
trap 'rm -rf "$WORK"' EXIT
PRISTINE=$WORK/pristine
T=$WORK/tree

FAILS=0
pass() { echo "ok - $*"; }
fail() { echo "FAIL: $*"; FAILS=$((FAILS + 1)); }

COMPOSE_FONTS=shared/src/commonMain/composeResources/font
KOTLIN=shared/src/commonMain/kotlin
APP=$KOTLIN/world/taqwa/app
PLANTED=$APP/feature/Planted.kt
WIDGET=iosApp/TaqwaWidget
SWIFT=$WIDGET/Planted.swift

# The scratch tree: the four font folders, the Kotlin and the widgets' Swift the check reads, and
# the check itself.
mkdir -p "$PRISTINE"
for d in "$COMPOSE_FONTS" site/assets/fonts wearApp/src/main/res/font watchface/src/main/res/font "$KOTLIN" "$WIDGET"; do
  if [ -d "$d" ]; then
    mkdir -p "$PRISTINE/$d"
    cp -R "$d/." "$PRISTINE/$d/"
  else
    fail "$d is missing from the repository"
  fi
done
mkdir -p "$PRISTINE/scripts"
cp scripts/check-fonts.sh "$PRISTINE/scripts/check-fonts.sh"

fresh() { rm -rf "$T"; cp -R "$PRISTINE" "$T"; }
# The rule 3 and rule 4 cases hold the planted file alone, so what the app's own Kotlin and Swift
# do cannot change their answer (the untouched copy, above them, is what holds the app's code).
fresh_code() { fresh; rm -rf "${T:?}/$KOTLIN"; rm -f "$T/$WIDGET"/*.swift; }
run() { OUT=$(bash "$T/scripts/check-fonts.sh" "$T" 2>&1) && CODE=0 || CODE=$?; }

# expect_fault <case> <text the output has to hold, the planted file or file:line>: exit 1 and it named.
expect_fault() {
  run
  if [ "$CODE" -ne 1 ]; then
    fail "$1: exit $CODE, expected 1"
  elif ! echo "$OUT" | grep -qF "$2"; then
    fail "$1: output does not name $2:
$OUT"
  else
    pass "$1"
  fi
}
expect_clean() {
  run
  if [ "$CODE" -ne 0 ]; then
    fail "$1: exit $CODE, expected 0:
$OUT"
  else
    pass "$1"
  fi
}

# plant <file> <lines of Kotlin...>: a Kotlin file of those lines at that path in the scratch tree.
plant() {
  local file=$1; shift
  mkdir -p "$(dirname "$T/$file")"
  printf '%s\n' "$@" > "$T/$file"
}

fresh; expect_clean "the untouched copy is clean"

# Rule 1.
fresh; printf 'x' >> "$T/wearApp/src/main/res/font/manrope_light.ttf"
expect_fault "rule 1: a changed byte in the Wear copy of Light" wearApp/src/main/res/font/manrope_light.ttf
fresh; printf 'x' >> "$T/watchface/src/main/res/font/manrope_semibold.ttf"
expect_fault "rule 1: a changed byte in the face's copy of SemiBold" watchface/src/main/res/font/manrope_semibold.ttf
fresh; printf 'x' >> "$T/site/assets/fonts/Manrope-Bold.ttf"
expect_fault "rule 1: a changed byte in the site's Bold" site/assets/fonts/Manrope-Bold.ttf
fresh; printf 'x' >> "$T/$COMPOSE_FONTS/Manrope-Regular.ttf"
expect_fault "rule 1: the app's own Regular changed under the Wear copy" wearApp/src/main/res/font/manrope_regular.ttf

# Rule 2.
fresh; cp "$T/$COMPOSE_FONTS/Manrope-Regular.ttf" "$T/$COMPOSE_FONTS/Manrope-Medium.ttf"
expect_fault "rule 2: an extra Manrope-Medium.ttf" "$COMPOSE_FONTS/Manrope-Medium.ttf"
fresh; rm "$T/$COMPOSE_FONTS/Manrope-Bold.ttf"
expect_fault "rule 2: Bold missing" "$COMPOSE_FONTS/Manrope-Bold.ttf"
fresh; cp "$T/$COMPOSE_FONTS/Manrope-Regular.ttf" "$T/$COMPOSE_FONTS/Roboto-Regular.ttf"
expect_fault "rule 2: a stray face" "$COMPOSE_FONTS/Roboto-Regular.ttf"
fresh; rm "$T/$COMPOSE_FONTS/uthmanic_hafs.ttf"
expect_fault "rule 2: the Quran's face missing" "$COMPOSE_FONTS/uthmanic_hafs.ttf"

# Rule 3.
fresh_code; plant "$PLANTED" 'val s = TextStyle(fontSize = 12.sp)'
expect_fault "rule 3: a TextStyle( with no comment" Planted.kt:1
fresh_code; plant "$PLANTED" 'val f = FontFamily.Default'
expect_fault "rule 3: FontFamily.Default with no comment" Planted.kt:1
fresh_code; plant "$PLANTED" 'fun a() {' '    BasicText(text)' '}'
expect_fault "rule 3: BasicText( with no comment" Planted.kt:2
fresh_code; plant "$PLANTED" 'fun a() {' '    BasicTextField(value = v, onValueChange = {})' '}'
expect_fault "rule 3: BasicTextField( with no comment" Planted.kt:2
fresh_code; plant "$PLANTED" 'val s = TextStyle(fontSize = 12.sp) // face: the interface, set by the caller'
expect_clean "rule 3: a comment on the line"
fresh_code; plant "$PLANTED" '// face: Hafs, the Quran' 'val a = 1' 'val b = 2' 'val c = 3' 'val s = TextStyle(fontSize = 12.sp)'
expect_clean "rule 3: a comment four lines above"
fresh_code; plant "$PLANTED" '// face: Hafs, the Quran' 'val a = 1' 'val b = 2' 'val c = 3' 'val d = 4' 'val s = TextStyle(fontSize = 12.sp)'
expect_fault "rule 3: a comment five lines above is too far" Planted.kt:6
fresh_code; plant "$PLANTED" '// face: Hafs, the Quran, in every' '// interface, because' '// the font has it.' 'val a = 1' 'val b = 2' 'val c = 3' 'val s = TextStyle(fontSize = 12.sp)'
expect_clean "rule 3: a comment of several lines counts from its last line"
fresh_code; plant "$PLANTED" '// face: Hafs, the Quran, in every' '// interface, because' '// the font has it.' 'val a = 1' 'val b = 2' 'val c = 3' 'val d = 4' 'val s = TextStyle(fontSize = 12.sp)'
expect_fault "rule 3: and five lines after its last is too far" Planted.kt:8
fresh_code; plant "$PLANTED" '// face: Hafs' 'val a = 1' 'val b = 2' 'val c = 3' 'val d = 4' 'val e = 5' '// face: Latin' 'val s = TextStyle(fontSize = 12.sp)'
expect_clean "rule 3: a later comment counts, an earlier one does not hide it"
fresh_code; plant "$PLANTED" '    // a note about TextStyle( and FontFamily.Default in a comment' '/** BasicText( in a KDoc */' 'val s = LocalTextStyle.current'
expect_clean "rule 3: tokens in comments, and LocalTextStyle, are not styles"
fresh_code; plant "$APP/design/Type.kt" 'val s = TextStyle(fontSize = 12.sp)'
expect_clean "rule 3: design/Type.kt is where the faces are built"

# Rule 4.
fresh_code; plant "$SWIFT" 'Text(name)' '    .font(.system(size: 12))'
expect_fault "rule 4: a .font(.system( with no comment" Planted.swift:2
fresh_code; plant "$SWIFT" 'Text(name)' '    .font(.headline)'
expect_fault "rule 4: a .font(.headline) with no comment" Planted.swift:2
fresh_code; plant "$SWIFT" 'Text(name)' '    .font(.caption2.weight(.semibold))'
expect_fault "rule 4: a .font(.caption2.weight( with no comment" Planted.swift:2
fresh_code; plant "$SWIFT" 'Text(name)' '    .font(.system(size: 34, weight: .medium, design: .rounded)) // face: SF Rounded, the system clock'
expect_clean "rule 4: a comment on the line"
fresh_code; plant "$SWIFT" '// face: the debug route, not a widget' 'Text(title)' '    .font(.headline)'
expect_clean "rule 4: a comment two lines above"
fresh_code; plant "$SWIFT" '// face: the debug route, not a widget' 'Text(title)' '    .lineLimit(1)' '    .font(.headline)'
expect_fault "rule 4: a comment three lines above is too far" Planted.swift:4
fresh_code; plant "$SWIFT" '// face: the debug route, not a' '// widget, so the system' '// font.' 'Text(title)' '    .font(.caption)'
expect_clean "rule 4: a comment of several lines counts from its last line"
fresh_code; plant "$SWIFT" '// face: the debug route, not a' '// widget, so the system' '// font.' 'Text(title)' '    .lineLimit(1)' '    .font(.caption)'
expect_fault "rule 4: and three lines after its last is too far" Planted.swift:6
fresh_code; plant "$SWIFT" '    // .font(.system(size: 12)) and .font(.headline) in a comment' '/// .font(.caption2) in a doc comment' 'Text(a).font(TaqwaWidgetFont.fixed(.regular, 12, latin: latin))' 'Text(b).font(TaqwaHafs.font(size: 19))' 'Text(c).font(.custom("Manrope-Regular", size: 12))' 'let f: Font = .system(size: 12)' 'Text(d).font(.headlineStyle)'
expect_clean "rule 4: tokens in comments, TaqwaWidgetFont, TaqwaHafs and a .system( outside .font( are not picks"

if [ "$FAILS" -gt 0 ]; then
  echo "test-check-fonts.sh: $FAILS FAIL"
  exit 1
fi
echo "test-check-fonts.sh: PASS"
