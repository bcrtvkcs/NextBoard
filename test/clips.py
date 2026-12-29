"""As root. Test clips straight in Gboard's clip list, so that the phone's clipboard stays as it is: put [name ...] | look | gone"""
import random, sqlite3, sys

db = sqlite3.connect('/data/data/com.google.android.inputmethod.latin/databases/nextboard.db', timeout=10)
FAR = 4_000_000_000_000
r = random.Random(1)
odd = ''.join(r.choice(['\u202e', '\u202c', '\u200f', '\u0301', '\u0489', '\U0001F468', '\u200d', '\U0001F469', '\ufe0f', '\n', ' ', 'A', 'ی', '\u200c', '\u2028', '\ufdfd']) for _ in range(300_000))
CLIPS = {
    'plain': 'one two three',
    'big': 'Hello from a chat, line after line سلام\n' * 35_000,
    'marks': 'z' + '\u0301\u0489\u0336' * 100_000,
    'odd': odd,
    'lines': 'first line\n' + ''.join('second line has some words, this is number %d\n' % i for i in range(8)),
}
n = lambda s: len(s.encode('utf-16-le')) // 2
if sys.argv[1] == 'put':
    for i, (k, s) in enumerate(CLIPS.items()):
        if sys.argv[2:] and k not in sys.argv[2:]: continue
        s = 'NBTEST ' + k + ' ' + s
        db.execute('INSERT INTO clips(text, hash, size, time, pin) VALUES(?,?,?,?,1)', (s, -1, n(s), FAR - i))
elif sys.argv[1] == 'look':
    for k, s in CLIPS.items():
        now = db.execute("SELECT text, size, head FROM clips WHERE time=?", (FAR - list(CLIPS).index(k),)).fetchone()
        s = 'NBTEST ' + k + ' ' + s
        t = now[0]
        a = 0
        while a < min(len(s), len(t)) and s[a] == t[a]: a += 1
        b = 0
        while b < min(len(s), len(t)) - a and s[-1 - b] == t[-1 - b]: b += 1
        print(k, 'size', now[1], 'of', n(s), '| changed at', a, 'from', repr(s[a:len(s) - b][:20]), 'to', repr(t[a:len(t) - b][:40]), '| card', len(now[2]))
else:
    print('gone:', db.execute('DELETE FROM clips WHERE time>? AND time<=?', (FAR - 10, FAR)).rowcount)
db.commit()
