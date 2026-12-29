# Select on the Edit page in a terminal, NB_TERM as in terminal.sh. Good in try.log: by itself it sends nothing and ↑ comes with Shift, with the setting on it is Enter and ↑ comes alone; both times "he" is typed before.
C=/data/data/com.google.android.inputmethod.latin/files/nextboard.conf; [ -f $C ] && cp -p $C $C.was
trap '$K stop; am force-stop $P; rm -f $F /data/local/tmp/nbu.xml; end; if [ -f $C.was ]; then mv $C.was $C; else rm -f $C; fi' EXIT
if [ "${NB_TERM:-1}" = 0 ]; then Q=1540; A=1665; else Q=1505; A=1640; fi
for on in 0 1; do
  sh $H/module/settings.sh set term=${NB_TERM:-1} enter=$on
  am start -f 0x10008000 --display $D -n $P/.Term >/dev/null; sleep 0.8; input -d $D tap 500 300; sleep 1.3; shown || { input -d $D tap 500 300; sleep 1.3; }; shown || exit 4
  log -t nbfield "== enter=$on"; tap 645 $A h 0.35; tap 270 $Q e 0.6
  home 0.8; press Edit 0.6; press Select 0.6; $K shot $O/select$on.png; $K shot $O/select$on.png; press "↑" 0.6; shown || exit 4
  am force-stop $P; sleep 0.5
done
