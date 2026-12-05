#!/bin/zsh
# Zet de huidige code als echte app (release, vooraf vertaald) op de tablet; instellingen en inlog blijven bewaard.
# Gebruik: scripts/op-tablet.sh           de gewone app
#          scripts/op-tablet.sh --test    de testversie (naast de gewone app, niet vooraf vertaald)
set -e
cd "$(dirname "$0")/.."
export JAVA_HOME=/opt/homebrew/opt/openjdk@21
ADB=~/Library/Android/sdk/platform-tools/adb

if [[ "$1" == "--test" ]]; then
  ./gradlew -q assembleGithubDebug
  $ADB install -r app/build/outputs/apk/github/debug/app-github-debug.apk
  exit
fi

./gradlew -q assembleGithubRelease
# Het profiel (.dm) moet precies zo heten als de APK, anders slaat Android het over.
tmp=$(mktemp -d)
cp app/build/outputs/apk/github/release/app-github-release.apk "$tmp/base.apk"
cp app/build/outputs/apk/github/release/baselineProfiles/0/app-github-release.dm "$tmp/base.dm"
$ADB install-multiple -r "$tmp/base.apk" "$tmp/base.dm"
rm -rf "$tmp"
$ADB shell dumpsys package nl.kwillems.zeilersforum | grep -m1 "arm64: \[status"
