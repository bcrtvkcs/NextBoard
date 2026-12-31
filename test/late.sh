#!/data/data/com.termux/files/usr/bin/bash
# As root: module/service.sh starts a Gboard once more that came up without the panel, and leaves every other alone. With processes and folders of its own, Gboard is not touched. 25 seconds.
cd "$(dirname "$0")/.."; W=$(mktemp -d); N=(); boot=$(settings get global boot_count)
trap 'for n in "${N[@]}"; do kill -- -${S[$n]} 2>/dev/null; kill $(pgrep -x -f nb.late.$n) 2>/dev/null; rm -rf /data/data/nb.late.$n; done; rm -rf "$W"' EXIT; trap 'exit 1' TERM INT HUP
declare -A S A
is() { [ "$2" = "$3" ] && echo "good $1" || { echo "BAD  $1: [$2] and not [$3]"; bad=1; }; }; bad=0
# a shell that waits for its input: most programs do not run under another name
app() { (exec -a nb.late.$1 "$BASH" < <(sleep 60)) >/dev/null 2>&1 & A[$1]=$!; }
# <name> <what nextboard.in says after the process id, or nothing> [a folder with tools that go first, with a : after it]
one() {
  N+=($1); mkdir -p /data/data/nb.late.$1/files "$W/$1"; cp module/service.sh "$W/$1/"; touch "$W/$1/deck.dex"; app $1
  [ -z "$2" ] || echo -n "${A[$1]} $2" > /data/data/nb.late.$1/files/nextboard.in
  [ "$1" != off ] || touch "$W/$1/disable"
  NEXTBOARD_APP=nb.late.$1 PATH=$3/system/bin setsid /system/bin/sh "$W/$1/service.sh" >/dev/null 2>&1 </dev/null & S[$1]=$!
}
lives() { kill -0 ${A[$1]} 2>/dev/null && echo lives || echo ended; }
one without; one with $boot; one before $((boot-1)); one off
# Android counts a new start of the phone only after the root scripts began: until then "settings" has the old number
mkdir "$W/bin"; printf '#!/system/bin/sh\n[ $(date +%%s) -lt %s ] && echo %s || echo %s\n' $(($(date +%s)+4)) $((boot-1)) $boot > "$W/bin/settings"; chmod 755 "$W/bin/settings"
one counted $boot "$W/bin:"
sleep 10; log -t nextboard "nb.late $W"; sleep 12
is "started without the panel: once more" "$(lives without) $(grep -c WITHOUT "$W/without/start.txt")" "ended 1"
is "and what the log said is kept for the report, the record itself is gone" "$(grep -c "nb.late $W" "$W/without/start.txt") $(ls "$W/without" | grep -c start.log)" "1 0"
is "the panel of the start before does not count" "$(lives before) $(grep -c WITHOUT "$W/before/start.txt")" "ended 1"
is "with the panel: left alone" "$(lives with) $(grep -c '^with us' "$W/with/start.txt")" "lives 1"
is "with the panel, and the start of the phone is counted late: left alone" "$(lives counted) $(grep -c '^with us' "$W/counted/start.txt")" "lives 1"
is "switched off in the root app: left alone" "$(lives off)" lives
exit $bad
