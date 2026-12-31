# The Fix it page: a torn command is put right, back and on again, and Fix with a key that is none, which needs the net. What the user has set there is put aside. Good in try.log: "text" with the
# command in one line, torn and in one line again, "no key: " and "wrong key: " with a place
own_away
T="  cat /data/adb/modules/one/module.prop | grep version;
  ls /data/adb/modules
"
start() { field --ei type 131073 --es text "$T"; shown || field --ei type 131073 --es text "$T"; shown || exit 4; }
start; home 0.8; press "Fix it" 0.8; shot
press "Tidy, Spaces and lines" 0.8; press "One version back" 0.8; press "One version on" 0.8; shot
press "Fix, Mistakes only" 0.8; log -t nbfield "no key: $(where "Fix and Cleaner need an AI.*")"
sh $H/module/settings.sh ai new https://api.groq.com/openai/v1 openai/gpt-oss-120b "" Mine not-a-key
press "Fix, Mistakes only" 4; shot; log -t nbfield "wrong key: $(where "The key is not accepted")"
log -t nbfield "sealed: $(ls $D0 | grep -c "nextboard.key.1$") open: $(ls $D0 | grep -c "key.1.new$")"
