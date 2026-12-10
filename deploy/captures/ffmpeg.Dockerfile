# FFmpeg, for the panel's captures (make captures, ADR 298). Never built: deploy/captures/captures.sh reads this line and
# runs the image as it is published, by its tag and its digest, so that Dependabot watches it with the images' bases.
FROM mwader/static-ffmpeg:9.1-1@sha256:52d9dd0ea1d6521e6205634f27bb187860b1c5a4bb8f7f1279aded27184ae138
