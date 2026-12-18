# Nikhil Pace Monitor

A small Pixel Watch (Wear OS) app that listens while you speak and buzzes when you need to adjust:

- **One buzz: slow down.** You sped up from your own usual pace.
- **Two buzzes: pause and land your point.** About 45 seconds of talking with no real pause.
- **One long buzz: take a breath.** No breath for 20 seconds, or heart rate well up while you talk (a soft hint, at most every 3 minutes).

It learns your voice in a one time calm check and ignores other voices, such as an interviewer on laptop speakers.

**Privacy:** audio is analysed live on the watch and never saved or sent. The app only goes online to look for its own updates on this page's Releases.

## Updates

The app checks this repository's latest release for `update.json` when it opens. If there is a newer version, an **Update the app** button appears. Tap it, then tap **Update**. The first time, the watch asks you to turn on **Install unknown apps** for this app.

## For whoever builds it

- Build: `gradle assembleDebug` (AGP 8.9.1, Gradle 8.14.3, JDK 17+, compileSdk 35). Plain Java, framework views only.
- Publish an update: bump `versionCode` and `versionName` in `app/build.gradle`, then run `scripts/release.sh "short note"`. It builds the app into `dist/` and pushes it; the **Publish update** workflow turns that into the latest release.
- Signing: every version must be signed with the same key, or the watch refuses the update. The key is not stored here. Nikhil keeps a copy (`debug.keystore`); put it at `~/.android/debug.keystore` before building. `scripts/release.sh` checks the certificate. Never make a new key.
- Tests: see `tests/README.md`. Run them before every release.
