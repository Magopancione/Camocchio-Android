#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
ROOT="$PWD"
if [ -x /usr/libexec/java_home ]; then
 J17=$(/usr/libexec/java_home -v 17 2>/dev/null || true)
 if [ -n "$J17" ]; then export JAVA_HOME="$J17"; export PATH="$JAVA_HOME/bin:$PATH"; fi
fi
if ! java -version 2>&1 | grep -q 'version "17\.'; then
 if command -v brew >/dev/null 2>&1; then
  J17="$(brew --prefix openjdk@17 2>/dev/null || true)/libexec/openjdk.jdk/Contents/Home"
  if [ -x "$J17/bin/java" ]; then export JAVA_HOME="$J17"; export PATH="$JAVA_HOME/bin:$PATH"; fi
 fi
fi
if ! java -version 2>&1 | grep -q 'version "17\.'; then echo 'Serve Java 17: imposta JAVA_HOME e riprova.'; exit 1; fi
for PREVIOUS in "${1:-$ROOT/../Camocchio_Android_0.15}" "$ROOT/../Camocchio_Android_0.5" "$ROOT/../Camocchio_Android_0.3" "$ROOT/../V380_Android_0.2" "$ROOT/../V380_Android_0.1" "$ROOT/../V380_Android_0.1_WORKING_BASELINE" "$HOME/Downloads/V380_Android_0.2" "$HOME/Downloads/V380_Android_0.1"; do
 if [ -d "$PREVIOUS" ] && [ "$PREVIOUS" != "$ROOT" ]; then
  if [ ! -f local.properties ] && [ -f "$PREVIOUS/local.properties" ]; then cp "$PREVIOUS/local.properties" local.properties; fi
  if [ ! -f gradle/wrapper/gradle-wrapper.jar ] && [ -f "$PREVIOUS/gradlew" ] && [ -d "$PREVIOUS/gradle/wrapper" ]; then
   cp "$PREVIOUS/gradlew" gradlew; mkdir -p gradle; cp -R "$PREVIOUS/gradle/wrapper" gradle/
  fi
 fi
done
if [ ! -f local.properties ]; then
 SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
 if [ -z "$SDK" ] && [ -d "$HOME/Library/Android/sdk" ]; then SDK="$HOME/Library/Android/sdk"; fi
 if [ -z "$SDK" ] && command -v brew >/dev/null 2>&1; then
  PREFIX=$(brew --prefix)
  if [ -d "$PREFIX/share/android-commandlinetools/platforms" ]; then SDK="$PREFIX/share/android-commandlinetools"; fi
 fi
 if [ -n "$SDK" ] && [ -d "$SDK" ]; then printf 'sdk.dir=%s\n' "$SDK" > local.properties; fi
fi
if [ ! -f local.properties ] && [ -z "${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}" ]; then
 echo 'SDK non individuato. Passa il percorso del progetto compilato: bash BUILD_MAC.command "/percorso/Camocchio_Android_0.15"'; exit 1
fi
if [ ! -f gradlew ] || [ ! -f gradle/wrapper/gradle-wrapper.jar ]; then
 if command -v gradle >/dev/null 2>&1; then
  TMP=$(mktemp -d);printf 'rootProject.name="wrapper-bootstrap"\n' > "$TMP/settings.gradle"
  gradle -p "$TMP" wrapper --gradle-version 8.9 --distribution-type bin
  cp "$TMP/gradlew" gradlew;mkdir -p gradle;cp -R "$TMP/gradle/wrapper" gradle/;rm -rf "$TMP"
 else echo 'Wrapper mancante: passa il percorso del progetto precedente gia compilato.'; exit 1; fi
fi
chmod +x gradlew
./gradlew assembleDebug
printf '\nAPK pronto: %s/app/build/outputs/apk/debug/app-debug.apk\n' "$ROOT"
echo 'Installazione: adb install -r app/build/outputs/apk/debug/app-debug.apk'
