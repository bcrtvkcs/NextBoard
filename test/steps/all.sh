# Select all in a terminal (Term takes text like Termux), NB_TERM as in terminal.sh. Good in try.log: after the first three letters only the next two, after Ctrl and A and the backspace nothing; all.png has "All" above the letters (taken twice, the first can be of a moment before). The settings are as before after it
C=/data/data/com.google.android.inputmethod.latin/files/nextboard.conf; [ -f $C ] && cp -p $C $C.was
trap '$K stop; am force-stop $P; rm -f $F /data/local/tmp/nbu.xml; end; if [ -f $C.was ]; then mv $C.was $C; else rm -f $C; fi' EXIT
sh $H/module/settings.sh set term=${NB_TERM:-1} ctrla=1
# the positions are good for an English and a Persian layout: with only letters there is a row of digits, and all is higher
if [ "${NB_TERM:-1}" = 0 ]; then Q=1540; A=1665; X=1795; else Q=1505; A=1640; X=1775; fi
am start -f 0x10008000 --display $D -n $P/.Term >/dev/null; sleep 0.8; input -d $D tap 500 300; sleep 1.3; shown || { input -d $D tap 500 300; sleep 1.3; }; shown || exit 4
t() { tap 486 $Q t 0.35; tap 270 $Q e 0.7; }
tap 645 $A h 0.35; tap 270 $Q e 0.35; tap 970 $A l 0.6
home 0.8; press Edit 0.6; press "Select all" 0.6; $K shot $O/edit.png; press ABC 0.8; t
home 0.8; press Keys 0.6; press Ctrl 0.4; press ABC 0.8; tap 75 $A a 0.8; $K shot $O/all.png; $K shot $O/all.png; log -t nbfield "desc: $(where All)"; tap 1025 $X backspace 0.6; t; shown || exit 4
