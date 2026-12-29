#!/usr/bin/env bash
# The zip leaves this repo: these files and no others, a module.prop the root apps and the KernelSU store take, nothing of the machine that built it. check-zip.sh <zip>
set -euo pipefail
bad=0; no() { echo "::error::$*"; bad=1; }
want='META-INF/com/google/android/update-binary META-INF/com/google/android/updater-script banner.png common/repo.yaml customize.sh deck.dex module.prop service.sh settings.sh webroot/config.json webroot/groups.js webroot/icon.png webroot/index.html webroot/words.js zygisk/arm64-v8a.so'
[ "$(unzip -Z1 "$1" | grep -v '/$' | LC_ALL=C sort | xargs)" = "$want" ] || no "not the files that belong into it: $(unzip -Z1 "$1" | grep -v '/$' | LC_ALL=C sort | xargs)"
d=$(mktemp -d); unzip -q "$1" -d "$d"
for k in id name version versionCode author description updateJson; do [ "$(grep -c "^$k=." "$d/module.prop")" = 1 ] || no "module.prop: $k"; done
grep -qxE 'versionCode=[1-9][0-9]{0,8}' "$d/module.prop" || no "module.prop: versionCode is no number"
id=$(sed -n 's/^id=//p' "$d/module.prop")
grep -qF "/data/adb/modules/$id/settings.sh" "$d/webroot/index.html" || no "the page looks in another module than $id"
grep -qaF "/data/adb/modules/$id" "$d/zygisk/arm64-v8a.so" || no "the start part looks in another module than $id"
head -c 4 "$d/deck.dex" | grep -q dex || no "deck.dex is no dex"
if grep -rlaE "/home/runner|/Users/|$HOME" "$d" || grep -rla --exclude='*.so' "com\.termux/" "$d"; then no "paths of the build machine"; fi
rm -r "$d"
[ $bad = 0 ] && echo "zip good"
exit $bad
