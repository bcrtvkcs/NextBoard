#!/system/bin/sh
# The root half, started once after boot: sees to it that Gboard has our part (late), and does for the page Scan what an app cannot. The keyboard asks through a pipe in its private folder, so no other app can, and gets nothing but what stands below:
#   <number> screen <display> | before     what is on the screen, or in the app before it (See.java)
#   <number> photos | camera               Gboard may see pictures, use the camera: asked for with a tap on our page
# root apps run scripts with tools of their own, and those know no security labels
[ -z "$ASH_STANDALONE" ] || { unset ASH_STANDALONE; exec /system/bin/sh "$0" "$@"; }
M=${0%/*}; G=${NEXTBOARD_APP:-com.google.android.inputmethod.latin}; D=/data/data/$G/files; A=$D/nextboard.ask; B=$D/nextboard.told
P=android.permission.READ_MEDIA_IMAGES; [ $(getprop ro.build.version.sdk) -ge 33 ] || P=android.permission.READ_EXTERNAL_STORAGE
# Right after the phone started, Gboard can be faster than Zygisk or this root half, and that one lives on without us. Then it starts once more, one time only. What happened is for the report
late() {
  # written as it comes: some phones forget their log within seconds. Of Android's own lines only those about Gboard and the unlock get into the report
  logcat -b main,events -v time -s nextboard zygiskd64:W zygiskd-companion64:W zygisk-core64:W am_proc_start am_proc_died am_kill uc_finish_user_unlocking uc_finish_user_unlocked > $M/start.log & L=$!
  seen; sleep 5; kill $L; grep -E "nextboard|zygisk|uc_|$G" $M/start.log | tail -n 40; rm -f $M/start.log
}
seen() {
  w=; n=0; i=0
  until [ -d $D ]; do sleep 2; done
  while [ $i -lt 90 ]; do
    i=$((i+1)); sleep 2
    p=$(pgrep -U $(stat -c %u $D) -x -f $G) && [ ! -f $M/disable ] || continue
    [ "$(cat $D/nextboard.in 2>/dev/null)" != "$p $(settings get global boot_count)" ] || { echo "with us, $(date +%T), $(cut -d. -f1 /proc/uptime) s after the start of the phone"; return; }
    [ "$p" = "$w" ] || { w=$p; n=0; }
    n=$((n+1)); [ $n -ge 6 ] || continue
    echo "WITHOUT us, $(date +%T), $(cut -d. -f1 /proc/uptime) s after the start of the phone, up for $(ps -o ETIME= -p $p | tr -d ' '), so once more"
    kill $p; return
  done
  echo "no Gboard"
}
late > $M/start.txt 2>/dev/null </dev/null &
while [ -f $M/deck.dex ]; do
  # before the first unlock there is no such folder
  if [ -d $D ] && rm -f $A $B && mkfifo -m 600 $A $B && chown -h $(stat -c %u:%g $D) $A $B && chcon -h $(stat -c %C $D) $A $B; then
    exec 3<>$A 4<>$B
    # gone when the user clears Gboard's data
    while [ -p $A ]; do
      read -r -t 600 id what display <&3 || continue
      case $id in *[!0-9a-f]*|"") continue;; esac
      case $display in *[!0-9]*) continue;; esac
      [ -f $M/disable ] && continue
      case $what in
        screen|before) CLASSPATH=$M/deck.dex timeout 9 app_process / dev.nextboard.See $id $what ${display:-0} >&4 2>/dev/null </dev/null;;
        photos) pm grant $G $P >/dev/null 2>&1 </dev/null; printf %sE $id >&4;;
        camera) pm grant $G android.permission.CAMERA >/dev/null 2>&1 </dev/null; printf %sE $id >&4;;
      esac
    done
  fi
  sleep 10
done
