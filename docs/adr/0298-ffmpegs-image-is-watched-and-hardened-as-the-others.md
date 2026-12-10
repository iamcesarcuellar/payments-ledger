# 298. FFmpeg's image is watched and hardened as the others are

[Español](../es/adr/0298-ffmpegs-image-is-watched-and-hardened-as-the-others.md)

- Status: accepted; amends [ADR 276](0276-the-captures-come-from-a-script-that-drives-the-panel.md)
- Date: 2026-12-10

## Context

The captures turn the panel's pictures into files with FFmpeg, from an image pinned in their script
([ADR 276](0276-the-captures-come-from-a-script-that-drives-the-panel.md)), so that the CI, which keeps every image of
compose.yaml, does not pull one it never runs. In that script nobody watched it: Dependabot reads Dockerfiles and the
workflows, and the repository's checks read compose.yaml. Its container ran with no network, a memory limit and the
host's user, but kept a writable root, its capabilities and no limit of processes, which every other container drops
([ADR 177](0177-containers-run-without-privileges-on-read-only-file-systems.md)). A newer image, 9.1, was out
unnoticed.

## Considered options

1. Leave it in the script, and look for a newer one by hand now and then.
2. Put it in compose.yaml, where the CI would pull and keep it for nothing.
3. Pin it in a Dockerfile of one line that nothing builds, which the script reads and Dependabot watches with the
   images' bases; and run its container as compose.yaml runs the others.

## Decision

Option 3. `deploy/captures/ffmpeg.Dockerfile` holds the pin, by its tag and its digest, and the script reads it; the
Dependabot configuration watches its folder with the bases of the images, and `make lint` checks it with the
Dockerfiles. FFmpeg runs with a read-only root and a temporary space of its own, no capabilities, no new privileges and a
limit of processes, besides no network, a memory limit and the host's user. The image moves to 9.1, of 334 MB.

## Consequences

- A newer FFmpeg arrives as Dependabot's pull request, applied by hand as every other update.
- The CI still never pulls FFmpeg: the one scene of the captures that it runs stays in the browser, and makes no file.
