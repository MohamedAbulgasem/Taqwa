#!/usr/bin/env bash
# Checks the app's type, so Manrope stays the one Latin face and nothing picks a face by accident
# (the 1.8.0 design, rules 1 to 4 of docs/superpowers/specs/2026-11-23-taqwa-manrope-design.md):
#   1. each Manrope weight's copies are byte-identical across the four places the repository keeps
#      them: shared/src/commonMain/composeResources/font/ (Manrope-SemiBold.ttf), site/assets/fonts/
#      (the same name), wearApp/src/main/res/font/ and watchface/src/main/res/font/
#      (manrope_semibold.ttf). A weight need not be in every place, but the copies that are there
#      are the one file;
#   2. composeResources/font/ holds exactly the five Manrope weights (Light, Regular, SemiBold, Bold,
#      ExtraBold) and uthmanic_hafs.ttf, so a sixth weight, or a stray face, is a decision made on
#      purpose;
#   3. in shared/src/commonMain/kotlin, outside design/Type.kt, every line that builds a TextStyle,
#      names FontFamily.Default or opens a BasicText or BasicTextField carries a `// face: <reason>`
#      comment on it or on one of the four lines above (a comment running over several lines counts from
#      its last), saying which face the text draws and why. A
#      text that builds its own style does not inherit the app's face, so it has to say what it means.
#   4. in iosApp/TaqwaWidget/*.swift, every `.font(.system(` and `.font(.<text style>)` (`.headline`,
#      `.caption2.weight(…)` and the rest) carries a `// face: <reason>` comment on it or on one of
#      the two lines above, counted from the last line of a comment of several, as in rule 3. The
#      widgets' text goes through TaqwaWidgetFont (Manrope under a Latin-script interface, design
#      rule 8), so a system font picked by hand is a decision that has to say why.
# Takes the repository root as $1 (default: this script's own repository). Exits 0 when everything
# agrees; otherwise prints one `file:line: reason` line per fault and exits 1.
set -euo pipefail

ROOT=$(cd "${1:-$(dirname "$0")/..}" && pwd)
cd "$ROOT"

BAD=0
fault() { echo "$1:$2: $3"; BAD=$((BAD + 1)); }

COMPOSE_FONTS=shared/src/commonMain/composeResources/font
SITE_FONTS=site/assets/fonts
WEAR_FONTS=wearApp/src/main/res/font
FACE_FONTS=watchface/src/main/res/font
WEIGHTS="Light Regular SemiBold Bold ExtraBold"

sha() { shasum -a 256 "$1" | cut -d' ' -f1; }

# Rule 1: the copies of one weight are one file. The reference is the app's own.
for w in $WEIGHTS; do
  lower=$(echo "$w" | tr '[:upper:]' '[:lower:]')
  ref="$COMPOSE_FONTS/Manrope-$w.ttf"
  [ -f "$ref" ] || continue # rule 2 names the missing weight
  want=$(sha "$ref")
  for copy in "$SITE_FONTS/Manrope-$w.ttf" "$WEAR_FONTS/manrope_$lower.ttf" "$FACE_FONTS/manrope_$lower.ttf"; do
    if [ -f "$copy" ] && [ "$(sha "$copy")" != "$want" ]; then
      fault "$copy" 1 "differs from $ref (Manrope $w has to be one file wherever it is shipped)"
    fi
  done
done

# Rule 2: the app's font folder holds exactly the five weights and the Quran's face.
EXPECTED=$(for w in $WEIGHTS; do echo "Manrope-$w.ttf"; done; echo uthmanic_hafs.ttf)
if [ ! -d "$COMPOSE_FONTS" ]; then
  fault "$COMPOSE_FONTS" 1 "is missing"
else
  for name in $EXPECTED; do
    [ -f "$COMPOSE_FONTS/$name" ] || fault "$COMPOSE_FONTS/$name" 1 "is missing (the app ships the five Manrope weights and uthmanic_hafs.ttf)"
  done
  for path in "$COMPOSE_FONTS"/*; do
    [ -e "$path" ] || continue
    name=$(basename "$path")
    echo "$EXPECTED" | grep -qxF "$name" || fault "$path" 1 "is not one of the five Manrope weights or uthmanic_hafs.ttf"
  done
fi

# Rule 3: every text that builds its own style, or picks a family, says which face it draws.
KOTLIN=shared/src/commonMain/kotlin
if [ -d "$KOTLIN" ]; then
  while IFS= read -r line; do
    fault "${line%%:*}" "$(echo "${line#*:}" | cut -d: -f1)" "$(echo "${line#*:}" | cut -d: -f2-)"
  done < <(find "$KOTLIN" -name '*.kt' ! -path '*/design/Type.kt' | LC_ALL=C sort | xargs awk '
    FNR == 1 { lastFace = -100 }
    {
      # What a comment says is not code: the check looks at the code of the line only.
      code = $0
      sub(/\/\/.*$/, "", code)
      trimmed = $0
      sub(/^[ \t]+/, "", trimmed)
      # A `// face:` comment runs on over the comment lines that follow it, and the four lines are
      # counted from its last line.
      if ($0 ~ /\/\/ face:/ || (trimmed ~ /^\/\// && FNR - 1 == lastFace)) lastFace = FNR
      if (trimmed ~ /^(\*|\/\*|\/\/)/) next
      if (code ~ /(^|[^A-Za-z0-9_])TextStyle\(/) what = "TextStyle("
      else if (code ~ /FontFamily\.Default/) what = "FontFamily.Default"
      else if (code ~ /(^|[^A-Za-z0-9_])BasicText\(/) what = "BasicText("
      else if (code ~ /(^|[^A-Za-z0-9_])BasicTextField\(/) what = "BasicTextField("
      else next
      if (FNR - lastFace > 4) printf "%s:%d:%s without a `// face: <reason>` comment on it or the four lines above\n", FILENAME, FNR, what
    }')
fi

# Rule 4: every iPhone widget text that picks a system font by hand says which face it draws.
WIDGET=iosApp/TaqwaWidget
if [ -d "$WIDGET" ] && compgen -G "$WIDGET/*.swift" > /dev/null; then
  while IFS= read -r line; do
    fault "${line%%:*}" "$(echo "${line#*:}" | cut -d: -f1)" "$(echo "${line#*:}" | cut -d: -f2-)"
  done < <(find "$WIDGET" -maxdepth 1 -name '*.swift' | LC_ALL=C sort | xargs awk '
    FNR == 1 { lastFace = -100 }
    {
      code = $0
      sub(/\/\/.*$/, "", code)
      trimmed = $0
      sub(/^[ \t]+/, "", trimmed)
      if ($0 ~ /\/\/ face:/ || (trimmed ~ /^\/\// && FNR - 1 == lastFace)) lastFace = FNR
      if (trimmed ~ /^(\*|\/\*|\/\/)/) next
      if (code ~ /\.font\(\.system\(/) what = ".font(.system("
      else if (match(code, /\.font\(\.(largeTitle|title|title2|title3|headline|subheadline|body|callout|footnote|caption|caption2)([^A-Za-z0-9_]|$)/)) {
        what = substr(code, RSTART, RLENGTH)
        sub(/[^A-Za-z0-9_]$/, "", what)
        what = what ")"
      }
      else next
      if (FNR - lastFace > 2) printf "%s:%d:%s without a `// face: <reason>` comment on it or the two lines above\n", FILENAME, FNR, what
    }')
fi

if [ "$BAD" -gt 0 ]; then
  echo "check-fonts: $BAD fault(s)" >&2
  exit 1
fi
echo "check-fonts.sh: PASS"
