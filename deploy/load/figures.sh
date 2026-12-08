#!/bin/sh
# make figures (ADR 258): what the documents of the measures say, written from what is kept of the runs (document.mjs), in a
# container of the pinned Node image. KEEP="<set> <folder>..." keeps first, as that set, what runs left in folders of target.
set -eu
cd "$(dirname "$0")/../.."

document() {
  docker compose --profile checks run --rm --volume "$PWD/docs:/repository/docs" --volume "$PWD/README.md:/repository/README.md" \
    check-figures node deploy/load/document.mjs "$@"
}

if [ -n "${KEEP:-}" ]; then
  # shellcheck disable=SC2086
  document keep $KEEP
fi
document
