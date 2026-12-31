#!/usr/bin/env bash
# Publish the fork's built APK for the in-app updater.
#
# The app checks the fork's main branch manifest:
#   https://raw.githubusercontent.com/darklighterz/elementx-android-fork/main/manifest.json
# which names the APK's sha256 and a GitHub release asset URL. This script uploads the APK as the
# asset "elementx.apk" on the rolling release tagged "rolling" (not "latest": GitHub reserves that
# tag name for /releases/latest and its download URL 404s), writes manifest.json, commits it on
# main and pushes.
#
# Run from branch main at the commit to release (i.e. after merging develop into main):
#   scripts/publish-github.sh [path/to/apk]
set -euo pipefail
REPO="${REPO:-darklighterz/elementx-android-fork}"
APP_BRANCH="${APP_BRANCH:-main}"
REMOTE="${REMOTE:-fork}"
APK="${1:-app/build/outputs/apk/fdroid/release/app-fdroid-arm64-v8a-release.apk}"
cd "$(dirname "$0")/.."

[ "$(git rev-parse --abbrev-ref HEAD)" = "$APP_BRANCH" ] || { echo "check out $APP_BRANCH first"; exit 1; }
[ -f "$APK" ] || { echo "no APK at $APK"; exit 1; }

SHA="$(sha256sum "$APK" | cut -d' ' -f1)"
BYTES="$(stat -c %s "$APK")"
BUILT="$(git rev-parse --short HEAD)"
TAG="rolling"
APK_URL="https://github.com/${REPO}/releases/download/${TAG}/elementx.apk"

if ! gh release view "$TAG" --repo "$REPO" >/dev/null 2>&1; then
  gh release create "$TAG" --repo "$REPO" --target "$APP_BRANCH" \
    --title "Latest build" --notes "Rolling build of the fork. Source: branch $APP_BRANCH." --latest
fi
# The asset must be named elementx.apk for the URL in the manifest; gh uploads under the file's
# own name, so copy it to that name first (the "path#label" form sets a label, not the name).
ASSET_DIR="$(mktemp -d)"
trap 'rm -rf "$ASSET_DIR"' EXIT
cp "$APK" "$ASSET_DIR/elementx.apk"
gh release upload "$TAG" "$ASSET_DIR/elementx.apk" --repo "$REPO" --clobber

python3 - "$SHA" "$BYTES" "$BUILT" "$APK_URL" <<'EOF'
import json, sys, time
sha, n, built, url = sys.argv[1], int(sys.argv[2]), sys.argv[3], sys.argv[4]
m = {"sha256": sha, "bytes": n, "built": built, "apk": url, "at": int(time.time())}
with open("manifest.json", "w") as f:
    f.write(json.dumps(m, indent=2) + "\n")
EOF

git add manifest.json
if git diff --cached --quiet; then
  echo "manifest unchanged"
else
  git commit -q -m "Release manifest: ${BUILT}"
fi
git push "$REMOTE" "$APP_BRANCH"
echo "published ${BUILT} sha256 ${SHA}"
