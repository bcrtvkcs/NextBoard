# A terminal opens and the keyboard with it, five times: it has to give one height and stay there. Before 1.0.4 it came with its row of numbers first, 80 px higher. NB_TERM as in terminal.sh. NB_QUIET=20 before until.sh: only after so many seconds without a touch.
C=/data/data/com.google.android.inputmethod.latin/files/nextboard.conf; [ -f $C ] && cp -p $C $C.was
trap '$K stop; am force-stop $P; rm -f $F /data/local/tmp/nbu.xml; end; if [ -f $C.was ]; then mv $C.was $C; else rm -f $C; fi' EXIT
sh $H/module/settings.sh set term=${NB_TERM:-1} mic=0
for i in 1 2 3 4 5; do
  T=$(date '+%m-%d %H:%M:%S.000'); am start -f 0x10008000 --display $D -n $P/.Term >/dev/null; sleep 0.8; input -d $D tap 500 300; sleep 1.3; shown || exit 4
  # only of the terminal itself: the app on the real screen can say the height of its own keyboard in the same moment
  s=$(logcat -d -v raw --pid=$(pidof $P) -T "$T" | sed -n 's/^WindowInsets changed:.*ime:\[0,0,0,\([0-9]*\)\].*/\1/p' | uniq | tr '\n' ' '); [ $(echo $s | wc -w) = 1 ] && echo "good opens at $s" || echo "BAD  opens at $s"
  am force-stop $P; sleep 0.5
done
