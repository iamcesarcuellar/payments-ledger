#!/bin/sh
# The inventories of components against the licences (ADR 189), after make sbom has written them into target/sbom:
#   - every package Trivy finds in an image this project builds, besides the project's own modules, has its line in
#     NOTICE's list of the images' packages (kind, name and licence, without versions), and every line of that list
#     names a package some image carries: a package added, removed or renamed changes the list in the same commit;
#   - every licence of that list that asks more than keeping a notice (the EPL, the LGPL, the GPL with an exception,
#     and any other not named below) is accepted in .trivyignore.yaml, with its reason and its review date (ADR 182).
#     Where a package is offered under a choice of licences (OR), one choice that passes is enough.
# The licences of the list are read from each package's own declaration: Trivy's findings help, but it does not see
# some (the Java libraries inside an image, the Java runtime) and splits others into words (nginx's).
set -eu
cd "$(dirname "$0")/../.."

sboms=target/sbom
# The licences that ask only that their notice be kept with the code, by their SPDX identifiers.
notice_only="MIT MIT-0 Apache-2.0 BSD-2-Clause BSD-3-Clause ISC 0BSD Zlib CC0-1.0 Unlicense PostgreSQL BSL-1.0 Unicode-3.0"

set -- "$sboms"/payments-ledger-*.cdx.json
if [ "$#" -ne 4 ] || [ ! -f "$1" ]; then
  echo "   the four images' inventories are not in $sboms: make sbom writes them" >&2
  exit 1
fi
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

# What Trivy found in each image: kind, name and the image, one per line, from each component's package URL.
awk '
  FNR == 1 { image = FILENAME; sub(/.*\/payments-ledger-/, "", image); sub(/\.cdx\.json$/, "", image) }
  /^      "purl": "pkg:/ {
    purl = $0
    sub(/.*"purl": "pkg:/, "", purl); sub(/".*/, "", purl); sub(/[?#].*/, "", purl); sub(/@[^@\/]*$/, "", purl)
    kind = purl; sub(/\/.*/, "", kind)
    rest = purl; sub(/^[^\/]*\//, "", rest); gsub(/%40/, "@", rest)
    if (kind == "maven") { split(rest, part, "/"); name = part[1] ":" part[2] }
    else if (kind == "apk") { sub(/^[^\/]*\//, "", rest); name = rest }
    else name = rest
    if (name !~ /^com\.iamcesarcuellar\./) print kind " " name " " image
  }' "$@" | LC_ALL=C sort -u > "$work/found"
cut -d' ' -f1,2 "$work/found" | LC_ALL=C sort -u > "$work/shipped"

# NOTICE's list: the indented lines under its heading, up to the first empty line.
awk '/^Packages of the images \(kind, name, license\):$/ { inside = 1; next }
  inside && /^$/ { exit }
  inside { sub(/^    /, ""); print }' NOTICE > "$work/listed"
cut -d' ' -f1,2 "$work/listed" | LC_ALL=C sort > "$work/listed-names"

result=0
if [ ! -s "$work/listed" ]; then
  echo "   NOTICE has no list of the images' packages" >&2
  exit 1
fi
LC_ALL=C comm -23 "$work/shipped" "$work/listed-names" > "$work/missing"
if [ -s "$work/missing" ]; then
  echo "   packages the images carry without their line in NOTICE (kind, name, images):" >&2
  while read -r kind name; do
    echo "     $kind $name ($(awk -v k="$kind" -v n="$name" '$1 == k && $2 == n { printf "%s%s", s, $3; s = " " }' "$work/found"))" >&2
  done < "$work/missing"
  result=1
fi
LC_ALL=C comm -13 "$work/shipped" "$work/listed-names" > "$work/stale"
if [ -s "$work/stale" ]; then
  echo "   lines of NOTICE for packages no image carries:" >&2
  sed 's/^/     /' "$work/stale" >&2
  result=1
fi
uniq -d "$work/listed-names" > "$work/twice"
if [ -s "$work/twice" ]; then
  echo "   packages listed twice in NOTICE:" >&2
  sed 's/^/     /' "$work/twice" >&2
  result=1
fi

# The licences accepted in .trivyignore.yaml, and each line's licence against them.
awk '/^[a-z]+:/ { kind = $1; next } kind == "licenses:" && /^  - id:/ { sub(/^  - id: */, ""); print }' \
  .trivyignore.yaml > "$work/accepted"
awk -v notice_only=" $notice_only " '
  NR == FNR { accepted[$0] = 1; next }
  {
    licence = $0; sub(/^[^ ]+ [^ ]+ /, "", licence)
    plain = 0; passes = 0; which = ""
    n = split(licence, choice, " OR ")
    for (i = 1; i <= n; i++) {
      m = split(choice[i], part, " AND ")
      only_notice = 1; allowed = 1; used = ""
      for (j = 1; j <= m; j++) {
        p = part[j]; gsub(/^[( ]+|[) ]+$/, "", p)
        if (index(notice_only, " " p " ")) continue
        only_notice = 0
        if (p in accepted) used = used (used == "" ? "" : ", ") p
        else allowed = 0
      }
      if (only_notice) plain = 1
      else if (allowed && which == "") which = used
      if (allowed) passes = 1
    }
    if (!passes) {
      print "   " $1 " " $2 ": " licence " asks more than keeping a notice and is not accepted in .trivyignore.yaml" > "/dev/stderr"
      bad = 1
    } else if (!plain) {
      count[which]++
    }
  }
  END {
    for (licence in count) printf "%s%s (%d)", (said++ ? ", " : ""), licence, count[licence] > "'"$work/beyond"'"
    exit bad
  }' "$work/accepted" "$work/listed" || result=1

[ "$result" -eq 0 ] || exit 1
per_image=$(awk '{ count[$3]++ } END { for (image in count) printf "%s %d, ", image, count[image] }' "$work/found")
beyond=$(cat "$work/beyond" 2>/dev/null || true)
echo "   $(wc -l < "$work/shipped") packages in the four images (${per_image%, }), each with its line in NOTICE"
echo "   licences beyond a notice, accepted with their reason: ${beyond:-none}"
