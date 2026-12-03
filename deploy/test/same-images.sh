#!/bin/sh
# The image that runs is the image that was tested (ADR 188). make test-stack and make test-web build the four images
# of this project and run them as the stack under test: this records the identifier of each one right after that build,
# and later checks that every container of the stack under test that runs one of them runs that very image. A container
# left from an older build, or an image that came from anywhere else, fails the run.
#   same-images.sh record <file>   writes each image's name and identifier into <file>;
#   same-images.sh check <file>    checks the containers of the stack under test against <file>.
set -eu

images="payments-ledger-api payments-ledger-worker payments-ledger-simulator payments-ledger-web"
action=${1:-}
file=${2:-}
if [ -z "$file" ] || { [ "$action" != record ] && [ "$action" != check ]; }; then
  echo "usage: same-images.sh record|check <file>" >&2
  exit 2
fi

if [ "$action" = record ]; then
  for image in $images; do
    printf '%s %s\n' "$image" "$(docker image inspect --format '{{.Id}}' "$image")"
  done > "$file"
  exit 0
fi

checked=0
wrong=""
for id in $(docker ps --all --quiet --filter label=com.docker.compose.project=payments-ledger); do
  set -- $(docker inspect --format '{{index .Config.Labels "com.docker.compose.service"}} {{.Config.Image}} {{.Image}}' "$id")
  case "$1" in
    stack-*) ;;
    *) continue ;;
  esac
  built=$(awk -v image="$2" '$1 == image { print $2 }' "$file")
  [ -n "$built" ] || continue
  checked=$((checked + 1))
  [ "$3" = "$built" ] || wrong="$wrong $1 ($2)"
done
if [ "$checked" -eq 0 ]; then
  echo "no container of the stack under test runs an image of this project" >&2
  exit 1
fi
if [ -n "$wrong" ]; then
  echo "these containers run another image than the one this run built:$wrong" >&2
  exit 1
fi
echo "$checked containers of the stack under test run the images this run built"
