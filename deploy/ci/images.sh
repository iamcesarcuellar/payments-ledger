#!/bin/sh
# The CI's cache of the pinned images (ADR 150): the images that compose.yaml pins in its x-base-images block, written to
# one file each so that the next run of a job loads them instead of pulling them again. Only pinned images, and only
# those present: an image this project builds is built again by every run. A job may leave some out, by their names in
# that block (IMAGES_LEAVE_OUT=observability,...): it pulls each when it first needs it (ADR 222).
#   images.sh save <folder>   writes each pinned image that is present into <folder> (a file already written is kept)
#                             and removes the files of images compose.yaml no longer pins, or the job leaves out;
#   images.sh load <folder>   loads every pinned image written into <folder> that the job keeps, all at once.
set -eu
cd "$(dirname "$0")/../.."

action=${1:-}
folder=${2:-}
if [ -z "$folder" ] || { [ "$action" != save ] && [ "$action" != load ]; }; then
  echo "usage: images.sh save|load <folder>" >&2
  exit 2
fi

# The pinned images, one per line, in the order compose.yaml lists them. An image pinned by its digest (the bases of the
# images this project builds, ADR 187) is loaded without a name, as docker save keeps none for a digest: the build that
# asks for it again reads its manifest from the registry, finds the image already there and downloads no layer.
pinned() {
  awk -v leave=",${IMAGES_LEAVE_OUT:-}," '/^x-base-images:/ { inside = 1; next }
    inside && /^[^ #]/ { exit }
    inside && $2 ~ /^&[a-z-]+-image$/ { name = $1; sub(/:$/, "", name); if (index(leave, "," name ",") == 0) print $3 }' \
    compose.yaml
}

# The file an image is written to: its name with / and : turned into _.
file_of() {
  printf '%s/%s.tar' "$folder" "$(printf '%s' "$1" | tr '/:' '__')"
}

if [ "$action" = load ]; then
  # All at once: Docker loads each image's layers on its own, and the largest no longer waits behind the others.
  loaded=0
  loading=""
  for image in $(pinned); do
    file=$(file_of "$image")
    [ -f "$file" ] || continue
    docker load --quiet --input "$file" >/dev/null &
    loading="$loading $!:$(basename "$file")"
    loaded=$((loaded + 1))
  done
  for each in $loading; do
    wait "${each%%:*}" || { echo "images: ${each#*:} could not be loaded from $folder" >&2; exit 1; }
  done
  echo "images: $loaded loaded from $folder"
  exit 0
fi

mkdir -p "$folder"
kept=""
saved=0
for image in $(pinned); do
  file=$(file_of "$image")
  kept="$kept $(basename "$file")"
  if [ -f "$file" ] || ! docker image inspect "$image" >/dev/null 2>&1; then
    continue
  fi
  docker save --output "$file" "$image"
  saved=$((saved + 1))
done
for file in "$folder"/*.tar; do
  [ -f "$file" ] || continue
  case " $kept " in
    *" $(basename "$file") "*) ;;
    *) rm -f "$file" ;;
  esac
done
echo "images: $saved written into $folder"
