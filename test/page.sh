#!/system/bin/sh
# As root: [L="de ar"] page.sh <folder>. The module's settings page in the test app on the unseen screen: every part of it in English and Persian, dark and light, as pictures. What it asks root for is checked.
O=$1; H=$(cd "$(dirname "$0")/.." && pwd); K="sh $H/tools/screen.sh"; P=dev.nextboard.test
cp $H/out/test.apk /data/local/tmp/nbtest.apk; pm install -r /data/local/tmp/nbtest.apk >/dev/null || exit 1; rm /data/local/tmp/nbtest.apk
trap '[ -z "$LOG" ] || kill $LOG; $K stop; am force-stop $P' EXIT; trap 'exit 1' TERM INT HUP
$K start </dev/null >/dev/null 2>&1; D=$(sed -n 's/^display //p' /data/local/tmp/nbt/log)
# from now on and not at the end: a busy phone forgets its log within a minute
logcat -v raw -T "$(date '+%m-%d %H:%M:%S.000')" -s nbfield:I chromium:E > $O/log.txt & LOG=$!
web() { am start -f 0x10008000 --display $D -n $P/.Web "$@" >/dev/null; sleep ${W:-1.7}; }
for l in ${L:-en fa}; do for p in clips typing symbols look backup about; do web --es lang $l --es page $p $([ $l$p = enclips -o $l$p = fatyping ] && echo "--ez light true"); $K shot $O/$l-$p.png; done; done
W=2.4
web --es lang en --es page typing --es js "ctrla=[...document.querySelectorAll('#page-typing .row')].find(x=>x.innerText.includes('Ctrl+A'));ctrla.click();scrollTo(0,9999)"; $K shot $O/en-ask.png
tap() { echo "[...document.querySelectorAll('button')].find(x=>x.innerText.startsWith('$1')).click();"; }
web --es lang en --es page typing --es js "$(tap '7 days')$(tap 'Remove doubles')$(tap Deutsch)$(tap Calculator)$(tap Ctrl+A)$(tap 'Turn it on')"
web --es lang en --es page backup --es js "i=document.querySelector('#page-backup input');i.value='it\\'s \$x';$(tap 'Save to')"
# what comes of it stands below the button and above the tabs, and nothing jumps
seen() { echo "setTimeout(()=>{const e=[...document.querySelectorAll('.say')].find(x=>!x.hidden).getBoundingClientRect(),r=$2.getBoundingClientRect(),n=document.querySelector('nav').getBoundingClientRect();run('seen $1 '+(e.top>=r.bottom&&e.bottom<=n.top))},900)"; }
web --es lang en --es page about --es js "scrollTo(0,9999);$(tap 'Write a report')$(seen report report)"; sleep 0.6; $K shot $O/en-report.png
web --es lang en --es page symbols --es js "window.ksu=undefined;const w=pages.symbols.querySelector('.row');w.click();setTimeout(()=>{window.ksu={exec:()=>{}}},300)"; sleep 0.6; $K shot $O/en-lost.png
web --es lang fa --es page backup --es js "document.querySelector('#page-backup .row').click();i=document.querySelectorAll('#page-backup input')[1];i.value='wrong';document.querySelectorAll('#page-backup .main')[1].click()"; $K shot $O/fa-wrong.png
web --es lang en --es page backup --es js "r=document.querySelectorAll('#page-backup [aria-expanded]')[1];r.click();f=r.nextSibling;f.querySelector('[role=switch]').click();f.querySelector('.main').click()"
# whom Fix it asks. The key belongs to one address and goes with no other
# not echo, it would break the lines
put() { printf %s "[...document.querySelectorAll('#page-typing label')].find(x=>x.innerText.startsWith('$1')).querySelector('input,textarea').value=$2;"; }
web --es lang en --es page typing --es js "$(tap 'Add an AI')$(tap Other)$(put Address "'http://ai.example.com/v1'")$(put Model "'m 1'")$(put Key "'sk 1'")$(tap Save)$(put Address "'https://ai.example.com/v1/'")$(put Key "''")$(tap Save)$(put Key "'sk 2'")$(put Name "'it\\'s mine'")$(put 'Your wishes' "'it\\'s\\\\n\\nme'")$(tap Save)"
web --es lang en --es page typing --es js "$(tap 'Add an AI')$(tap Gemini)$(put Key "'sk 3'")$(tap Save)"
# another model for one that is saved: its key stays, and with another address it does not
more() { echo "document.querySelectorAll('#page-typing .more')[$1].click();"; }
web --es lang en --es page typing --es js "$(more 0)$(put Model "'m 2'")$(tap Save)$(seen ai aiCard)"; sleep 0.6; $K shot $O/en-ais.png
web --es lang en --es page typing --es js "$(more 0)$(put Address "'https://api.groq.com/openai/v2'")$(tap Save)"
web --es lang en --es page typing --es js "$(more 0)aiCard.scrollIntoView()"; $K shot $O/en-ai-known.png
web --es lang en --es page typing --es js "$(more 1)$(put Address "'https://evil.example.com/v1'")$(tap Save)who.scrollIntoView({block:'end'})"; $K shot $O/en-ai.png
drop="who.querySelector('.two').lastChild.click();"
web --es lang en --es page typing --es js "$(tap 'My own')$(more 0)$drop$(more 0)$(more 0)$drop$(more 1)$drop$drop"
web --es lang fa --es page typing --es js "document.querySelectorAll('#page-typing .more')[1].click();aiCard.scrollIntoView()"; $K shot $O/fa-ai.png
web --es lang fa --es page typing --ez none true --es js "aiAdd.click();chips.children[2].click();aiCard.scrollIntoView()"; $K shot $O/fa-ai-new.png
web --es lang en --es page typing --ez none true --ez light true --es js "aiAdd.scrollIntoView({block:'center'})"; $K shot $O/en-ai-none.png
web --es lang en --es page typing --es js "document.querySelectorAll('#page-typing [aria-expanded]').forEach(x=>x.click());scrollTo(0,300)"; $K shot $O/en-dates.png
web --es lang en --es page typing --es js "scrollTo(0,500)"; $K shot $O/en-typing2.png
web --es lang en --es page look --es js "document.querySelector('#about').click();$(tap Channel)"
sed "s|sh /data/adb/modules/nextboard/settings.sh||" $O/log.txt > $O/asked.txt; chmod 666 $O/*
asked() { grep -qF -e "$2" $O/asked.txt && echo "good $1" || { echo "BAD  $1"; grep "root:" $O/asked.txt | grep -vE " (get|files|saved)$"; }; }
asked "switches keep the rest, Ctrl+A after the warning" "set clips=100 days=7 paste=0 term=0 mic=0 ctrla=1 enter=0 left=0 shots=1 calc=0 again=1 twins=1 dates=5 code=1"
asked "tabs that were off stay off" "greek=0"
asked "a password with quotes" "save 'it'\\''s \$x'"
asked "bring one back with a password" "load '/data/media/0/Download/NextBoard backup 2026-12-28 18.30.locked' 0 'wrong'"
asked "bring one back with the settings" "load '/data/media/0/Download/NextBoard backup 2026-12-22 01.10.zip' 1"
asked "an AI by its address, a name and wishes with quotes and lines" "ai 'new' 'https://ai.example.com/v1' 'm 1' 'it'\\''s\\\\n\\nme' 'it'\\''s mine' 'sk 2'"
asked "one more with a tap, the wishes of the one in use" "ai 'new' 'https://generativelanguage.googleapis.com/v1beta/openai' 'gemini-flash-latest' 'keep my style\\nno formal words' 'Gemini' 'sk 3'"
asked "another model, the key stays" "ai '2' 'https://api.groq.com/openai/v1' 'm 2' 'keep my style\\nno formal words' 'Groq'"
asked "a known one moved: its new path, the key stays" "ai '2' 'https://api.groq.com/openai/v2' 'openai/gpt-oss-120b' 'keep my style\\nno formal words' 'Groq'"
[ $(grep -c "root:.* ai '" $O/asked.txt) = 4 ] && echo "good no key goes to a plain or another address" || { echo "BAD  asked for more"; grep "root:.* ai '" $O/asked.txt; }
grep -qE "root: *use 10$" $O/asked.txt && echo "good the other one is used" || echo "BAD  the other one is used"
[ "$(grep -E "root: *drop " $O/asked.txt | tr -s ' ')" = "root: drop 10" ] && echo "good only the second tap in a row removes" || { echo "BAD  only the second tap in a row removes"; grep "drop" $O/asked.txt; }
asked "what came of it is in view, below the card" "seen ai true"
asked "a link, from the sign on top" "open 'https://t.me/NextBoard_Module'"
asked "the report's name is in view, below the button" "seen report true"
grep -qE "root: *report$" $O/asked.txt && echo "good a report" || echo "BAD  a report"
grep -qE "Uncaught|SyntaxError" $O/asked.txt && { echo "BAD  the page has errors"; grep -E "Uncaught|SyntaxError" $O/asked.txt; }; exit 0
