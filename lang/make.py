"""The languages for the panel and the settings page: make.py <Words.java> <words.js>. A file for each, "English | the text", the English as it stands beside the Persian in the source. Stops when one is missing or no longer used.
"make.py new" lists all of them, to start a language with."""
import glob, json, os, re, sys

here = os.path.dirname(os.path.abspath(__file__)); top = os.path.dirname(here)
def read(p): return open(os.path.join(top, p), encoding='utf-8').read()
def pairs(s, q):
    one = q + r'((?:[^' + q + r'\\\n]|\\.)*)' + q
    return [m[1].replace('\\' + q, q) for m in re.finditer(one + r'\s*,\s*' + one, s) if re.search('[\u0600-\u06ff]', m[2])]
panel = [w for p in sorted(glob.glob(os.path.join(top, 'java/dev/nextboard/*.java'))) for w in pairs(read(p), '"')]
page = pairs(read('module/webroot/index.html'), "'")
groups = [l.split('|')[-2].strip() for l in read('symbols/groups.txt').split('\n') if l.count(' | ') == 3 and not l.startswith('# ')]
panel, page = (list(dict.fromkeys(l + groups)) for l in (panel, page))
every = list(dict.fromkeys(panel + page))
if sys.argv[1] == 'new': print('\n'.join(every)); sys.exit()

words, bad = {}, []
for p in sorted(glob.glob(os.path.join(here, '*.txt'))):
    code = os.path.basename(p)[:-4]
    own = words[code] = {}
    for l in open(p, encoding='utf-8'):
        if not l.strip() or l.startswith('#'): continue
        en, _, to = (x.strip() for x in l.partition(' | '))
        if en in own: bad.append(f'{code}: twice: {en}')
        own[en] = to
        if not to or sorted(re.findall(r'%\w', en)) != sorted(re.findall(r'%\w', to)): bad.append(f'{code}: {l.strip()}')
    bad += [f'{code}: missing: {w}' for w in every if w not in own] + [f'{code}: not used: {w}' for w in own if w not in every]
if bad: sys.exit('\n'.join(bad))

def j(s): return json.dumps(s)
with open(sys.argv[1], 'w') as f:
    f.write('package dev.nextboard;\n\nimport java.util.HashMap;\nimport java.util.Map;\n\n/** Made by lang/make.py from lang/. */\nfinal class Words {\n    private static final String EN = ' + j('\n'.join(panel)) + ';\n')
    f.write('    private static String of(String l) {\n        switch (l) {\n')
    for code, own in words.items(): f.write('            %scase %s: return %s;\n' % ('case "in": ' if code == 'id' else '', j(code), j('\n'.join(own[w] for w in panel))))
    f.write('''            default: return EN;
        }
    }
    private static volatile Words now;
    private final String language;
    private final Map<String, String> all = new HashMap<>();
    private Words(String l) { language = l; String[] en = EN.split("\\n"), to = of(l).split("\\n"); for (int i = 0; i < en.length; i++) all.put(en[i], to[i]); }
    static String in(String l, String en) { Words w = now; if (w == null || !w.language.equals(l)) now = w = new Words(l); return w.all.getOrDefault(en, en); }
}
''')
with open(sys.argv[2], 'w') as f:
    f.write('// Made by lang/make.py\nconst WORDS = ' + json.dumps({c: {w: own[w] for w in page} for c, own in words.items()}, ensure_ascii=False, separators=(',', ':')) + ';\n')
print(f'{len(words)} languages, {len(every)} texts')
