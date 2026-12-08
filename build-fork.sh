#!/bin/sh
# Build both artefacts of the shiroikuma 魔法絨毯 fork with one version: the signed release APK and
# the amd64 .deb of the desktop app, copied to ~/tmp.
#
# The version of the NEXT build is kept in Android/FlyingCarpet/gradle.properties:
#   BUILD_NUMBER       the counter, "+NNN" in the name; restarts at 0 on a new upstream tag
#   FORK_VERSION_CODE  the Android versionCode; a plain number that only ever rises
# The release is read from core/Cargo.toml (= the upstream tag). This script writes the desktop
# "version" in tauri.conf.json, builds both artefacts, refuses to overwrite an existing one in
# ~/tmp, and only after both are copied raises the two numbers for the next build.
#
# Run from anywhere; run unsandboxed (Gradle and cargo need the network caches and the keystore).
set -eu

ROOT=$(cd "$(dirname "$0")" && pwd)
PROPS="$ROOT/Android/FlyingCarpet/gradle.properties"
CONF="$ROOT/Flying Carpet/src-tauri/tauri.conf.json"

release=$(sed -n 's/^version *= *"\([^"]*\)".*/\1/p' "$ROOT/core/Cargo.toml" | head -1)
bn=$(sed -n 's/^BUILD_NUMBER=\([0-9][0-9]*\)$/\1/p' "$PROPS")
code=$(sed -n 's/^FORK_VERSION_CODE=\([0-9][0-9]*\)$/\1/p' "$PROPS")
[ -n "$release" ] && [ -n "$bn" ] && [ -n "$code" ] || { echo "version numbers not found" >&2; exit 1; }

version="$release+$(printf '%03d' "$bn")"
apk="$HOME/tmp/shiroikuma-mahojutan_${version}_arm64-v8a.apk"
deb="$HOME/tmp/shiroikuma-mahojutan_${version}_amd64.deb"
for f in "$apk" "$deb"; do
  [ -e "$f" ] && { echo "refusing to overwrite $f — raise BUILD_NUMBER in $PROPS" >&2; exit 1; }
done
echo "Building $version (versionCode $code)"

# The desktop version: the single source Tauri copies into the .deb name and control file.
sed -i "s/^\(  \"version\": \"\)[^\"]*\"/\1$version\"/" "$CONF"
grep -q "\"version\": \"$version\"" "$CONF" || { echo "could not write the version into $CONF" >&2; exit 1; }

# APK.
cd "$ROOT/Android/FlyingCarpet"
JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ANDROID_HOME=/home/shiroikuma/android-sdk \
ANDROID_SDK_ROOT=/home/shiroikuma/android-sdk PATH="/usr/lib/jvm/java-21-openjdk-amd64/bin:$PATH" \
  sh ./gradlew :app:assembleRelease --console=plain < /dev/null
mkdir -p "$HOME/tmp"
cp "app/build/outputs/apk/release/shiroikuma-mahojutan_${version}_arm64-v8a-release.apk" "$apk"

# .deb — only the deb bundle, never "all".
cd "$ROOT"
cargo tauri build --bundles deb
cp "target/release/bundle/deb/shiroikuma-mahojutan_${version}_amd64.deb" "$deb"

# Both landed: raise the numbers for the next build.
sed -i "s/^BUILD_NUMBER=.*/BUILD_NUMBER=$((bn + 1))/; s/^FORK_VERSION_CODE=.*/FORK_VERSION_CODE=$((code + 1))/" "$PROPS"

ls -l "$apk" "$deb"
echo "Built $version (versionCode $code); next build: +$(printf '%03d' $((bn + 1))), code $((code + 1))"
