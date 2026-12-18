# Notes for Claude

- The owner is not a coder. Use plain UK English, short steps, no dashes in text shown on the watch.
- Keep the app small: one mode, three buzzes, no new menus.
- Test before handing anything over (`tests/`), then release with `scripts/release.sh`. Bump `versionCode` every time.
- The signing key is not in this repo. Nikhil keeps `debug.keystore`; ask him to upload it if `~/.android/debug.keystore` is missing.
- Never change the signing key or the `applicationId`, or the watch can no longer update.
- `Updater.REPO` in the app points at this repository: do not rename it.
- This repo is public. Never commit the owner's own data: form links, Sheet or Drive ids, transcripts, the signing key. The form link is a setting typed on the watch and stored only there.
- The watch sends numbers only (7 fields, see `Sender.java`). Never send words or audio.
