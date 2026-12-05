#!/bin/sh
# Runs the examples of the API guide (docs/api/README.md) as they are written, in their order and in one shell, against
# the stack under test with its demo data (make test-stack, ADR 142), or against the local cluster's entrance over HTTPS
# (make test-cluster, ADR 203). The guide's first block points at the local stack; here API points at what GUIDE_API
# names instead: by default the stack's panel, which forwards /api as it does for a browser. Every command must
# succeed, a pipe as a whole included, and a command that ends with a comment saying what it answers (# 401, for
# instance) must have printed it. The script prints every block and what it printed, and fails at the first block that
# does not do what the guide says.
set -eu

guide=${1:?the guide to run}
api=${GUIDE_API:-http://web:8080/api/v1}
target=${GUIDE_TARGET:-the stack under test}
work=$(mktemp -d /work/guide.XXXXXX)
cd "$work"

# The fenced sh blocks of the guide, each into a file of its own, numbered in order.
awk -v dir="$work" '
  /^```sh$/ { inside = 1; count++; file = sprintf("%s/block-%02d.sh", dir, count); next }
  /^```$/ && inside { inside = 0; close(file); next }
  inside { print > file }
' "$guide"

# A reader that stops before its input ends (head) leaves the command before it writing into a closed pipe, and the pipe
# as a whole then fails (141) or not, as the processes happen to be scheduled. Every example reads its whole input.
if grep -n -E '\|[[:space:]]*head([[:space:]]|$)' block-*.sh >&2; then
  echo "An example of the API guide pipes into head, which fails at random under pipefail: sed -n 1p reads it all." >&2
  exit 1
fi

# One script: the blocks in order, each after a marker, with the guide's own address of the local stack left out.
{
  echo 'set -eu'
  echo 'set -o pipefail'
  echo "API=$api"
  for block in block-*.sh; do
    # On a line of its own: curl leaves what it printed without an end of line.
    echo "printf '\\n@@ $block\\n'"
    grep -v '^API=' "$block" || true
  done
  echo "printf '\\n'"
} > guide.sh

status=0
sh guide.sh > output.txt 2>&1 || status=$?
blocks=0
for block in block-*.sh; do
  blocks=$((blocks + 1))
  echo "== $block"
  sed 's/^/   | /' "$block"
  # What this block printed: the lines after its marker and before the next one.
  awk -v marker="@@ $block" '$0 == marker { inside = 1; next } /^@@ block-/ { inside = 0 } inside' output.txt > printed.txt
  sed 's/^/   > /' printed.txt
  if grep -q "^@@ $block\$" output.txt; then :; else
    echo "The API guide's examples stopped before $block." >&2
    exit 1
  fi
  for expected in $(grep -E '#[[:space:]]*[a-z0-9-]+$' "$block" | sed -E 's/.*#[[:space:]]*([a-z0-9-]+)$/\1/'); do
    if ! grep -q -- "$expected" printed.txt; then
      echo "The block $block of the API guide did not print $expected, as it says." >&2
      exit 1
    fi
  done
done
if [ "$status" -ne 0 ]; then
  echo "The API guide's examples ended with status $status: the last block above failed." >&2
  exit 1
fi
echo "api guide: $blocks blocks of examples run against $target, as written"
