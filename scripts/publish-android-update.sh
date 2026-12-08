#!/usr/bin/env bash
# Publish a NEXA Android update:
#   1. uploads the APK to a GitHub Release (needs the GitHub CLI `gh`, signed in)
#   2. prints the values to put in Firestore appConfig/android
# Usage: scripts/publish-android-update.sh path/to/NEXA.apk "What's new text" [minVersionCode]
set -euo pipefail
APK="${1:?APK path}"; NOTES="${2:-Bug fixes and improvements}"; MIN="${3:-0}"
SDK="${ANDROID_HOME:-$(grep sdk.dir android/local.properties 2>/dev/null | cut -d= -f2)}"
AAPT="$(ls -d "$SDK"/build-tools/*/ | tail -1)aapt"
NAME=$("$AAPT" dump badging "$APK" | sed -n "s/.*versionName='\([^']*\)'.*/\1/p")
CODE=$("$AAPT" dump badging "$APK" | sed -n "s/.*versionCode='\([0-9]*\)'.*/\1/p")
FILE="NEXA-$NAME.apk"; cp "$APK" "/tmp/$FILE"
REPO=$(gh repo view --json nameWithOwner -q .nameWithOwner)
gh release create "android-v$NAME" "/tmp/$FILE" --title "NEXA $NAME (Android)" --notes "$NOTES"
URL="https://github.com/$REPO/releases/download/android-v$NAME/$FILE"
cat <<OUT

Released NEXA $NAME (versionCode $CODE).
Now open Firebase console → Firestore → appConfig → android and set:
  latestVersionCode  = $CODE        (number)
  latestVersionName  = $NAME        (string)
  apkUrl             = $URL
  notes              = $NOTES
  minVersionCode     = $MIN        (number; 0 = nobody is forced)
Users see the update prompt the next time they open NEXA.
OUT
