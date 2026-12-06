#!/bin/sh
# The time each class of the backend's tests took in the run that has just ended, the longest first, from Surefire's
# report of each class, into backend/tests/target/test-times.txt: make test and its sets write it, whether the run passed
# or not, and the CI's core job keeps it with every run (ADR 237). The reports older than the run's mark, of earlier runs,
# are left out.
# Usage: sh deploy/test/class-times.sh <the run's mark, a file touched when it began>
set -u
cd "$(dirname "$0")/../.."
LC_ALL=C
export LC_ALL

times=backend/tests/target/test-times.txt
find backend/tests/target/surefire-reports -name 'TEST-*.xml' -newer "$1" -exec \
  sed -n 's/^<testsuite .* name="\([^"]*\)" time="\([0-9.,]*\)" tests="\([0-9]*\)".*/\2|\3|\1/p' {} + 2>/dev/null \
  | awk -F'|' '{ gsub(",", "", $1); printf "%9.3f s %5d tests  %s\n", $1, $2, $3 }' | sort -rn > "$times"
echo "The time of each of the $(wc -l < "$times") classes of tests is in $times."
