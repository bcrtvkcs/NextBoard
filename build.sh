#!/usr/bin/env bash
# out/NextBoard.zip, the module, and for the tests out/test.apk, a text field to type into, and out/screen.dex. "build.sh dex" makes only the panel, out/deck.dex, "build.sh zip" leaves the tests out.
# On the phone as it is. Elsewhere (.github/workflows/release.yml): ANDROID_JAR, and CARGO_BUILD_TARGET with its linker.
set -euo pipefail
cd "$(dirname "$0")"
SDK=${ANDROID_JAR:-$HOME/android-sdk/platforms/android-36/android.jar}
W=$PWD/work; rm -rf "$W"; mkdir -p "$W"/{gen/dev/nextboard,own,test,zip/zygisk} out
# from what is in it, so the same code has the same name
ID=$(cat java/dev/nextboard/*.java symbols/*.txt lang/*.txt | sha256sum | cut -c1-8)
echo "package dev.nextboard; final class Build { static final String ID = \"$ID\"; }" > "$W/gen/dev/nextboard/Build.java"
mkdir -p "$W/zip/webroot"; python3 symbols/make.py "$W/gen/dev/nextboard/Groups.java" "$W/zip/webroot/groups.js"
python3 lang/make.py "$W/gen/dev/nextboard/Words.java" "$W/zip/webroot/words.js"
javac -nowarn -Xlint:-options -source 17 -target 17 -cp "$SDK" -d "$W/own" java/dev/nextboard/*.java "$W/gen/dev/nextboard/"*.java
d8 --release --min-api 31 --lib "$SDK" --output "$W" $(find "$W/own" -name '*.class')
cp "$W/classes.dex" out/deck.dex
echo "panel $ID, $(stat -c %s out/deck.dex) bytes"
[ "${1:-}" = dex ] && exit

# no paths of this machine in it
(cd zygisk && RUSTFLAGS="--remap-path-prefix=$HOME=~ --remap-path-prefix=$PWD=nextboard --remap-path-prefix=${PREFIX:-/usr}=usr" cargo build -j2 --release --locked --quiet) &
(
  [ "${1:-}" = zip ] && exit
  mkdir -p "$W/tdex" "$W/screen"
  javac -nowarn -Xlint:-options -source 17 -target 17 -cp "$SDK" -d "$W/screen" tools/Screen.java
  d8 --min-api 31 --lib "$SDK" --output "$W/screen" $(find "$W/screen" -name '*.class'); cp "$W/screen/classes.dex" out/screen.dex
  javac -nowarn -Xlint:-options -source 17 -target 17 -cp "$SDK:$W/own" -d "$W/test" test/java/dev/nextboard/*.java test/java/dev/nextboard/test/*.java
  d8 --min-api 31 --lib "$SDK" --output "$W/tdex" $(find "$W/own" "$W/test" -name '*.class')
  mkdir -p "$W/assets"; cp -r module/webroot "$W/assets/"; cp "$W/zip/webroot/"{groups,words}.js "$W/assets/webroot/"; cp art/logo.png "$W/assets/webroot/icon.png"
  aapt2 compile -o "$W/res.zip" --dir test/res
  aapt2 link -I "$SDK" -A "$W/assets" --manifest test/AndroidManifest.xml -o "$W/t.apk" "$W/res.zip"
  (cd "$W/tdex" && zip -q "$W/t.apk" classes.dex)
  zipalign -f 4 "$W/t.apk" "$W/ta.apk"
  [ -f test/key.p12 ] || keytool -genkeypair -keystore test/key.p12 -storetype PKCS12 -storepass testtest -alias t -keyalg RSA -validity 20000 -dname CN=test >/dev/null 2>&1
  apksigner sign --ks test/key.p12 --ks-pass pass:testtest --out out/test.apk "$W/ta.apk"
) &
wait %1; wait %2
cp "zygisk/target/${CARGO_BUILD_TARGET:+$CARGO_BUILD_TARGET/}release/libnextboard.so" "$W/zip/zygisk/arm64-v8a.so"
cp -r module/* out/deck.dex "$W/zip/"
# 24: the test builds from before this repo, a root app only goes up
{ cat module/module.prop; echo "version=${VERSION:-test}"; echo "versionCode=$(($(git rev-list --count HEAD) + 24))"; } > "$W/zip/module.prop"
cp art/banner.png "$W/zip/"; cp art/logo.png "$W/zip/webroot/icon.png"
# Magisk runs these two; KernelSU and APatch do not need them
mkdir -p "$W/zip/META-INF/com/google/android"; printf '#MAGISK\n' > "$W/zip/META-INF/com/google/android/updater-script"
cat > "$W/zip/META-INF/com/google/android/update-binary" <<'P'
#!/sbin/sh
OUTFD=$2
ZIPFILE=$3
. /data/adb/magisk/util_functions.sh
install_module
P
rm -f out/NextBoard.zip; (cd "$W/zip" && zip -qr9 "$W/../out/NextBoard.zip" .)
ls -l out
