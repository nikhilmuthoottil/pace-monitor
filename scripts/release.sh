#!/bin/bash
# Builds the watch app and publishes it as a GitHub release, so the watch can update itself.
# Usage: scripts/release.sh "Short note shown on the watch"
# Needs: Android SDK (ANDROID_HOME), gradle, gh with push access to this repo.
set -euo pipefail
REPO=nikhilmuthoottil/pace-monitor
CERT=e1c2ff576a08337f9b3f9175804fb9a4b421c9542d5072e44c1f0d72f63bcd93   # the key the app on the watch is signed with
NOTES="${1:-}"
cd "$(dirname "$0")/.."

# 1. The signing key. It is kept on a DRAFT release, which only people with write access can see.
KS="$HOME/.android/debug.keystore"
if [ ! -f "$KS" ]; then
  mkdir -p "$HOME/.android"
  ID=$(gh api "repos/$REPO/releases" --jq '.[] | select(.draft and .name=="PRIVATE signing key") | .assets[] | select(.name=="debug.keystore") | .id' | head -1)
  [ -n "$ID" ] || { echo "Signing key not found on the draft release. Stop: a new key would break updates."; exit 1; }
  gh api -H "Accept: application/octet-stream" "repos/$REPO/releases/assets/$ID" > "$KS"
fi

# 2. Version from app/build.gradle (bump versionCode before every release).
CODE=$(grep -o 'versionCode [0-9]*' app/build.gradle | grep -o '[0-9]*')
NAME=$(grep -o "versionName '[^']*'" app/build.gradle | cut -d"'" -f2)
TAG="v$NAME"
if gh api "repos/$REPO/releases/tags/$TAG" >/dev/null 2>&1; then echo "Release $TAG already exists. Bump versionCode and versionName first."; exit 1; fi

# 3. Build and check it is signed with the same key, or the watch will refuse the update.
gradle assembleDebug --no-daemon -q
APK=app/build/outputs/apk/debug/app-debug.apk
SIGNER=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)/apksigner
"$SIGNER" verify --print-certs "$APK" | grep -q "$CERT" || { echo "APK is signed with the wrong key. Not publishing."; exit 1; }
OUT=$(mktemp -d); cp "$APK" "$OUT/NikhilPaceMonitor.apk"
printf '{"versionCode": %s, "versionName": "%s", "apk": "https://github.com/%s/releases/download/%s/NikhilPaceMonitor.apk", "notes": "%s"}\n' \
  "$CODE" "$NAME" "$REPO" "$TAG" "$NOTES" > "$OUT/update.json"

# 4. Publish. The watch reads releases/latest/download/update.json.
RID=$(gh api "repos/$REPO/releases" -f tag_name="$TAG" -f target_commitish=main -f name="$TAG" -f body="$NOTES" -F make_latest=true --jq .id)
for f in NikhilPaceMonitor.apk update.json; do
  gh api -X POST "https://uploads.github.com/repos/$REPO/releases/$RID/assets?name=$f" \
    -H "Content-Type: application/octet-stream" --input "$OUT/$f" --jq .browser_download_url
done
echo "Published $TAG (versionCode $CODE)."
