#!/system/bin/sh
# For the page in webroot. The files are Gboard's own, so that the panel can read them.
#   get                  what is set
#   set greek=0 clips=100 ...   all of it anew; shots=1 lets Gboard see pictures too
#   files                the font files on the storage, "font" or "emoji" before each
#   apps                 installed user app package names, one per line
#   font | emoji [file]  use this one in the keyboard, or without a file the phone's; Gboard starts again
# root apps run scripts with tools of their own, and those know no security labels
[ -z "$ASH_STANDALONE" ] || { unset ASH_STANDALONE; exec /system/bin/sh "$0" "$@"; }
G=com.google.android.inputmethod.latin; D=${NEXTBOARD_DIR:-/data/data/$G/files}; F=$D/nextboard.conf; S=${NEXTBOARD_STORAGE:-/data/media/0}
# WebUI X, and KernelSU at times, run it with what an app sees, and there the folders of other apps are hidden: once more with what the phone itself sees
[ -d $D ] || [ "$(readlink /proc/self/ns/mnt)" = "$(readlink /proc/1/ns/mnt)" ] || exec nsenter -t 1 -m -- /system/bin/sh "$0" "$@"
[ -d $D ] || exit 1
P=android.permission.READ_MEDIA_IMAGES; [ $(getprop ro.build.version.sdk) -ge 33 ] || P=android.permission.READ_EXTERNAL_STORAGE
own() { chown $(stat -c %u:%g $D) $1 && chmod 600 $1 && chcon $(stat -c %C $D) $1; }
case $1 in
get) cat $F 2>/dev/null; for k in font emoji; do [ -f $D/nextboard.$k ] && echo "$k=$(cat $D/nextboard.$k.name)"; done
  # may it see pictures: without that there are no screenshots
  [ -n "$NEXTBOARD_DIR" ] || { dumpsys package $G 2>/dev/null | grep -qE "$P: granted=true" && echo photos=1; }; exit 0;;
set) shift
  for l in "$@"; do printf '%s\n' "$l"; done > $F.new && own $F.new && mv $F.new $F || exit 1
  # wanting screenshots means that Gboard may see pictures
  case " $* " in *" shots=1 "*) [ -n "$NEXTBOARD_DIR" ] || pm grant $G $P;; esac;;
apps)
  [ -n "$NEXTBOARD_DIR" ] && exit 0
  pm list packages -3 2>/dev/null | sed 's/^package://' | sort
  exit 0;;
files)
  find $S -maxdepth 6 -path $S/Android -prune -o -type f \( -iname '*.ttf' -o -iname '*.otf' \) -print 2>/dev/null | head -n 200 | while read -r f; do
    # by the names of the tables in it: emoji are pictures or have colors
    if head -c 1024 "$f" | grep -qaE 'CBDT|COLR|sbix'; then echo "emoji $f"; else echo "font $f"; fi
  done;;
font|emoji) K=$D/nextboard.$1
  if [ -n "$2" ]; then
    case $(head -c 4 "$2" | od -An -tx1 | tr -d ' \n') in 00010000|4f54544f|74727565) ;; *) exit 2;; esac
    [ $(stat -c %s "$2") -le 67108864 ] || exit 2
    cp "$2" $K.new && own $K.new && echo "${2##*/}" > $K.name && mv $K.new $K || exit 1
  else rm -f $K $K.name; fi
  # started again on purpose does not count as a start that went wrong
  rm -f $D/nextboard.tries; [ -n "$NEXTBOARD_DIR" ] || kill $(pidof $G) 2>/dev/null; exit 0;;
esac
