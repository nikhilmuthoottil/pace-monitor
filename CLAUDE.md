# Notes for Claude

- The owner is not a coder. Use plain UK English, short steps, no dashes in text shown on the watch.
- Keep the app small: one mode, three buzzes, no new menus.
- Test before handing anything over (`tests/`), then release with `scripts/release.sh`. Bump `versionCode` every time.
- Never change the signing key or the `applicationId`, or the watch can no longer update.
- `Updater.REPO` in the app points at this repository: do not rename it.
