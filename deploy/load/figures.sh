#!/bin/sh
# make figures (ADR 258): what the documents of the measures say, written from what is kept of the runs (document.mjs), in a
# container of the pinned Node image. KEEP="<set> <folder>..." keeps first, as that set, what runs left in folders of target.
set -eu
cd "$(dirname "$0")/../.."

document() {
  # The front page in each language that has it (ADR 282).
  pages=""
  for page in README.md README.es.md; do
    [ -f "$page" ] && pages="$pages --volume $PWD/$page:/repository/$page"
  done
  # shellcheck disable=SC2086 # the volumes of the front pages are separate words on purpose
  docker compose --profile checks run --rm --volume "$PWD/docs:/repository/docs" $pages \
    check-figures node deploy/load/document.mjs "$@"
}

if [ -n "${KEEP:-}" ]; then
  # shellcheck disable=SC2086 # the runs to keep are separate words on purpose
  document keep $KEEP
fi
document
