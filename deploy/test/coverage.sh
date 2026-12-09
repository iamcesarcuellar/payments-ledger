#!/bin/sh
# make coverage, its last step (docs/testing.md, ADR 149): reads what JaCoCo measured over every set of the backend's
# tests and what Vitest measured over the panel's unit tests, writes the table into docs/testing.md and the money core's
# total into the README, each between its two markers, and the same into their Spanish (docs/es/testing.md and
# README.es.md, once they are there), and fails when a module of the money core measures below its
# threshold in lines or in branches. The thresholds are in deploy/test/coverage-thresholds.txt; only the core has them, and
# the rest is measured and published without one.
set -eu
cd "$(dirname "$0")/../.."
# The figures are written with a decimal point whatever the machine's language.
LC_ALL=C
export LC_ALL

backend=backend/tests/target/site/jacoco-aggregate/jacoco.csv
panel=web/coverage/coverage-summary.json
thresholds=deploy/test/coverage-thresholds.txt
document=docs/testing.md
readme=README.md
document_es=docs/es/testing.md
readme_es=README.es.md
# The money core (ADR 149): each of its modules has its thresholds, and only they have one.
core="ledger payments payouts pricing reconciliation"

for file in "$backend" "$panel" "$thresholds" "$document" "$readme"; do
  if [ ! -f "$file" ]; then
    echo "make coverage: $file is missing (make coverage measures before this step)." >&2
    exit 1
  fi
done

measured=$(mktemp)
table=$(mktemp)
total=$(mktemp)
table_es=$(mktemp)
total_es=$(mktemp)
rewritten=$(mktemp)
trap 'rm -f "$measured" "$table" "$total" "$table_es" "$total_es" "$rewritten"' EXIT

# One line per module of the backend: its name, lines covered, lines, branches covered, branches. JaCoCo's aggregate
# report names each module after the report, as tests/<module>.
awk -F, 'NR > 1 {
    parts = split($1, path, "/")
    module = path[parts]
    coveredLines[module] += $9
    lines[module] += $8 + $9
    coveredBranches[module] += $7
    branches[module] += $6 + $7
  }
  END {
    for (module in lines) {
      print module, coveredLines[module], lines[module], coveredBranches[module], branches[module]
    }
  }' "$backend" | sort >"$measured"

# The panel's totals, from Vitest's summary: lines covered, lines, branches covered, branches.
panel_counts=$(awk '{ text = text $0 }
  function count(object, key,    rest, covered, all) {
    if (!match(object, "\"" key "\": *[{]")) return ""
    rest = substr(object, RSTART)
    if (!match(rest, "\"total\": *[0-9]+")) return ""
    all = substr(rest, RSTART, RLENGTH)
    sub(/.*: */, "", all)
    if (!match(rest, "\"covered\": *[0-9]+")) return ""
    covered = substr(rest, RSTART, RLENGTH)
    sub(/.*: */, "", covered)
    return covered " " all
  }
  END {
    if (!match(text, "\"total\": *[{]")) exit 1
    total = substr(text, RSTART + RLENGTH)
    lines = count(total, "lines")
    branches = count(total, "branches")
    if (lines == "" || branches == "") exit 1
    print lines, branches
  }' "$panel") || {
  echo "make coverage: $panel holds no totals of lines and branches." >&2
  exit 1
}

# The table, the core's total and the console's report. Exits with 2 when the thresholds or the measures are not what they
# must be (the documents are then left as they are), with 1 when a module of the core is below its threshold, and with 0
# otherwise.
status=0
awk -v core="$core" -v panel="$panel_counts" -v table="$table" -v total="$total" -v tableEs="$table_es" -v totalEs="$total_es" \
  -v thresholdsFile="$thresholds" '
  function percent(covered, all) {
    if (all == 0) return "n/a"
    return sprintf("%.1f %%", int(covered * 1000 / all) / 10)
  }
  # The same figure as Spanish writes it, with a comma before the decimal (ADR 282).
  function percentEs(covered, all,    said) {
    if (all == 0) return "n/d"
    said = percent(covered, all)
    sub(/\./, ",", said)
    return said
  }
  function row(name, label, labelEs, coveredLines, lines, coveredBranches, branches,    threshold, thresholdEs, verdict) {
    threshold = "none"
    thresholdEs = "ninguno"
    verdict = "no threshold"
    if (name in lineThreshold) {
      threshold = lineThreshold[name] " % / " branchThreshold[name] " %"
      thresholdEs = threshold
      verdict = "threshold " threshold
      if (coveredLines * 100 < lineThreshold[name] * lines) {
        verdict = verdict ": LINES BELOW"
        below = 1
      }
      if (coveredBranches * 100 < branchThreshold[name] * branches) {
        verdict = verdict ": BRANCHES BELOW"
        below = 1
      }
    }
    printf "| %s | %s | %s | %s |\n", label, percent(coveredLines, lines), percent(coveredBranches, branches), threshold > table
    printf "| %s | %s | %s | %s |\n", labelEs, percentEs(coveredLines, lines), percentEs(coveredBranches, branches), thresholdEs > tableEs
    printf "  %-28s lines %8s   branches %8s   %s\n", label, percent(coveredLines, lines), percent(coveredBranches, branches), verdict
  }
  BEGIN {
    cores = split(core, coreList, " ")
    for (i = 1; i <= cores; i++) isCore[coreList[i]] = 1
  }
  FNR == NR {
    if ($0 ~ /^[ \t]*(#|$)/) next
    if (NF != 3 || $2 !~ /^[0-9]+$/ || $3 !~ /^[0-9]+$/) {
      print "make coverage: a line of " thresholdsFile " is not <module> <lines> <branches>: " $0 > "/dev/stderr"
      bad = 1
    } else if (!($1 in isCore)) {
      print "make coverage: " $1 " has a threshold, and only the money core has one (ADR 149)." > "/dev/stderr"
      bad = 1
    } else if ($2 < 80 || $3 < 70 || $2 % 5 != 0 || $3 % 5 != 0) {
      print "make coverage: the threshold of " $1 " is not a multiple of five of at least 80 % of lines and 70 % of branches (ADR 149)." > "/dev/stderr"
      bad = 1
    } else {
      lineThreshold[$1] = $2
      branchThreshold[$1] = $3
    }
    next
  }
  {
    modules[++count] = $1
    coveredLines[$1] = $2
    lines[$1] = $3
    coveredBranches[$1] = $4
    branches[$1] = $5
    allCoveredLines += $2
    allLines += $3
    allCoveredBranches += $4
    allBranches += $5
  }
  END {
    for (i = 1; i <= cores; i++) {
      if (!(coreList[i] in lineThreshold)) {
        print "make coverage: the money core'"'"'s module " coreList[i] " has no threshold in " thresholdsFile "." > "/dev/stderr"
        bad = 1
      }
      if (!(coreList[i] in lines) || lines[coreList[i]] == 0) {
        print "make coverage: nothing of the money core'"'"'s module " coreList[i] " was measured." > "/dev/stderr"
        bad = 1
      }
    }
    if (bad) exit 2
    print "Coverage of lines and branches (make coverage, ADR 149):"
    print "| Part | Lines | Branches | Threshold (lines / branches) |" > table
    print "| --- | ---: | ---: | --- |" > table
    print "| Parte | Líneas | Ramas | Umbral (líneas / ramas) |" > tableEs
    print "| --- | ---: | ---: | --- |" > tableEs
    for (i = 1; i <= cores; i++) {
      name = coreList[i]
      row(name, name " (money core)", name " (núcleo del dinero)", coveredLines[name], lines[name], coveredBranches[name], branches[name])
      coreCoveredLines += coveredLines[name]
      coreLines += lines[name]
      coreCoveredBranches += coveredBranches[name]
      coreBranches += branches[name]
    }
    printf "Of the code that moves money, the tests run %s of the lines and %s of the branches\n", percent(coreCoveredLines, coreLines), percent(coreCoveredBranches, coreBranches) > total
    print "([module by module](docs/testing.md#coverage))." > total
    printf "Del código que mueve dinero, las pruebas ejecutan el %s de las líneas y el %s de las ramas\n", percentEs(coreCoveredLines, coreLines), percentEs(coreCoveredBranches, coreBranches) > totalEs
    print "([módulo por módulo](docs/es/testing.md#cobertura))." > totalEs
    for (i = 1; i <= count; i++) {
      name = modules[i]
      if (!(name in isCore)) row(name, name, name, coveredLines[name], lines[name], coveredBranches[name], branches[name])
    }
    row("", "backend, every module", "backend, todos los módulos", allCoveredLines, allLines, allCoveredBranches, allBranches)
    split(panel, counts, " ")
    row("", "panel, its unit tests", "panel, sus pruebas unitarias", counts[1], counts[2], counts[3], counts[4])
    exit (below ? 1 : 0)
  }
' "$thresholds" "$measured" || status=$?

if [ "$status" -gt 1 ]; then
  exit "$status"
fi

# What a file holds, into a document between its two markers, which must be there once each; the rest of it stays as it is.
between_markers() {
  if ! awk -v text="$2" '
    $0 == "<!-- coverage:start -->" {
      print
      while ((getline line < text) > 0) print line
      inside = 1
      starts++
      next
    }
    $0 == "<!-- coverage:end -->" {
      inside = 0
      ends++
    }
    !inside { print }
    END { if (starts != 1 || ends != 1) exit 1 }
  ' "$1" >"$rewritten"; then
    echo "make coverage: $1 must hold <!-- coverage:start --> and <!-- coverage:end --> once each." >&2
    exit 1
  fi
  cat "$rewritten" >"$1"
}
between_markers "$document" "$table"
between_markers "$readme" "$total"
echo "$document has the coverage's table, and $readme the money core's total."
# The same in their Spanish (ADR 282), from the same measures.
if [ -f "$document_es" ] && [ -f "$readme_es" ]; then
  between_markers "$document_es" "$table_es"
  between_markers "$readme_es" "$total_es"
  echo "$document_es has the coverage's table, and $readme_es the money core's total."
fi

if [ "$status" -ne 0 ]; then
  echo "make coverage: a module of the money core is below its threshold (deploy/test/coverage-thresholds.txt)." >&2
  exit 1
fi
echo "make coverage: the money core is at or above its thresholds."
