# Maintaining the fork

## Branches

- `main` (the default branch) holds the dual-screen work on top of a ScummVM release tag. Work
  happens here directly: GitHub shares build caches only from the default branch, so other
  branches build much slower.
- ScummVM itself comes from the `upstream` remote (`https://github.com/scummvm/scummvm.git`).
- Tags: `duo-pre-v2026.4.0` is the old `duo` branch from before the move to the release tag;
  `wide-rooms-2026-11` is the parked wide-room (16:9) experiment.

## Syncing with ScummVM

The fork follows ScummVM's **releases**, not its development branch: `main` is based on a release
tag (today `v2026.4.0`). Don't use GitHub's "Sync fork" button: it would bring in unreleased work.

1. When ScummVM tags a new release, fetch it:

   ```bash
   git fetch upstream --tags
   ```

2. Merge the tag into `main` (no history rewrite) and push:

   ```bash
   git switch main
   git merge v2026.5.0   # the new tag
   git push origin main
   ```

3. Build and try the app again. Conflicts are most likely in `backends/graphics/windowed.h`,
   the few calls in `backends/graphics/opengl/opengl-graphics.cpp` (the code they call is ours, in
   `backends/graphics/dualscreen/`), the hooks in `engines/scumm/*.cpp` (the code in `engines/scumm/dualscreen/` is ours, but may need fixing when SCUMM internals change) and
   `common/system.h`.

Sync every month or two, or when you want a specific upstream fix, so that each rebase stays
small.

## Releases

Publish built APKs as GitHub Releases on tags (for example `duo-2026.11-1`) and note which
upstream commit they are based on. Do not commit APKs to the repository.

## Contributing to ScummVM

Anything meant for upstream should be a separate branch from `upstream/master`, and must follow
ScummVM's [AI-GUIDELINES.md](../../AI-GUIDELINES.md) and
[CONTRIBUTING.md](../../CONTRIBUTING.md). The dual-screen changes were written with AI
assistance and are not meant for upstream as they stand.
