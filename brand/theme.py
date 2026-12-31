"""A picture of the real Gboard, taken with one of its light themes, in the dark colors of the banner: theme.py <in.png> <out.png> <first line> <height>
That theme is a background that flows from top to bottom, an enter key of its own color, and see-through white and black for all the rest. So for each point it is worked out how much
white and black lies on the background: white is a key and gets a key's color, black is a letter and becomes light. Emoji stay as they are."""
import subprocess, sys

BACK, KEY, HIGH, TEXT, NEXT, INK = (0x1C, 0x21, 0x25), (0x2B, 0x31, 0x37), (0x3A, 0x42, 0x49), (0xEC, 0xEE, 0xEC), (0x4F, 0xD8, 0xA8), (0x15, 0x18, 0x1B)
WHITE, BLACK, ENTER, CURSOR = (255, 255, 255), (0, 0, 0), (0x6B, 0x9E, 0x81), (0x3C, 0x6A, 0x1D)  # in the theme it comes from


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


def mix(a, b, t): return [a[i] + (b[i] - a[i]) * min(1, max(0, t)) for i in range(3)]


def dark(c, back):
    u, v, far = solve(c, back, WHITE, BLACK)
    if far > 9:
        for before in (ENTER, CURSOR):
            p, q, off = solve(c, back, WHITE, before)
            if off < min(far, 14): return mix(mix(BACK, NEXT, q / max(1e-6, 1 - p)), INK, p)  # the arrow on the enter key is dark now
        if far > 14: return c
    # a key is a quarter to a third white, more of it is a line or an edge. The background is dithered, so the first few percent are nothing
    return mix(mix(mix(BACK, KEY, (u - 0.06) / 0.14), HIGH, (u - 0.4) / 0.4), TEXT, (v - 0.04) / 0.82)


def main(src, out, top, height):
    w = int(subprocess.run(['magick', 'identify', '-format', '%w', src], capture_output=True, check=True).stdout)
    px = subprocess.run(['magick', src, '-crop', f'{w}x{height}+0+{top}', '+repage', '-depth', '8', 'rgb:-'], capture_output=True, check=True).stdout
    new = bytearray(len(px))
    for y in range(int(height)):
        row, seen = px[y * w * 3:(y + 1) * w * 3], {}
        back = row[6:9]  # the left edge has no key on it
        for x in range(w):
            c = row[x * 3:x * 3 + 3]
            if c not in seen: seen[c] = bytes(round(min(255, max(0, k))) for k in dark(c, back))
            new[(y * w + x) * 3:(y * w + x) * 3 + 3] = seen[c]
    subprocess.run(['magick', '-size', f'{w}x{height}', '-depth', '8', 'rgb:-', out], input=bytes(new), check=True)


if __name__ == '__main__':
    u, v, far = solve((225, 170, 159), (200, 100, 80), WHITE, BLACK)  # self-check: nearly half white, no black
    assert abs(u - 0.45) < 0.02 and v < 0.02 and far < 3, (u, v, far)
    main(*sys.argv[1:])
