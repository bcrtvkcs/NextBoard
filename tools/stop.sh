#!/system/bin/sh
# As root: ends a test run of until.sh or gboard.sh, by their numbers, and lets gboard.sh clean up behind itself.
H=$(cd "$(dirname "$0")/.." && pwd)
me() { ps -A -o PID,ARGS | grep -E "^ *[0-9]+ (timeout [0-9]+ )?sh (-c sh )?$H/tools/(until|gboard)\.sh"; }
for p in $(me | grep until.sh | awk '{print $1}'); do kill -9 $p && echo "ended $p"; done
for p in $(me | grep gboard.sh | grep -v timeout | awk '{print $1}'); do kill $p && echo "ended $p"; done
sleep 3; me | cut -c1-90; settings get secure default_input_method
# what a run that was cut off read from the screens: the phone's own is in it too
rm -f /data/local/tmp/nbu.xml /data/local/tmp/nbg
