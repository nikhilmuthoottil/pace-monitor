#!/bin/bash
# Builds the watch app and publishes it as a GitHub release, so the watch can update itself.
# Usage: scripts/release.sh "Short note shown on the watch"
# Needs: Android SDK (ANDROID_HOME), gradle, gh with push access to this repo.
set -euo pipefail
REPO=nikhilmuthoottil/pace-monitor
CERT=e1c2ff576a08337f9b3f9175804fb9a4b421c9542d5072e44c1f0d72f63bcd93   # the key the app on the watch is signed with
NOTES="${1:-}"
cd "$(dirname "$0")/.."

# 1. The signing key must be the one the watch app was first installed with.
KS="$HOME/.android/debug.keystore"
[ -f "$KS" ] || { echo "Signing key missing at $KS. Ask Nikhil for his saved copy (debug.keystore). Never make a new one."; exit 1; }

# 2. Version from app/build.gradle (bump versionCode before every release).
CODE=$(grep -o 'versionCode [0-9]*' app/build.gradle | grep -o '[0-9]*')
NAME=$(grep -o "versionName '[^']*'" app/build.gradle | cut -d"'" -f2)
TAG="v$NAME"
if git tag -l | grep -qx "$TAG" || grep -q "\"versionCode\": $CODE," dist/update.json 2>/dev/null; then echo "Version $NAME ($CODE) already released. Bump versionCode and versionName first."; exit 1; fi

# 3. Build and check it is signed with the same key, or the watch will refuse the update.
gradle assembleDebug --no-daemon -q
APK=app/build/outputs/apk/debug/app-debug.apk
SIGNER=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)/apksigner
"$SIGNER" verify --print-certs "$APK" | grep -q "$CERT" || { echo "APK is signed with the wrong key. Not publishing."; exit 1; }
mkdir -p dist; cp "$APK" dist/NikhilPaceMonitor.apk
printf '{"versionCode": %s, "versionName": "%s", "apk": "https://github.com/%s/releases/download/%s/NikhilPaceMonitor.apk", "notes": "%s"}\n' \
  "$CODE" "$NAME" "$REPO" "$TAG" "$NOTES" > dist/update.json

# 4. Commit and push. The "Publish update" workflow turns dist/ into the latest release.
git add dist app/build.gradle
git commit -q -m "Release $TAG"
git push -q origin main
echo "Pushed $TAG (versionCode $CODE). GitHub publishes the release in about a minute."
