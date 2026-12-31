"""The logo and the banner: brand/*.svg, and as pictures in art. The feature pictures of the front page, art/show, from real pages of the keyboard.
Needs rsvg-convert, ImageMagick, the Python package qrcode and the font Geist (github.com/vercel/geist-font): draw.py <folder with the font> [<folder with the pages>]
The pages: test/stand.sh <folder> demo, and hello.png from test/steps/hello.sh by brand/theme.py.

The mark is keys on a grid: small key 4u, gap 1u, the next key two small ones and their gap wide (9u), corners 1u and 1.8u. u is 22 in the 512 logo.
Colors: ink #15181B, keys #ECEEEC, next key #4FD8A8, on light backgrounds the same mark on its ink tile."""
import base64, os, subprocess, sys, tempfile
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

# The feature pictures. Three grounds and no more: the ink and the key of the banner, and its green so light that a whole picture of it does not shout. Two of each, no two alike side by side.
# 1200 wide for a place of 400, so that the words of a page are as large in the readme as on the phone
LIGHT, MINT, PANEL = '#E4E8E5', '#A9E8CF', '#1C2125'
W, H, SIDE = 1200, 1000, 72


def cut(name, x, y, w, h):
    """A piece of a page, counted from the keyboard's upper left corner in the points of a screen 1080 wide. The pages are drawn twice as large."""
    size, up = (1, 0) if name == 'hello' else (2, 1100)
    p = subprocess.run(['magick', f'{pages}/{name}.png', '-crop', f'{w * size}x{h * size}+{x * size}+{(up + y) * size}', '+repage', 'png:-'], capture_output=True, check=True).stdout
    return f'href="data:image/png;base64,{base64.b64encode(p).decode()}"'


def words(x, y, s, size, fill, more=''):
    return f'<text x="{x:g}" y="{y:g}" font-size="{size}" fill="{fill}" xml:space="preserve" {more}>{s.replace("&", "&amp;").replace("<", "&lt;")}</text>'


def page(name, y, part=(0, 0, 1080, 900)):
    """A real page as wide as the words above it. It runs out of the picture below."""
    w = W - 2 * SIDE; box = f'x="{SIDE}" y="{y}" width="{w}" height="{H}"'
    return (f'<clipPath id="page"><rect {box} rx="44"/></clipPath><rect {box} rx="44" fill="{PANEL}"/><image clip-path="url(#page)" x="{SIDE}" y="{y}" width="{w}" height="{w / part[2] * part[3]:g}" {cut(name, *part)}/>'
            f'<rect {box} rx="44" fill="none" stroke="#FFFFFF" stroke-opacity="0.09" stroke-width="2"/>')


def bubble(right, y, w, s, ground, fill):
    x = W - SIDE - w if right else SIDE
    return f'<rect x="{x}" y="{y}" width="{w}" height="92" rx="46" fill="{ground}"/>' + words(x + w / 2, y + 60, s, 42, fill, 'text-anchor="middle"')


def code(x, y, size, text):
    q = qrcode.QRCode(border=0); q.add_data(text); q.make(); m = q.get_matrix(); d = size / len(m)
    return ''.join(f'<rect x="{x + c * d:.2f}" y="{y + r * d:.2f}" width="{d + 0.3:.2f}" height="{d + 0.3:.2f}"/>' for r, row in enumerate(m) for c, on in enumerate(row) if on)


def show(ground, lines, body):
    dark = ground == INK
    said = ''.join(words(SIDE, 142 + i * 84, s, 74, KEY if dark else INK, 'font-weight="500" letter-spacing="-2"') for i, s in enumerate(lines))
    # on GitHub's dark page the ink needs an edge
    edge = f'<rect x="1" y="1" width="{W - 2}" height="{H - 2}" rx="55" fill="none" stroke="#FFFFFF" stroke-opacity="0.1" stroke-width="2"/>' if dark else ''
    return svg(W, H, f'<clipPath id="all"><rect width="{W}" height="{H}" rx="56"/></clipPath><g clip-path="url(#all)" font-family="Geist"><rect width="{W}" height="{H}" fill="{ground}"/>{said}{body}</g>{edge}')


def themes():
    """The first page once, each column of it in another theme."""
    ends, k = (0, 222, 433, 645, 856, 1080), 2460 / 1080
    columns = ''.join(f'<image x="{a * k:g}" y="0" width="{(b - a) * k + 1:g}" height="{306 * k:g}" {cut(name, a, 268, b - a, 306)}/>'
                      for name, a, b in zip(('first', 'theme-care', 'theme-holiday', 'theme-lily', 'theme-rainbow'), ends, ends[1:]))
    return svg(2460, round(306 * k), f'<clipPath id="all"><rect width="2460" height="{round(306 * k)}" rx="56"/></clipPath><g clip-path="url(#all)">{columns}</g>')


# in the readme the banner stands with them, so it has their round corners there
top = banner.replace('viewBox="0 0 1024 500">', 'viewBox="0 0 1024 500"><clipPath id="all"><rect width="1024" height="500" rx="23"/></clipPath><g clip-path="url(#all)">').replace(
    '</svg>', '</g><rect x="0.5" y="0.5" width="1023" height="499" rx="22.5" fill="none" stroke="#FFFFFF" stroke-opacity="0.1"/></svg>')
pages = sys.argv[2] if len(sys.argv) > 2 else None
shows = {} if not pages else {
    'clipboard': show(INK, ['What you copy', 'stays'], page('clipboard', 330)),
    'keys': show(MINT, ['Ctrl, Esc, Tab', 'and F1 to F12'], page('keys', 330)),
    'fix': show(LIGHT, ['Mistakes, fixed', 'in one tap'], bubble(False, 296, 616, 'i has two ticket for tonite', '#D0D6D2', '#4C555B') + bubble(True, 408, 680, 'I have two tickets for tonight.', INK, KEY) + page('fix', 548, (0, 418, 1080, 482))),
    'scan': show(INK, ['Scan the code on', 'your own screen'], f'<rect x="{W - SIDE - 196}" y="72" width="196" height="196" rx="30" fill="{KEY}"/><g fill="{INK}">' + code(W - SIDE - 172, 96, 148, 'https://example.com/menu?table=12') + '</g>' + page('scan', 330)),
    'fonts': show(MINT, ['58 fonts', 'everyone can see'], page('hello', 330)),
    'symbols': show(LIGHT, ['Every symbol', 'your phone can draw'], page('egypt', 330)),
    'themes': themes(),
}

for name, text in (('logo', logo), ('banner', banner)):
    with open(f'{here}/{name}.svg', 'w') as f: f.write(text)
os.makedirs(f'{art}/show', exist_ok=True)
with tempfile.TemporaryDirectory() as t:
    with open(f'{t}/fonts.conf', 'w') as f: f.write(f'<fontconfig><dir>{fonts}</dir><dir>/system/fonts</dir><cachedir>{t}</cachedir></fontconfig>')
    # the readme has the banner larger than the module does
    for name, zoom, text in (('logo', 1, logo), ('banner', 1, banner), ('show/banner', 2, top), *((f'show/{k}', 1, v) for k, v in shows.items())):
        subprocess.run(['rsvg-convert', '--unlimited', '-z', str(zoom), '-o', f'{art}/{name}.png'], input=text.encode(), check=True, env={**os.environ, 'FONTCONFIG_FILE': f'{t}/fonts.conf'})
