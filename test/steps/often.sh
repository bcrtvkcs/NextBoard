# Ctrl and A six times in a terminal with only letters and an English layout: Gboard sends the letter from a thread of its own then, and what goes wrong there does not go wrong every time. Good in try.log: "button: All" six times.
C=/data/data/com.google.android.inputmethod.latin/files/nextboard.conf; [ -f $C ] && cp -p $C $C.was
trap '$K stop; am force-stop $P; rm -f $F /data/local/tmp/nbu.xml; end; if [ -f $C.was ]; then mv $C.was $C; else rm -f $C; fi' EXIT
sh $H/module/settings.sh set term=0 ctrla=1
am start -f 0x10008000 --display $D -n $P/.Term >/dev/null; sleep 0.8; input -d $D tap 500 300; sleep 1.3; shown || { input -d $D tap 500 300; sleep 1.3; }; shown || exit 4
b=$(where Keys); [ -n "$b" ] || { echo "the keys are not beside the microphone"; exit 5; }; tap $b Keys 0.8; c=$(where Ctrl); x=$(where ABC); tap $c Ctrl 0.4; tap $x ABC 0.8
for i in 1 2 3 4 5 6; do
  [ $i = 1 ] || { tap $b Keys 0.6; tap $c Ctrl 0.4; tap $x ABC 0.9; }
  log -t nbfield "== $i"; tap 270 1540 e 0.1 # with Ctrl on it is Ctrl and E, and that ends Ctrl
  tap $b Keys 0.6; tap $c Ctrl 0.4; tap $x ABC 0.9
  tap 75 1665 a 0.7; n=$(where All); log -t nbfield "button: ${n:+All}${n:-not All}"; tap 1025 1795 backspace 0.6
done; shown || exit 4
