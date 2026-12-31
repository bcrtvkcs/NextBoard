#!/data/data/com.termux/files/usr/bin/bash
# As root: module/settings.sh against folders of its own: what it writes, what it lists and what it refuses.
cd "$(dirname "$0")/.."; W=$(mktemp -d); mkdir -p "$W/own" "$W/sd/Download/with space" "$W/sd/Android"
export NEXTBOARD_DIR=$W/own NEXTBOARD_STORAGE=$W/sd; bad=0
# the way a root app runs it, with its own busybox when there is one
B=$(ls /data/adb/ksu/bin/busybox /data/adb/ap/bin/busybox /data/adb/magisk/busybox 2>/dev/null | head -1)
run() { ASH_STANDALONE=1 PATH=/system/bin ${B:-/system/bin/env} sh module/settings.sh "$@"; }
is() { [ "$2" = "$3" ] && echo "good $1" || { echo "BAD  $1: [$2] and not [$3]"; bad=1; }; }
F="$W/sd/Download/with space/it's \$HOME [a].ttf"
cp /system/fonts/DancingScript-Regular.ttf "$F"; cp /system/fonts/NotoColorEmoji.ttf "$W/sd/Download/e.ttf"; cp "$F" "$W/sd/Android/no.ttf"; echo no font at all > "$W/sd/Download/x.otf"
run set greek=0 clips=100 shots=1; is "set and get" "$(run get | tr '\n' ' ')" "greek=0 clips=100 shots=1 "
run open "file:///data/x"; is "only addresses are opened" "$?" 2
is "files, sorted by kind" "$(run files | sort)" "$(printf '%s\n' "emoji $W/sd/Download/e.ttf" "font $F" "font $W/sd/Download/x.otf" | sort)"
echo x > "$W/own/nextboard.tries"
run font "$F"; is "a font with a hard name" "$? $(run get | tail -1) $(cmp "$F" "$W/own/nextboard.font" && echo same) $(ls "$W/own" | grep -c tries)" "0 font=it's \$HOME [a].ttf same 0"
run font "$W/sd/Download/x.otf"; is "no font is refused, the old one stays" "$? $(run get | tail -1)" "2 font=it's \$HOME [a].ttf"
run emoji "$W/sd/Download/e.ttf"; run font; is "back to the phone's, emoji stay" "$(run get | tr '\n' ' ')$(ls "$W/own" | tr '\n' ' ')" "greek=0 clips=100 shots=1 emoji=e.ttf nextboard.conf nextboard.emoji nextboard.emoji.name "
# whom Fix it asks. The key is never shown, not in a report either, and is in no backup
is "an AI and its key" "$(run ai new https://a.example/v1 'm/1' 'it'\''s \\n $x \\\\' "my 'own'" 'sk-1') $(cat "$W/own/nextboard.key.1.new") $(run get | grep ^ai | tr '\n' ' ')" '1 sk-1 ai.1.name=my '\''own'\'' ai.1.url=https://a.example/v1 ai.1.model=m/1 ai.1.say=it'\''s \\n $x \\\\ ai.1.key=1 ai=1 '
is "one more is the one in use, and both keep their keys" "$(run ai new https://b.example/v1 m '' b 'sk-2') $(cat "$W/own"/nextboard.key.[12].new | tr '\n' ' ') $(run get | grep ^ai=)" "2 sk-1sk-2 ai=2"
run use 1; r=$?; for u in 7 '' x '../1'; do run use "$u"; r="$r$?"; done; is "back to the first, and to none that is not there" "$r $(run get | grep ^ai=)" "02222 ai=1"
echo sealed > "$W/own/nextboard.key.1"; run ai 1 https://a.example/v1 m2 '' a >/dev/null; is "without a key the old one stays" "$(cat "$W/own/nextboard.key.1" "$W/own/nextboard.key.1.new" | tr '\n' ' ') $(run get | grep -c -e sk- -e sealed)" "sealed sk-1 0"
run ai 1 https://a.example/v1 m2 '' a sk-3 >/dev/null; is "a new key takes the place of the old one" "$(cat "$W/own"/nextboard.key.1*)" "sk-3"
r=; for u in http://a.example/v1 '' https:// ; do run ai 1 "$u" m '' a k; r="$r$?"; done; run ai 1 https://a.example/v1 '' '' a k; r=$r$?; run ai 1x https://a.example/v1 m '' a k; is "nothing but https, a model, and a number" "$r$? $(cat "$W/own/nextboard.key.1.new")" "22222 sk-3"
run drop 1; r=$?; run drop '*'; is "one goes with its key, the other stays" "$r$? $(ls "$W/own" | grep -e key -e 'ai\.' | tr '\n' ' ')" "02 nextboard.ai.2 nextboard.key.2.new "; rm "$W/own"/nextboard.ai* "$W/own"/nextboard.key*
# a backup, and what comes back from it on another phone. The clips are made here, no real ones
Y=/data/data/com.termux/files/usr/bin/python3; export NEXTBOARD_DEX=$PWD/out/deck.dex TMPDIR=$W
phone() { rm -rf "$W/$1"; mkdir -p "$W/$1/files/nextboard.pictures" "$W/$1/databases"; export NEXTBOARD_DIR=$W/$1/files; $Y -I - "$W/$1" "${@:2}" <<'P'
import sqlite3, sys, os
d = sqlite3.connect(sys.argv[1] + '/databases/nextboard.db')
d.execute('CREATE TABLE clips(_id INTEGER PRIMARY KEY, hash INTEGER NOT NULL, size INTEGER NOT NULL, time INTEGER NOT NULL, pin INTEGER NOT NULL DEFAULT 0, text TEXT NOT NULL, head TEXT)')
for i, c in enumerate(sys.argv[2:]):
    pin, t = c[0] == '!', c.lstrip('!')
    if t == 'big': t = 'سلام big 👩‍💻\n' * 300_000
    pic = t.startswith('pic')
    if pic: open(sys.argv[1] + '/files/nextboard.pictures/' + t[3:] * 32 + '.png', 'w').write(t)
    d.execute('INSERT INTO clips(hash, size, time, pin, text, head) VALUES(?,?,?,?,?,?)', (sum(map(ord, t)), 0 if pic else len(t), 1000 + i, pin, '' if pic else t, '\1' + t[3:] * 32 + '.png' if pic else t[:40]))
d.commit()
P
}
has() { $Y -I - "$NEXTBOARD_DIR" <<'P'
import sqlite3, sys, os
d = sqlite3.connect(sys.argv[1][:-6] + '/databases/nextboard.db')
print(' '.join(('!' if p else '') + (h[1:3] if h[0] == '\1' else t if len(t) < 40 else 'big%d' % len(t)) for t, p, h in d.execute('SELECT text, pin, head FROM clips ORDER BY time, _id')), '|', d.execute('PRAGMA integrity_check').fetchone()[0], '|', *sorted(x[:2] for x in os.listdir(sys.argv[1] + '/nextboard.pictures')))
P
}
phone old one '!two' big pica '!picb'; run set clips=100 calc=0; cp /system/fonts/DancingScript-Regular.ttf "$NEXTBOARD_DIR/nextboard.font"; echo D.ttf > "$NEXTBOARD_DIR/nextboard.font.name"
o=$(run save); is "saved, three texts and two pictures" "$? ${o%% NextBoard*}" "0 3 2"; Z="$W/sd/Download/NextBoard${o#* NextBoard}"
o=$(run save 'pass "w` $x'); is "saved with a password" "$? ${o%% NextBoard*}" "0 3 2"; L="$W/sd/Download/NextBoard${o#* NextBoard}"
is "no text to read in the locked one" "$(head -c 7 "$L") $(grep -c -a clips.db "$L")" "NBLOCK1 0"
is "both are listed" "$(run saved | wc -l) $(run saved | grep -c -F "$L")" "2 1"
phone new two '!mine' pica; run set clips=50
is "only what is new comes" "$(run load "$Z" 0) $(has)" "3 1 !two one !mine aa big3900000 !bb | ok | aa bb"
is "the settings stay" "$(run get | tr '\n' ' ')" "clips=50 "
is "a second time nothing comes" "$(run load "$Z" 1) $(run get | tr '\n' ' ')$(cmp /system/fonts/DancingScript-Regular.ttf "$NEXTBOARD_DIR/nextboard.font" && echo same)" "0 0 clips=100 calc=0 font=D.ttf same"
phone third x; run load "$L" 0 wrong >/dev/null; r=$?; run load "$L" 0 >/dev/null; is "a wrong password and none change nothing" "$r $? $(has)" "3 3 x | ok |"
is "the right one does" "$(run load "$L" 0 'pass "w` $x' >/dev/null; echo $?) $(has | cut -c1-23)" "0 x one !two big3900000 a"
cp "$L" "$W/cut"; truncate -s -9 "$W/cut"; head -c 5000 "$Z" > "$W/half"; phone bad x; r=; for f in "$W/cut" "$W/half" "$W/sd/Download/e.ttf" "$W/none"; do run load "$f" 1 'pass "w` $x' >/dev/null; r="$r$?"; done
is "damaged ones and other files are refused" "$r $(has)" "3222 x | ok |"
o=$(run report); R="$W/sd/Download/$o"; is "a report, without what is in clips" "$? $(grep -cE '^(NextBoard|Android) ' "$R") $(grep -cE 'evil|big big' "$R") $(grep -c '^log:' "$R")" "0 2 0 1"
for n in 2 3; do echo "x $n" > "$NEXTBOARD_DIR/nextboard.tries"; o=$(run report); is "a report after $n starts that went wrong" "$(grep -c "tries: x $n" "$W/sd/Download/$o") $(ls "$NEXTBOARD_DIR" | grep -c tries)" "1 $((n-2))"; done
# short words and locks, which clips have since 1.0.7
more() { $Y -I - "$NEXTBOARD_DIR" "$@" <<'P'
import sqlite3, sys
d = sqlite3.connect(sys.argv[1][:-6] + '/databases/nextboard.db')
if len(sys.argv) > 2:
    d.execute('ALTER TABLE clips ADD COLUMN name TEXT'); d.execute('ALTER TABLE clips ADD COLUMN lock INTEGER NOT NULL DEFAULT 0')
    for s in sys.argv[2:]: t, n, l = s.split(','); d.execute('UPDATE clips SET name=?, lock=? WHERE text=?', (n or None, int(l), t))
    d.commit()
else: print(' '.join('%s,%s,%d' % (t, n or '', l) for t, n, l in d.execute('SELECT text, name, lock FROM clips ORDER BY time, _id')))
P
}
off() { $Y -I - "$NEXTBOARD_DIR" "$@" <<'P'
import sqlite3, sys
d = sqlite3.connect(sys.argv[1][:-6] + '/databases/nextboard.db')
if len(sys.argv) > 2: d.execute('ALTER TABLE clips ADD COLUMN off INTEGER NOT NULL DEFAULT 0'); d.execute('UPDATE clips SET off=1 WHERE text=?', (sys.argv[2],)); d.commit()
else: print(' '.join('%s,%d' % x for x in d.execute('SELECT text, off FROM clips ORDER BY time, _id')))
P
}
cp "$Z" "$W/z.zip"; phone words home bank plain; more home,addr,0 bank,,1; o=$(run save); N="$W/sd/Download/NextBoard${o#* NextBoard}"
phone older x; run load "$N" 0 >/dev/null; is "words and locks come too, also where there were none" "$? $(more | sed 's/x,,0 //')" "0 home,addr,0 bank,,1 plain,,0"
phone taken work; more work,addr,0; run load "$N" 0 >/dev/null; is "a word that is used stays where it is" "$(more | tr ' ' '\n' | sort | tr '\n' ' ')" "bank,,1 home,,0 plain,,0 work,addr,0 "
cp "$N" "$W/n.zip"; phone cleaned home bank; more home,addr,0; off home; o=$(run save); N="$W/sd/Download/NextBoard${o#* NextBoard}"
phone fresh x; run load "$N" 0 >/dev/null; is "off the list there, off the list here" "$? $(off | sed 's/x,0 //')" "0 home,1 bank,0"
phone used work; more work,addr,0; run load "$N" 0 >/dev/null; is "without its word it is in the list" "$(off | tr ' ' '\n' | sort | tr '\n' ' ')" "bank,0 home,0 work,0 "
phone taken work; more work,addr,0; run load "$W/n.zip" 0 >/dev/null
run load "$W/z.zip" 0 >/dev/null; is "an older backup fits too" "$? $(more | grep -c one,,0)" "0 1"
$Y -I - "$W" <<'P'
import sqlite3, sys, zipfile
w = sys.argv[1]
z = zipfile.ZipFile(w + '/evil.zip', 'w')
z.write(w + '/old/databases/nextboard.db', 'clips.db')
for n in ('pictures/../../out', '../out', '/out', 'pictures/' + 'a' * 32 + '.png/../../../out'): z.writestr(n, 'x')
z.writestr('nextboard.conf', 'clips=7\nfoo=$(id)\n; rm x\n'); z.writestr('nextboard.font', 'no font')
z.close()
P
run load "$W/evil.zip" 1 >/dev/null; is "a file made to do harm only brings its clips" "$? $(cat "$NEXTBOARD_DIR/nextboard.conf") $(find "$W" -name out | wc -l) $(ls "$NEXTBOARD_DIR" | tr '\n' ' ')" "0 clips=7 0 nextboard.conf nextboard.pictures "
is "nothing is left behind" "$(ls -d "$W"/nextboard.* "$W"/sd/Download/*.part 2>/dev/null | wc -l)" 0
unset NEXTBOARD_DEX TMPDIR
# as from WebUI X, where Gboard's folder is hidden. The empty folder over it is only for this one process: it stops if others would get it too
G=/data/data/com.google.android.inputmethod.latin; unset NEXTBOARD_DIR NEXTBOARD_STORAGE
if [ -d $G ]; then
  hidden=$(/data/data/com.termux/files/usr/bin/unshare -m --propagation private $BASH -c 'grep -q shared: /proc/self/mountinfo && exit 9; mount -t tmpfs none '$G' && [ ! -d '$G'/files ] && ASH_STANDALONE=1 PATH=/system/bin '${B:-/system/bin/env}' sh "$PWD/module/settings.sh" get'); code=$?
  is "from an app that does not see Gboard's folder" "$code $hidden" "0 $(run get)"
  is "and Gboard still has it" "$([ -d $G/files ] && echo yes)" yes
fi
exit $bad
