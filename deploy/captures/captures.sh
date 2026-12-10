#!/bin/sh
# make captures, and make capture for one scene alone (docs/testing.md, ADR 276): the panel's pictures, the front page's GIF and the
# video. A script, web/captures, drives the real panel in the browser of the panel's tests, as a person would, against the stack
# under test with its demo data, created afresh and removed at the end; and FFmpeg makes the files out of what the browser saw. It
# refuses to start while the development stack runs.
#   SCENE=<scene>                one scene alone
#   CAPTURE_LANGUAGE=<languages> those of the panel, and of the words in web/captures/texts, one after the other, each on a
#                                stack of its own with its demo data written in it (ADR 284); en es, if it is not said
#   CAPTURE_THEMES=<themes>      light,dark if it is not said
# Everything goes into target/captures, which git ignores. And the pictures and the GIF that are not the ones that the documents show
# take their place, in docs/captures, whose manifest says from which commit each comes (deploy/captures/keep.mjs): so, only when there
# is nothing else to commit. The video is never kept.
set -eu
cd "$(dirname "$0")/../.."

# FFmpeg, under the GPL: it runs beside the product and never in it, with no network. It is not in compose.yaml, whose images the CI
# keeps: the CI does not use it. Its pin is the one line of deploy/captures/ffmpeg.Dockerfile, which Dependabot watches (ADR 298).
ffmpeg_image=$(sed -n 's/^FROM //p' deploy/captures/ffmpeg.Dockerfile)

LEDGER_TEST_USER=${LEDGER_TEST_USER:-$(id -u):$(id -g)}
export LEDGER_TEST_USER
stack="docker compose --profile stack"
services="stack-database stack-kafka stack-migrate stack-simulator-migrate stack-simulator stack-api stack-api-2 stack-worker stack-worker-webhooks stack-worker-reconciliation stack-web"
scene=${SCENE:-}
languages=${CAPTURE_LANGUAGE:-en es}
began=$(date +%s)

remove() {
  $stack rm --stop --force --volumes $services >/dev/null 2>&1 || true
  docker volume rm payments-ledger_stack-kafka-data >/dev/null 2>&1 || true
}

# The scenes, or the one that was asked for, in the browser of the panel's tests.
scenes() {
  mkdir -p "$made"
  $stack run --rm --no-deps -e LEDGER_CAPTURES=/captures -e LEDGER_CAPTURE_LANGUAGE="$language" \
    -e LEDGER_CAPTURE_THEMES="${CAPTURE_THEMES:-light,dark}" --volume "$PWD/target/captures:/captures" \
    web-browser playwright test --config captures/playwright.config.ts ${scene:+--grep " $scene\$"} "$@"
}

# ff ffmpeg ..., or ff ffprobe ..., on the files that were made: hardened as compose.yaml's containers are (ADR 177, 298).
ff() {
  program=$1
  shift
  docker run --rm --network none --memory 3g --memory-swap 3g --user "$LEDGER_TEST_USER" --read-only --tmpfs /tmp \
    --cap-drop ALL --security-opt no-new-privileges:true --pids-limit 512 --volume "$PWD/$made:/captures" \
    --workdir /captures --entrypoint "/$program" "$ffmpeg_image" -hide_banner "$@"
}

# A picture, as light as it can be without losing anything. No file says who made it, when or where.
picture() {
  ff ffmpeg -loglevel error -y -i "$1.png" -c:v libwebp -lossless 1 -compression_level 6 -quality 100 \
    -map_metadata -1 -fflags +bitexact "$1.webp"
}

# A GIF, with colours of its own, whose last picture stays for as long as the script said.
gif() {
  last=$(awk '$1 == "duration" { last = $2 } END { printf "%.0f", last * 100 }' "$made/$1/pictures.txt")
  ff ffmpeg -loglevel error -y -f concat -safe 0 -i "$1/pictures.txt" -fps_mode passthrough -filter_complex \
    'split[all][same];[same]palettegen[colours];[all][colours]paletteuse=dither=none:diff_mode=rectangle' \
    -final_delay "$last" -loop 0 -map_metadata -1 -fflags +bitexact "$1.gif"
}

# A video, with no sound, at thirty pictures a second.
video() {
  seconds=$(awk '$1 == "duration" { all += $2 } END { printf "%.4f", all }' "$made/$1/pictures.txt")
  ff ffmpeg -loglevel error -y -f concat -safe 0 -i "$1/pictures.txt" -t "$seconds" -vf \
    'fps=30,tpad=stop_mode=clone:stop_duration=60,scale=out_color_matrix=bt709:out_range=tv,format=yuv420p' \
    -c:v libx264 -preset slow -tune animation -crf 18 -color_primaries bt709 -color_trc bt709 -colorspace bt709 \
    -movflags +faststart -map_metadata -1 -fflags +bitexact "$1.mp4"
}

# What can be measured of a video without looking at it: its shape, how long it is, that it is never black, and that in the middle of
# each of its parts it shows the picture that the script took for it, with its words.
measure() {
  shape=$(ff ffprobe -v error -show_entries stream=codec_name,width,height,r_frame_rate -of csv=p=0 "$1.mp4")
  seconds=$(ff ffprobe -v error -show_entries format=duration -of csv=p=0 "$1.mp4")
  black=$(ff ffmpeg -nostats -i "$1.mp4" -vf blackdetect=d=0.03 -f null - 2>&1 | grep -c black_start || true)
  echo "   $1.mp4: $shape, $seconds seconds, black $black times"
  right=true
  [ "$shape" = h264,1920,1080,30/1 ] || right=false
  [ "$black" = 0 ] || right=false
  awk -v seconds="$seconds" 'BEGIN { exit !(seconds >= 60 && seconds <= 90) }' || right=false
  while IFS='	' read -r at shown long words; do
    like=$(ff ffmpeg -nostats -ss "$at" -i "$1.mp4" -i "$1/$shown" -frames:v 1 -lavfi ssim -f null - 2>&1 | sed -n 's/.*All:\([0-9.]*\).*/\1/p')
    echo "   for $long seconds, like its picture ${like:-0}: $words"
    awk -v like="${like:-0}" 'BEGIN { exit !(like >= 0.98) }' || right=false
  done < "$made/$1/parts.txt"
  $right || echo "The video is not as it should be: 1920x1080, 30 a second, 60 to 90 seconds, never black, like its pictures" >&2
  $right
}

if [ -n "$(docker compose ps --quiet --status running postgres kafka api worker simulator web 2>/dev/null)" ]; then
  echo "The development stack is running: make down first. One stack at a time." >&2
  exit 1
fi
for language in $languages; do
  [ -f "web/captures/texts/$language.json" ] || { echo "There are no words of the captures in $language." >&2; exit 1; }
done
$stack build --quiet web-browser
language=${languages%% *}
made=target/captures/$language
if [ -n "$scene" ] && ! scenes --list >/dev/null 2>&1; then
  echo "There is no scene $scene." >&2
  exit 1
fi

# Removed also when the run fails, is interrupted or is stopped: the exit runs the removal.
trap remove EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
docker compose build --quiet api worker simulator web

# Each language on a stack of its own, created afresh: the demo writes its words in that language, and what one language's
# demo made is not what the other's looks for.
for language in $languages; do
  made=target/captures/$language
  remove
  echo "== the stack under test, with its demo data in $language"
  $stack up --detach --wait --quiet-pull $services
  $stack exec -T stack-database psql --quiet --username=ledger --dbname=ledger < deploy/local/demo-data.sql
  $stack run --rm -e LEDGER_DEMO_LANGUAGE="$language" stack-demo

  echo "== the scenes in $language, in a browser"
  if [ -z "$scene" ]; then
    rm -rf "$made"
  else
    rm -rf "$made/$scene" "$made/$scene".* "$made/$scene"-light.* "$made/$scene"-dark.*
  fi
  scenes
  remove

  echo "== the files in $language"
  for taken in "$made"/*.png; do
    name=$(basename "$taken" .png)
    [ ! -e "$taken" ] || [ -e "$made/$name.webp" ] || picture "$name"
  done
  # A film that the documents show is a GIF, and has its note; one that they do not is a video.
  for filmed in "$made"/*/pictures.txt; do
    name=$(basename "$(dirname "$filmed")")
    if [ ! -e "$filmed" ] || [ -e "$made/$name.gif" ] || [ -e "$made/$name.mp4" ]; then
      continue
    elif [ -e "$made/$name.json" ]; then
      gif "$name"
    else
      video "$name"
      measure "$name"
    fi
  done
  ls -l "$made" | awk '$NF ~ /[.](webp|gif|mp4)$/ { print "   " $NF ": " $5 " bytes" }'

  if [ -n "$(git status --porcelain -- . ':!docs/captures')" ]; then
    echo "In $made, and not in docs/captures: there are changes without a commit."
  else
    docker compose --profile checks run --rm -T --volume "$PWD/docs:/repository/docs" check-documents \
      node deploy/captures/keep.mjs "$(git rev-parse HEAD)" "$language" "$scene"
  fi
done
echo "Made in $(($(date +%s) - began)) seconds."
