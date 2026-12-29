"""The logo and the banner: brand/*.svg, and as pictures in art. The feature pictures of the front page, art/show, from art/screens.
Needs rsvg-convert, the Python package qrcode and the font Geist (github.com/vercel/geist-font): draw.py <folder with the font>

The mark is keys on a grid: small key 4u, gap 1u, the next key two small ones and their gap wide (9u), corners 1u and 1.8u. u is 22 in the 512 logo.
Colors: ink #15181B, keys #ECEEEC, next key #4FD8A8, on light backgrounds the same mark on its ink tile."""
import base64, os, struct, subprocess, sys, tempfile
import qrcode

here = os.path.dirname(os.path.abspath(__file__)); art = os.path.join(here, '..', 'art')
fonts = os.path.abspath(sys.argv[1])
INK, KEY, NEXT = '#15181B', '#ECEEEC', '#4FD8A8'


def key(x, y, u, fill, size=4):
    return f'<rect x="{x:g}" y="{y:g}" width="{size * u:g}" height="{size * u:g}" rx="{u if size == 4 else 1.8 * u:g}" fill="{fill}"/>'


def mark(x, y, u):
    p = 5 * u
    small = ''.join(key(x + c * p, y + r * p, u, KEY) for c, r in ((0, 0), (1, 0), (2, 0), (0, 1), (0, 2)))
    cx, cy, w, h = x + p + 4.5 * u, y + p + 4.5 * u, 1.18 * u, 2.27 * u
    return (small + key(x + p, y + p, u, NEXT, 9)
            + f'<path d="M{cx - w:g} {cy - h:g}L{cx + w:g} {cy:g}L{cx - w:g} {cy + h:g}" fill="none" stroke="{INK}" stroke-width="{1.36 * u:g}" stroke-linecap="round" stroke-linejoin="round"/>')


def svg(w, h, body):
    return f'<svg xmlns="http://www.w3.org/2000/svg" width="{w}" height="{h}" viewBox="0 0 {w} {h}">{body}</svg>\n'


# 14u wide, in the middle of 512
logo = svg(512, 512, f'<rect width="512" height="512" rx="112" fill="{INK}"/>' + mark(102, 102, 22))

u, left, top = 13, 566, -20  # the banner's keyboard, 65 from key to key
rows = ['Esc F1 F2 ⌘ ← ↑ → ↓', 'Tab Ω π ≠ ∞ √ ± ÷', '# Ctrl . . . € ✓ ★', '{ } . . . « » ✂', '@ & . . . ❝ ❞ §',
        '≈ Alt ♪ ☾ ۞ ☼ ✎ ⌫', '1 2 3 4 5 6 7 8', 'End ½ ° ¿ ♫ ➜ ◆ ✿']
back = ''
for r, row in enumerate(rows):
    for c, s in enumerate(row.split()):
        if s == '.': continue
        x, y = left + c * 5 * u, top + r * 5 * u
        back += key(x, y, u, '#1E2327') + (f'<text x="{x + 2 * u:g}" y="{y + 2 * u:g}" dy="0.35em" text-anchor="middle" font-size="{15 if len(s) > 1 else 21}" fill="#566069">'
                                           + s.replace('&', '&amp;') + '</text>')
banner = svg(1024, 500, f'<rect width="1024" height="500" fill="{INK}"/><g font-family="Geist">' + back + mark(left + 10 * u, top + 10 * u, u)
             + f'<text x="72" y="236" font-size="84" font-weight="500" letter-spacing="-3" fill="{KEY}">NextBoard</text>'
             + f'<text x="76" y="286" font-size="27" fill="{KEY}">More keyboard for your Gboard</text>'
             + '<text x="76" y="342" font-size="20" fill="#8D969E">Zygisk module</text></g>')

MINT, LIGHT = NEXT, '#E4E8E5'
W, H, PX, PW = 1600, 900, 838, 682  # the picture, and where the phone stands in it
SX, SW, SB = PX + 16, PW - 32, 856  # its screen: from the left, how wide, the lower end


def words(x, y, s, size=30, fill=KEY, more=''):
    s = s.replace('&', '&amp;').replace('<', '&lt;')
    return f'<text x="{x:g}" y="{y:g}" font-size="{size}" fill="{fill}" xml:space="preserve" {more}>{s}</text>'


def bubble(y, w, lines, mine, size=30):
    x, h = SX + SW - 28 - w if mine else SX + 28, 28 + 40 * len(lines)
    return f'<rect x="{x}" y="{y:g}" width="{w}" height="{h}" rx="34" fill="{"#2C6B55" if mine else "#262B30"}"/>' + ''.join(
        words(x + w / 2, y + 34 + 40 * i + size * 0.35, s, size, more='text-anchor="middle"') for i, s in enumerate(lines))


def terminal(y, *lines):
    return '<g font-family="Geist Mono">' + ''.join(words(SX + 28, y + i * 44, s, 26, c) for i, (s, c) in enumerate(lines)) + '</g>'


def picture(path, x, y, w, h):
    return f'<image x="{x:g}" y="{y:g}" width="{w:g}" height="{h:g}" href="data:image/png;base64,{base64.b64encode(open(path, "rb").read()).decode()}"/>'


def code(x, y, size, text):
    q = qrcode.QRCode(border=0); q.add_data(text); q.make(); m = q.get_matrix(); d = size / len(m)
    return ''.join(f'<rect x="{x + c * d:.2f}" y="{y + r * d:.2f}" width="{d + 0.3:.2f}" height="{d + 0.3:.2f}"/>' for r, row in enumerate(m) for c, on in enumerate(row) if on)


def show(ground, lines, screen, app):
    """What is said on the left, on the right a phone with the real picture art/screens/<screen> as its keyboard, and above it the app: a function of the keyboard's upper end."""
    path = f'{art}/screens/{screen}.png'
    w, h = struct.unpack('>II', open(path, 'rb').read(24)[16:])
    kh = SW * h / w; ky = SB - 26 - kh
    said = ''.join(words(88, H / 2 - (len(lines) - 1) * 50 + 32 + i * 100, s, 92, KEY if ground == INK else INK, 'font-weight="500" letter-spacing="-3"') for i, s in enumerate(lines))
    return svg(W, H, f'<defs><clipPath id="all"><rect width="{W}" height="{H}" rx="40"/></clipPath><clipPath id="in"><path d="M{SX} -10H{SX + SW}V{SB - 52}a52 52 0 0 1 -52 52H{SX + 52}a52 52 0 0 1 -52 -52Z"/></clipPath></defs>'
               f'<g clip-path="url(#all)" font-family="Geist"><rect width="{W}" height="{H}" fill="{ground}"/>{said}'
               f'<rect x="{PX}" y="-80" width="{PW}" height="{SB + 96}" rx="68" fill="{"#30363C" if ground == INK else INK}"/>'
               f'<g clip-path="url(#in)"><rect x="{SX}" y="-10" width="{SW}" height="{SB + 10}" fill="#0F1113"/>{app(ky)}<rect x="{SX}" y="{ky:g}" width="{SW}" height="{kh + 40:g}" fill="#1D1C14"/>'
               f'{picture(path, SX, ky, SW, kh)}<rect x="{SX + SW / 2 - 70}" y="{SB - 16}" width="140" height="5" rx="2.5" fill="#8D8C80"/></g></g>')


GREY, GREEN = '#8D969E', NEXT
shows = {
    'clipboard': show(MINT, ['Nothing you', 'copy gets lost'], 'clipboard', lambda y: bubble(y - 238, 250, ['When, where?'], False) + bubble(y - 146, 420, ['Meet at 18:30 by the blue', 'door, bring the tickets'], True)),
    'scan': show(LIGHT, ['Scan the code', 'on your own', 'screen'], 'scan', lambda y: f'<rect x="{SX}" y="-10" width="{SW}" height="{y + 10:g}" fill="#FFFFFF"/>' + code(SX + 40, y - 250, 210, 'https://example.com/menu?table=12')
                 + words(SX + 290, y - 196, 'Table 12 is ready', 36, INK, 'font-weight="500"') + words(SX + 290, y - 146, 'Point your phone at', 28, '#5D666E') + words(SX + 290, y - 108, 'the code for the menu', 28, '#5D666E')),
    'keys': show(INK, ['Ctrl, Esc, Tab', 'and F keys', 'in your Gboard'], 'keys', lambda y: terminal(y - 206, ('~ $ ping example.com', KEY), ('64 bytes: icmp_seq=1 time=21 ms', GREY), ('64 bytes: icmp_seq=2 time=19 ms', GREY), ('^C', GREEN), ('~ $ █', KEY))),
    'termux': show(MINT, ['Gboard finishes', 'your words', 'in Termux'], 'termux', lambda y: terminal(y - 206, ('~ $ pkg install python', KEY), ('Setting up python ...', GREY), ('~ $ python hello.py', KEY), ('Hello there', GREY), ('~ $ echo hel█', KEY))),
    'fonts': show(LIGHT, ['58 fonts that', 'everyone', 'can see'], 'fonts', lambda y: bubble(y - 190, 190, ['𝓗𝓮𝓵𝓵𝓸'], True, 42) + bubble(y - 98, 336, ['How did you do that?'], False)),
    'symbols': show(INK, ['Every symbol', 'your phone', 'can draw'], 'egypt', lambda y: words(SX + SW / 2, y - 150, '{ }  ≠  Ω  →  ✓', 56, KEY, 'text-anchor="middle"') + words(SX + SW / 2, y - 62, '♡  ♫  ツ  ½  𓃠', 56, GREEN, 'text-anchor="middle"')),
    'look': show(MINT, ['Your own font', 'on every key'], 'letters', lambda y: bubble(y - 190, 336, ['Is that still Gboard?'], False) + bubble(y - 98, 190, ['Yes, mine'], True)),
    'calculator': show(LIGHT, ['Sums, right', 'where you type'], 'calculator', lambda y: bubble(y - 190, 456, ['12 of us, 8 each. How much?'], False) + bubble(y - 98, 190, ['12×8=96'], True)),
}

for name, text in (('logo', logo), ('banner', banner)):
    with open(f'{here}/{name}.svg', 'w') as f: f.write(text)
os.makedirs(f'{art}/show', exist_ok=True)
with tempfile.TemporaryDirectory() as t:
    with open(f'{t}/fonts.conf', 'w') as f: f.write(f'<fontconfig><dir>{fonts}</dir><dir>/system/fonts</dir><cachedir>{t}</cachedir></fontconfig>')
    for name, text in {'logo': logo, 'banner': banner, **{f'show/{k}': v for k, v in shows.items()}}.items():
        subprocess.run(['rsvg-convert', '--unlimited', '-o', f'{art}/{name}.png'], input=text.encode(), check=True, env={**os.environ, 'FONTCONFIG_FILE': f'{t}/fonts.conf'})
