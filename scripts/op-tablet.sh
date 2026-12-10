#!/bin/zsh
# Zet de huidige code als echte app (release, vooraf vertaald) op de tablet; instellingen en inlog blijven bewaard.
# Gebruik: scripts/op-tablet.sh           de gewone app
#          scripts/op-tablet.sh --test    de testversie (naast de gewone app, ook geoptimaliseerd en vooraf vertaald)
set -e
cd "$(dirname "$0")/.."
export JAVA_HOME=/opt/homebrew/opt/openjdk@21
ADB=~/Library/Android/sdk/platform-tools/adb

if [[ "$1" == "--test" ]]; then
  # Bouwsoort "proef": een releaseversie met de pakketnaam en sleutel van de debugversie.
  ./gradlew -q assemblePlayProef
  tmp=$(mktemp -d)
  cp app/build/outputs/apk/play/proef/app-play-proef.apk "$tmp/base.apk"
  dm=$(ls app/build/outputs/apk/play/proef/baselineProfiles/0/*.dm 2>/dev/null | head -1)
  if [[ -n "$dm" ]]; then
    cp "$dm" "$tmp/base.dm"
    $ADB install-multiple -r "$tmp/base.apk" "$tmp/base.dm"
  else
    $ADB install -r "$tmp/base.apk"
  fi
  rm -rf "$tmp"
  $ADB shell dumpsys package nl.kwillems.zeilersforum.debug | grep -m1 "arm64: \[status" || true
  exit
fi

./gradlew -q assemblePlayRelease
# Het profiel (.dm) moet precies zo heten als de APK, anders slaat Android het over.
tmp=$(mktemp -d)
cp app/build/outputs/apk/play/release/app-play-release.apk "$tmp/base.apk"
cp app/build/outputs/apk/play/release/baselineProfiles/0/app-play-release.dm "$tmp/base.dm"
$ADB install-multiple -r "$tmp/base.apk" "$tmp/base.dm"
rm -rf "$tmp"
$ADB shell dumpsys package nl.kwillems.zeilersforum | grep -m1 "arm64: \[status"
