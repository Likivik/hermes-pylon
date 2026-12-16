#!/usr/bin/env bash
# Regenerate the Material Symbols subset font from the closed icon set.
#
# `scripts/generate_icons.py` owns the name set (the HermesIcon enum plus every
# catalog-name string literal in `ui/src`) and emits both the generated enum
# (glyph constants baked in) and the subset codepoints list. This script turns
# that list into the shipped subset TTF.
#
# Re-run and commit all three outputs together whenever an icon is added:
#
#   ui/src/commonMain/kotlin/com/m57/hermescontrol/ui/icons/HermesIcon.gen.kt
#   ui/src/commonMain/composeResources/files/material_symbols_subset.codepoints
#   ui/src/commonMain/composeResources/font/material_symbols_subset.ttf
#
# Usage: scripts/make-icon-subset.sh   (from the repo root)
set -euo pipefail

FONT_IN="ui/src/commonMain/composeResources/font/material_symbols_outlined.ttf"
FONT_OUT="ui/src/commonMain/composeResources/font/material_symbols_subset.ttf"
CODEPOINTS_OUT="ui/src/commonMain/composeResources/files/material_symbols_subset.codepoints"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

python3 scripts/generate_icons.py --names-file "$TMP/names.txt"
count="$(wc -l < "$TMP/names.txt")"
echo "icon names: $count"

# Map names -> codepoints from the generated subset list (fails if the
# generator ever emits a name the catalog does not know — it already errors,
# this is the belt-and-braces check the shell needs to build ranges).
: > "$TMP/cps.txt"
while IFS= read -r name; do
    line="$(grep -E "^$name " "$CODEPOINTS_OUT" || true)"
    if [ -z "$line" ]; then
        echo "ERROR: icon '$name' not found in $CODEPOINTS_OUT" >&2
        exit 1
    fi
    printf 'U+%s\n' "$(printf '%s' "$line" | awk '{print $2}')" >> "$TMP/cps.txt"
done < "$TMP/names.txt"

ranges="$(sort -u "$TMP/cps.txt" | paste -sd, -)"
echo "codepoints: $(wc -l < "$TMP/cps.txt")"

# pyftsubset keeps variable axes (fvar/gvar) by default, so FILL/GRAD keep
# working in the subset. Run through nix for a reproducible fonttools; a
# system-wide pyftsubset is used when nix is unavailable.
if command -v nix >/dev/null 2>&1; then
    timeout 600 nix shell nixpkgs#python3Packages.fonttools -c \
        pyftsubset "$FONT_IN" --unicodes="$ranges" \
        --layout-features='*' --output-file="$TMP/subset.ttf" --no-hinting
else
    pyftsubset "$FONT_IN" --unicodes="$ranges" \
        --layout-features='*' --output-file="$TMP/subset.ttf" --no-hinting
fi

before="$(stat -c%s "$FONT_OUT" 2>/dev/null || echo 0)"
cp "$TMP/subset.ttf" "$FONT_OUT"
after="$(stat -c%s "$FONT_OUT")"
echo "subset.ttf: $before -> $after bytes"
echo "OK — commit HermesIcon.gen.kt, the subset codepoints and the subset ttf together."
