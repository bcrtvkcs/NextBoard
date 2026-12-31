# The Fix it page in a terminal (Term takes text like Termux) with suggestions, needs an English layout and the net. Two words are typed and Fix asks with a key that is none, then Enter, and the
# page offers the clip copied last. No pictures: that clip is the user's own. What the user has set is put aside. Good in try.log: "asked: " and "clip: " with places, and no "one word: "
C=$D0/nextboard.conf
[ -f $C ] && cp -p $C $C.was; own_away
trap '$K stop; am force-stop $P; rm -f $F /data/local/tmp/nbu.xml; end; if [ -f $C.was ]; then mv $C.was $C; else rm -f $C; fi' EXIT
sh $H/module/settings.sh set term=1; sh $H/module/settings.sh ai new https://api.groq.com/openai/v1 openai/gpt-oss-120b "" Mine not-a-key
am start -f 0x10008000 --display $D -n $P/.Term >/dev/null; sleep 0.8; input -d $D tap 500 300; sleep 1.3; shown || { input -d $D tap 500 300; sleep 1.3; }; shown || exit 4
tap 486 1505 t 0.35; tap 270 1505 e 0.35; tap 540 1920 space 0.35; tap 486 1505 t 0.35; tap 270 1505 e 0.7
home 0.8; press "Fix it" 0.8; press "Fix, Mistakes only" 4; log -t nbfield "asked: $(where "The key is not accepted")"; w=$(where "One word alone.*"); [ -n "$w" ] && log -t nbfield "one word: $w"
press ABC 0.8; tap 1000 1920 Enter 0.8; home 0.8; press "Fix it" 0.8; log -t nbfield "clip: $(where "Your last clip") $(where Paste)"
