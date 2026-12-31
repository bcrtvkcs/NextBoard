#!/system/bin/sh
# For the page in webroot. The files are Gboard's own, so that the panel can read them.
#   get                  what is set, and which version this is
#   open <address>       in the app for it
#   set greek=0 clips=100 ...   all of it anew; shots=1 lets Gboard see pictures too
#   ai <number> <address> <model> <wishes> <name> [key]   one of those Fix it can ask; "new" is one more, and it is asked from then on. Without a key the one from before stays. The keyboard seals it
#   use <number>         Fix it asks this one
#   drop <number>        this one goes, with its key
#   files                the font files on the storage, "font" or "emoji" before each
#   apps                 installed user app package names, one per line
#   font | emoji [file]  use this one in the keyboard, or without a file the phone's; Gboard starts again
#   save [password]      clips, pictures and settings into one file in Download; says its name and how many clips and pictures
#   saved                the backups on the storage, the newest first
#   report               versions, settings and errors into one file in Download, no clips and nothing typed; Gboard starts again for it. Says its name
#   load <file> <0|1> [password]   adds what is in it, with 1 also the settings; says how many are new. Ends with 2: no backup, 3: wrong password, 4: no clips here yet
# root apps run scripts with tools of their own, and those know no security labels
[ -z "$ASH_STANDALONE" ] || { unset ASH_STANDALONE; exec /system/bin/sh "$0" "$@"; }
G=com.google.android.inputmethod.latin; D=${NEXTBOARD_DIR:-/data/data/$G/files}; F=$D/nextboard.conf; S=${NEXTBOARD_STORAGE:-/data/media/0}
# WebUI X, and KernelSU at times, run it with what an app sees, and there the folders of other apps are hidden: once more with what the phone itself sees
[ -d $D ] || [ "$(readlink /proc/self/ns/mnt)" = "$(readlink /proc/1/ns/mnt)" ] || exec nsenter -t 1 -m -- /system/bin/sh "$0" "$@"
[ -d $D ] || exit 1
P=android.permission.READ_MEDIA_IMAGES; [ $(getprop ro.build.version.sdk) -ge 33 ] || P=android.permission.READ_EXTERNAL_STORAGE
own() { chown $(stat -c %u:%g $D) "$1" && chmod 600 "$1" && chcon $(stat -c %C $D) "$1"; }
# Backup.java, in a folder only root can see: what is in clips is nobody else's business
backup() {
  T=$(mktemp -d ${TMPDIR:-/data/local/tmp}/nextboard.XXXXXX) || exit 1
  trap 'rm -rf "$T"' EXIT; trap 'exit 1' HUP INT TERM
  CLASSPATH=${NEXTBOARD_DEX:-${0%/*}/deck.dex} app_process / dev.nextboard.Backup $1 ${D%/files} "$2" $T $3 2>&1
}
case $1 in
get) cat $F 2>/dev/null; for k in font emoji; do [ -f $D/nextboard.$k ] && echo "$k=$(cat $D/nextboard.$k.name)"; done
  for f in $D/nextboard.ai.[0-9]*; do
    [ -f $f ] || continue
    n=${f##*.}; sed "s/^/ai.$n./" $f; { [ -f $D/nextboard.key.$n ] || [ -f $D/nextboard.key.$n.new ]; } && echo ai.$n.key=1
  done
  [ -f $D/nextboard.ai ] && echo "ai=$(cat $D/nextboard.ai)"
  # may it see pictures: without that there are no screenshots
  [ -n "$NEXTBOARD_DIR" ] || { dumpsys package $G 2>/dev/null | grep -qE "$P: granted=true" && echo photos=1; sed -n "/^version=/p" "${0%/*}/module.prop"; }; exit 0;;
open) case $2 in https://*) ;; *) exit 2;; esac
  O=$(am start -a android.intent.action.VIEW -d "$2" 2>&1) && case $O in *Error*) false;; esac || exit 1;;
set) shift
  for l in "$@"; do printf '%s\n' "$l"; done > $F.new && own $F.new && mv $F.new $F || exit 1
  # wanting screenshots means that Gboard may see pictures
  case " $* " in *" shots=1 "*) [ -n "$NEXTBOARD_DIR" ] || pm grant $G $P;; esac;;
apps)
  [ -n "$NEXTBOARD_DIR" ] && exit 0
  pm list packages -3 2>/dev/null | sed 's/^package://' | sort
  exit 0;;
ai) case $3 in https://?*) ;; *) exit 2;; esac; [ -n "$4" ] || exit 2
  N=$2; [ "$N" != new ] || { N=1; while [ -f $D/nextboard.ai.$N ]; do N=$((N+1)); done; }
  case $N in ''|*[!0-9]*) exit 2;; esac
  A=$D/nextboard.ai; K=$D/nextboard.key.$N
  # a key never goes to the address of another, not for a moment
  [ "$2" != new ] && [ -z "$7" ] || rm -f $K $K.new
  # not echo: it would make something else of a backslash
  printf 'name=%s\nurl=%s\nmodel=%s\nsay=%s\n' "$6" "$3" "$4" "$5" > $A.new && own $A.new && mv $A.new $A.$N || exit 1
  [ -z "$7" ] || { printf %s "$7" > $K.open && own $K.open && mv $K.open $K.new; } || exit 1
  [ "$2" != new ] || { echo $N > $A.new && own $A.new && mv $A.new $A; } || exit 1
  echo $N;;
use) A=$D/nextboard.ai; case $2 in ''|*[!0-9]*) exit 2;; esac; [ -f $A.$2 ] || exit 2
  echo $2 > $A.new && own $A.new && mv $A.new $A || exit 1;;
drop) case $2 in ''|*[!0-9]*) exit 2;; esac
  rm -f $D/nextboard.ai.$2 $D/nextboard.key.$2 $D/nextboard.key.$2.new;;
files)
  find $S -maxdepth 6 -path $S/Android -prune -o -type f \( -iname '*.ttf' -o -iname '*.otf' \) -print 2>/dev/null | head -n 200 | while read -r f; do
    # by the names of the tables in it: emoji are pictures or have colors
    if head -c 1024 "$f" | grep -qaE 'CBDT|COLR|sbix'; then echo "emoji $f"; else echo "font $f"; fi
  done;;
save) N="NextBoard backup $(date '+%Y-%m-%d %H.%M')"; [ -n "$2" ] && N="$N.locked" || N="$N.zip"
  export NEXTBOARD_WORD=$2; mkdir -p $S/Download; O=$(backup save "$S/Download/$N") || exit $?
  # like a file another app put there, so that everyone may copy it away
  chown $(stat -c %u:%g $S/Download) "$S/Download/$N"; chmod 660 "$S/Download/$N"; echo "$O $N";;
report) N="NextBoard report $(date '+%Y-%m-%d %H.%M').txt"; mkdir -p $S/Download; X=${0%/*}
  prop() { sed -n "s/^$2=//p" $1/module.prop 2>/dev/null | head -1; }
  # its start is what goes wrong on some phones, and the log forgets it soon
  T=$(date '+%m-%d %H:%M:%S.000')
  # started again on purpose does not count as a start that went wrong: a few reports in a row would switch us off. When we are off already, that stays to be seen
  I="$(cat $D/nextboard.in 2>/dev/null), Gboard was $(pidof $G)"
  W=$(cat $D/nextboard.tries 2>/dev/null); case $W in *" 3") ;; *) rm -f $D/nextboard.tries;; esac
  if [ -z "$NEXTBOARD_DIR" ]; then
    kill $(pidof $G) 2>/dev/null; i=0
    until logcat -d -T "$T" -s nextboard 2>/dev/null | grep -q 'in, build' || [ $i -ge 16 ]; do i=$((i+1)); sleep 0.5; done
  fi
  {
    echo "NextBoard $(prop $X version) ($(prop $X versionCode))$(for f in disable remove update; do [ -e $X/$f ] && echo ", $f"; done)"
    dumpsys package $G 2>/dev/null | sed -nE 's/^ *(versionName=.*|versionCode=[0-9]+).*/Gboard \1/p;s/^ *(primaryCpuAbi=.*)/\1/p' | sort -u
    echo "Android $(getprop ro.build.version.release), SDK $(getprop ro.build.version.sdk), $(getprop ro.product.manufacturer) $(getprop ro.product.model), $(getprop ro.build.display.id)"
    echo "keyboard: $(settings get secure default_input_method 2>/dev/null)"
    echo "root:$(for r in ksu ap magisk; do [ -e /data/adb/$r ] && echo " $r"; done | tr -d '\n')"
    echo "Zygisk modules:"; for m in /data/adb/modules/*; do { [ -d $m/zygisk ] || case $m in *zygisk*|*rezygisk*|*neozygisk*) true;; *) false;; esac; } && echo "  $(prop $m name) $(prop $m version)$([ -e $m/disable ] && echo ', off')"; done
    echo; echo "in Gboard's folder:"; (cd $D && ls -l 2>/dev/null | awk '/ nextboard/{print "  " $1, $5, $NF}'); [ -z "$W" ] || echo "  tries: $W"
    ls -l ${D%/files}/databases/nextboard.db 2>/dev/null | awk '{print "  " $1, $5, "nextboard.db"}'
    echo; echo "start:"; sed 's/^/  /' $X/start.txt; echo "  in: $I"
    echo; echo "settings:"; tr '\n' ' ' < $F 2>/dev/null; echo
    echo; echo "log:"; logcat -d -v time -s nextboard zygiskd 2>/dev/null | grep -v '^-----' | tail -n 150
    # what a crash says may have a piece of a text in it, so only its kind and where it was
    echo; echo "crashes:"; logcat -d -v raw -b crash 2>/dev/null | grep -A 40 "Process: $G" | sed -nE "s/^(Process: [a-z.]+).*/\1/p;s/^((Caused by: )?[A-Za-z0-9_.\$]+(Exception|Error)).*/\1/p;/^[[:space:]]+at /p" | tail -n 80
  } > "$S/Download/$N" 2>/dev/null || exit 1
  chown $(stat -c %u:%g $S/Download) "$S/Download/$N"; chmod 660 "$S/Download/$N"; echo "$N";;
saved) find $S -maxdepth 6 -path $S/Android -prune -o -type f -name 'NextBoard backup*' \( -name '*.zip' -o -name '*.locked' \) -print 2>/dev/null | while read -r f; do echo "$(stat -c '%Y %s' "$f") $f"; done | sort -rn | head -n 50;;
load) [ -f "$2" ] || exit 2
  export NEXTBOARD_WORD=$4; O=$(backup load "$2" $3); R=$?
  # written by root; the pictures and settings are the keyboard's
  chown $(stat -c %u:%g $D) $D/nextboard.pictures; chmod 700 $D/nextboard.pictures; chcon $(stat -c %C $D) $D/nextboard.pictures
  for f in $D/nextboard.pictures/* $D/nextboard.conf $D/nextboard.recent $D/nextboard.style $D/nextboard.bar $D/nextboard.font $D/nextboard.emoji $D/nextboard.*.name ${D%/files}/databases/nextboard.db*; do [ -f "$f" ] && [ "$(stat -c %u "$f")" != "$(stat -c %u $D)" ] && own "$f"; done
  [ $R = 0 ] || { echo "$O"; exit $R; }
  rm -f $D/nextboard.tries; [ -n "$NEXTBOARD_DIR" ] || kill $(pidof $G) 2>/dev/null; echo "$O";;
font|emoji) K=$D/nextboard.$1
  if [ -n "$2" ]; then
    case $(head -c 4 "$2" | od -An -tx1 | tr -d ' \n') in 00010000|4f54544f|74727565) ;; *) exit 2;; esac
    [ $(stat -c %s "$2") -le 67108864 ] || exit 2
    cp "$2" $K.new && own $K.new && echo "${2##*/}" > $K.name && mv $K.new $K || exit 1
  else rm -f $K $K.name; fi
  # started again on purpose does not count as a start that went wrong
  rm -f $D/nextboard.tries; [ -n "$NEXTBOARD_DIR" ] || kill $(pidof $G) 2>/dev/null; exit 0;;
esac
