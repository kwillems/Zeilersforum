#!/bin/zsh
# Bouwt de Play-versie (zonder updater) als app-bundle (.aab), ondertekend met de uploadsleutel.
# Het wachtwoord van de uploadsleutel wordt gevraagd en niet opgeslagen.
# Gebruik: scripts/maak-play.sh        → releases/zeilersforum-<versie>.aab
set -e
cd "$(dirname "$0")/.."
export JAVA_HOME=/opt/homebrew/opt/openjdk@21
KEYTOOL=$JAVA_HOME/bin/keytool
JARSIGNER=$JAVA_HOME/bin/jarsigner

read -rs "ZF_UPLOAD_PASSWORD?Wachtwoord van de uploadsleutel: "
echo
export ZF_UPLOAD_PASSWORD
# Eerst controleren, zodat een typfout niet pas na het bouwen blijkt.
if ! $KEYTOOL -list -keystore signing/zeilersforum-upload.jks -storepass:env ZF_UPLOAD_PASSWORD >/dev/null 2>&1; then
  echo "Wachtwoord klopt niet." >&2
  exit 1
fi

./gradlew -q testPlayDebugUnitTest bundlePlayRelease
unset ZF_UPLOAD_PASSWORD

version=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts | head -1)
mkdir -p releases
out=releases/zeilersforum-$version.aab
cp app/build/outputs/bundle/playRelease/app-play-release.aab "$out"

# Moet met de uploadsleutel ondertekend zijn (SHA-256 5E:FE:89:13…).
if $JARSIGNER -verify -verbose -certs "$out" 2>/dev/null | grep -q "CN=Zeilersforum upload"; then
  echo "Klaar: $out (ondertekend met de uploadsleutel)"
else
  echo "Let op: $out is niet met de uploadsleutel ondertekend." >&2
  exit 1
fi
