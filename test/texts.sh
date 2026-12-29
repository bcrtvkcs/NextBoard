#!/data/data/com.termux/files/usr/bin/bash
# Clips and the editor's parts with texts that are hard to draw, sums, and links and numbers. After build.sh, uses what that compiled.
set -e
cd "$(dirname "$0")/.."; W=$PWD/work/unit; mkdir -p "$W"
SDK=$HOME/android-sdk/platforms/android-36/android.jar
javac -nowarn -Xlint:-options -source 17 -target 17 -cp "$SDK:$PWD/work/own" -d "$W" test/unit/Texts.java test/unit/Sums.java test/unit/Finds.java
d8 --min-api 31 --lib "$SDK" --output "$W" $(find "$W" work/own -name '*.class'); chmod 444 "$W/classes.dex"
CLASSPATH=$W/classes.dex /system/bin/app_process /system/bin dev.nextboard.Texts
CLASSPATH=$W/classes.dex /system/bin/app_process /system/bin dev.nextboard.Sums
CLASSPATH=$W/classes.dex /system/bin/app_process /system/bin dev.nextboard.Finds
