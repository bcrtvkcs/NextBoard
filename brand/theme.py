"""A picture of Gboard in one downloaded theme, in the colors of another one: theme.py <in.png> <out.png> <theme>
These themes of Gboard differ only in the background, which flows from top to bottom, in the enter key and in the cursor. All the rest is see-through white and black on it.
So for each point it is worked out how much white and black lies on the background, and the same goes on the new one. Emoji stay as they are."""
import subprocess, sys

FLOW = {  # the lower half of each background, where the keyboard is, and the enter key
    'lily': (['#ADDD9F', '#B2DEA1', '#BBDEA8', '#C5DEAF', '#CFDDB7', '#DAD3C5', '#E5C7D2'], '#6B9E81'),
    'care': (['#FEB1B1', '#FDB6B8', '#F3BDC4', '#E7C3D1', '#DCC9DD', '#D0D0EB', '#C5D6F7'], '#EA6671'),
    'holiday': (['#FDBE92', '#FEC499', '#FEC69B', '#FFCDA0', '#FFD5A7', '#FFDEAD', '#FFE6B4'], '#F56C4A'),
    'rainbow': (['#FFE1D5', '#FDE3D8', '#F3E4DE', '#E7E5E3', '#DDE6E9', '#CCE7F2', '#BBE9FB'], '#249DD6'),
    'pink': (['#F6BFD2', '#F6C2D4', '#F6BBCF', '#F5B1C8', '#F5A8C2', '#F59DBB', '#F494B4'], '#E15383'),
}


CURSOR = (0x3C, 0x6A, 0x1D)  # in lily


def rgb(s): return [int(s[i:i + 2], 16) for i in (1, 3, 5)]


def solve(c, back, one, two):
    """How much of [one] and of [two] lies on the background, and how far that is from the color."""
    a, b, d = [one[i] - back[i] for i in range(3)], [two[i] - back[i] for i in range(3)], [c[i] - back[i] for i in range(3)]
    aa, bb, ab = sum(x * x for x in a), sum(x * x for x in b), sum(x * y for x, y in zip(a, b))
    ad, bd = sum(x * y for x, y in zip(a, d)), sum(x * y for x, y in zip(b, d))
    det = aa * bb - ab * ab
    u, v = ((ad * bb - bd * ab) / det, (bd * aa - ad * ab) / det) if det > 1 else (0, 0)
    u, v = min(1, max(0, u)), min(1, max(0, v))
    if u + v > 1: u, v = u / (u + v), v / (u + v)
    return u, v, max(abs(d[i] - u * a[i] - v * b[i]) for i in range(3))


def main(src, out, theme, was='lily'):
    w, h = map(int, subprocess.run(['magick', 'identify', '-format', '%w %h', src], capture_output=True, check=True).stdout.split())
    px = subprocess.run(['magick', src, '-depth', '8', 'rgb:-'], capture_output=True, check=True).stdout
    stops, enter = [rgb(s) for s in FLOW[theme][0]], rgb(FLOW[theme][1])
    old, white, black, new = rgb(FLOW[was][1]), (255, 255, 255), (0, 0, 0), bytearray(len(px))
    for y in range(h):
        row = px[y * w * 3:(y + 1) * w * 3]
        back = row[6:9]  # the left edge has no key on it
        t = y / (h - 1) * (len(stops) - 1); i = min(int(t), len(stops) - 2); t -= i
        to = [stops[i][k] + (stops[i + 1][k] - stops[i][k]) * t for k in range(3)]
        seen = {}
        for x in range(w):
            c = row[x * 3:x * 3 + 3]
            n = seen.get(c)
            if n is None:
                u, v, far = solve(c, back, white, black)
                ends = white, black
                if far > 9:
                    for before, now in ((old, enter), (CURSOR, [k * 0.7 for k in enter])):
                        p, q, off = solve(c, back, white, before)
                        if off < far: u, v, far, ends = p, q, off, (white, now)
                n = seen[c] = c if far > 14 else bytes(round(min(255, max(0, to[k] + u * (ends[0][k] - to[k]) + v * (ends[1][k] - to[k])))) for k in range(3))
            new[(y * w + x) * 3:(y * w + x) * 3 + 3] = n
    subprocess.run(['magick', '-size', f'{w}x{h}', '-depth', '8', 'rgb:-', out], input=bytes(new), check=True)


if __name__ == '__main__':
    u, v, far = solve((225, 170, 159), (200, 100, 80), (255, 255, 255), (0, 0, 0))  # self-check: nearly half white, no black
    assert abs(u - 0.45) < 0.02 and v < 0.02 and far < 3, (u, v, far)
    main(*sys.argv[1:])
