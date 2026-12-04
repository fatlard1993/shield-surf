#!/usr/bin/env python3
"""Generate Shield Surf's mod menu icon: Steve crouched on a shield, riding it
down a grassy hillside like a surfboard, a spray of grass and dirt kicked up
off its tail.

The shield is vanilla's plain shield face (its wooden planks and iron rim, cut
from the entity texture), turned on its side and run down the slope so its
face shows. The rider is built from the default Steve skin: front of head,
body and legs, arms out for balance, knees bent in a wide surfer's stance with
the downhill leg reaching further. The hill is grass block side over dirt, cut
in steps on the same slope. Everything sits on one 64 pixel grid drawn at x2.

Pure stdlib PNG reader and writer (zlib + struct) so it runs without Pillow,
the same script generated art approach as the rest of the suite. Deterministic:
re-running produces identical bytes. Source pixels are read straight out of the
vanilla Minecraft jar and scaled nearest neighbour, never smoothed.

Usage: python3 generate_icon.py [path/to/minecraft.jar]
"""


import glob
import os
import struct
import sys
import zipfile
import zlib

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "src/main/resources/assets/shield-surf/icon.png")

CLEAR = (0, 0, 0, 0)
_JAR = None


def minecraft_version():
    """The version this mod targets, so the icon is cut from the same jar the
    mod is built against rather than whatever happens to be cached."""
    path = os.path.join(HERE, "gradle.properties")
    if not os.path.exists(path):
        return None
    for line in open(path):
        key, sep, value = line.partition("=")
        if sep and key.strip() == "minecraft_version":
            return value.strip()
    return None


def find_jar():
    """Loom caches the remapped Minecraft jars after a build; that is where the
    vanilla art comes from. Override with an argument or $MINECRAFT_JAR."""
    global _JAR
    if _JAR:
        return _JAR
    if len(sys.argv) > 1:
        _JAR = sys.argv[1]
        return _JAR
    if os.environ.get("MINECRAFT_JAR"):
        _JAR = os.environ["MINECRAFT_JAR"]
        return _JAR
    cache = os.path.expanduser("~/.gradle/caches/fabric-loom")
    names = ("minecraft-merged.jar", "minecraft-client.jar")
    found = []
    version = minecraft_version()
    if version:
        for name in names:
            found += glob.glob(os.path.join(cache, version, name))
    if not found:
        for name in names:
            found += glob.glob(os.path.join(cache, "*", name))
    if not found:
        sys.exit("no cached Minecraft jar found: build the mod once, "
                 "or pass a jar path as the first argument")
    _JAR = max(found, key=os.path.getmtime)
    return _JAR


def vanilla(name):
    """Read assets/minecraft/textures/<name> out of the vanilla jar."""
    with zipfile.ZipFile(find_jar()) as jar:
        return decode_png(jar.read("assets/minecraft/textures/" + name))


def decode_png(data):
    """Minimal PNG reader: no interlacing, every colour type and bit depth
    vanilla actually ships. Returns rows of RGBA tuples."""
    pos = 8
    idat = b""
    width = height = depth = ctype = None
    palette = trns = None
    while pos < len(data):
        (length,) = struct.unpack(">I", data[pos:pos + 4])
        tag = data[pos + 4:pos + 8]
        body = data[pos + 8:pos + 8 + length]
        pos += 12 + length
        if tag == b"IHDR":
            width, height, depth, ctype, _, _, interlace = struct.unpack(">IIBBBBB", body)
            assert interlace == 0, "interlaced PNG not supported"
        elif tag == b"PLTE":
            palette = body
        elif tag == b"tRNS":
            trns = body
        elif tag == b"IDAT":
            idat += body
        elif tag == b"IEND":
            break

    channels = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[ctype]
    stride = (width * channels * depth + 7) // 8
    step = max(1, (channels * depth) // 8)
    raw = zlib.decompress(idat)
    out = bytearray(stride * height)
    prev = bytearray(stride)
    p = 0
    for y in range(height):
        filt = raw[p]
        p += 1
        line = bytearray(raw[p:p + stride])
        p += stride
        if filt == 1:
            for i in range(step, stride):
                line[i] = (line[i] + line[i - step]) & 0xFF
        elif filt == 2:
            for i in range(stride):
                line[i] = (line[i] + prev[i]) & 0xFF
        elif filt == 3:
            for i in range(stride):
                a = line[i - step] if i >= step else 0
                line[i] = (line[i] + ((a + prev[i]) >> 1)) & 0xFF
        elif filt == 4:
            for i in range(stride):
                a = line[i - step] if i >= step else 0
                b = prev[i]
                c = prev[i - step] if i >= step else 0
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                pr = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                line[i] = (line[i] + pr) & 0xFF
        out[y * stride:(y + 1) * stride] = line
        prev = line

    pixels = []
    if depth < 8:
        per = 8 // depth
        mask = (1 << depth) - 1
        for y in range(height):
            base = y * stride
            row = []
            for x in range(width):
                i = x * channels
                value = (out[base + i // per] >> (8 - depth * (i % per + 1))) & mask
                if ctype == 3:
                    r, g, b = palette[value * 3:value * 3 + 3]
                    a = trns[value] if trns and value < len(trns) else 255
                    row.append((r, g, b, a))
                else:
                    v = value * 255 // mask
                    row.append((v, v, v, 255))
            pixels.append(row)
        return pixels

    for y in range(height):
        base = y * stride
        row = []
        for x in range(width):
            i = base + x * channels
            if ctype == 6:
                row.append(tuple(out[i:i + 4]))
            elif ctype == 2:
                row.append((out[i], out[i + 1], out[i + 2], 255))
            elif ctype == 4:
                row.append((out[i], out[i], out[i], out[i + 1]))
            elif ctype == 0:
                row.append((out[i], out[i], out[i], 255))
            else:
                r, g, b = palette[out[i] * 3:out[i] * 3 + 3]
                a = trns[out[i]] if trns and out[i] < len(trns) else 255
                row.append((r, g, b, a))
        pixels.append(row)
    return pixels


def write_png(path, pixels):
    """pixels: rows of RGBA tuples."""
    height = len(pixels)
    width = len(pixels[0])
    raw = b"".join(b"\x00" + b"".join(bytes(px) for px in row) for row in pixels)

    def chunk(tag, body):
        c = tag + body
        return struct.pack(">I", len(body)) + c + struct.pack(">I", zlib.crc32(c))

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    png = (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr)
           + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(png)
    print("wrote %s (%dx%d)" % (path, width, height))


def scale(pixels, n):
    """Nearest neighbour only: these are pixel textures, never smooth them."""
    return [[px for px in row for _ in range(n)] for row in pixels for _ in range(n)]


def paste(canvas, sprite, left, top):
    """Lay a sprite on the canvas, its transparent pixels left out."""
    for y, row in enumerate(sprite):
        for x, px in enumerate(row):
            if px[3] > 0 and 0 <= top + y < len(canvas) and 0 <= left + x < len(canvas[0]):
                canvas[top + y][left + x] = px


def crop(pixels, left, top, width, height):
    return [row[left:left + width] for row in pixels[top:top + height]]


def solid(width, height, colour):
    return [[colour] * width for _ in range(height)]


def outline(canvas, colour):
    """A one pixel rim round everything opaque, so a shape holds its edge when
    the mod menu draws the icon at 32px."""
    h, w = len(canvas), len(canvas[0])
    out = [row[:] for row in canvas]
    for y in range(h):
        for x in range(w):
            if canvas[y][x][3]:
                continue
            if any(0 <= y + dy < h and 0 <= x + dx < w and canvas[y + dy][x + dx][3]
                   for dy, dx in ((-1, 0), (1, 0), (0, -1), (0, 1))):
                out[y][x] = colour
    return out


def rot_cw(s):
    """Quarter turn clockwise: the sprite's top row becomes its right column."""
    return [list(r) for r in zip(*s[::-1])]


def rot_ccw(s):
    return [list(r) for r in zip(*s)][::-1]


def shear_down(s, every):
    """Shift each column down one pixel per `every` columns,
    so a flat sprite follows a slope without losing any of its pixels."""
    h, w = len(s), len(s[0])
    drop = (w - 1) // every
    out = [[CLEAR] * w for _ in range(h + drop)]
    for x in range(w):
        d = x // every
        for y in range(h):
            out[y + d][x] = s[y][x]
    return out


def shear_side(s, every, left):
    """Shift each row sideways one pixel per `every` rows, for a leg kicked out."""
    h, w = len(s), len(s[0])
    lean = (h - 1) // every
    out = [[CLEAR] * (w + lean) for _ in range(h)]
    for y in range(h):
        d = y // every
        off = lean - d if left else d
        for x in range(w):
            out[y][x + off] = s[y][x]
    return out


def stretch(s, row, extra):
    """Repeat one row `extra` times, to lengthen a limb."""
    return s[:row] + [s[row]] * extra + s[row:]


SKY = (0x8E, 0xB9, 0xF0, 0xFF)
RIM = (0x1A, 0x1A, 0x1E, 0xFF)

SLOPE = 2     # the hill drops one pixel every SLOPE columns
N = 64        # the picture's grid, drawn at x2
HILL_TOP = 34  # the hill's row at the left edge
TAIL = 20     # column of the board's uphill end


def hill(x):
    return HILL_TOP + x // SLOPE


def shield_board():
    """The shield face on its side, its length sheared onto the slope."""
    face = crop(vanilla("entity/shield/shield_base_nopattern.png"), 1, 1, 12, 22)
    return shear_down(rot_ccw(face), SLOPE)


def rider():
    """Steve from the front in a surfer's crouch: arms out along the slope,
    knees bent (three rows of each leg left out) and kicked wide, the downhill
    leg four rows longer so both feet reach the board."""
    skin = vanilla("entity/player/wide/steve.png")
    head = crop(skin, 8, 8, 8, 8)
    body = crop(skin, 20, 20, 8, 12)
    right_arm = shear_down(rot_cw(crop(skin, 44, 20, 4, 12)), 3)
    left_arm = shear_down(rot_ccw(crop(skin, 36, 52, 4, 12)), 3)
    right_leg = crop(skin, 4, 20, 4, 12)
    right_leg = shear_side(right_leg[:4] + right_leg[7:], 2, left=True)
    left_leg = crop(skin, 20, 52, 4, 12)
    left_leg = shear_side(stretch(left_leg[:4] + left_leg[7:], 4, 4), 2, left=False)
    fig = solid(40, 40, CLEAR)
    cx = 16  # the body's left column
    paste(fig, right_leg, cx - (len(right_leg[0]) - 4), 20)
    paste(fig, left_leg, cx + 4, 20)
    paste(fig, body, cx, 8)
    paste(fig, right_arm, cx - 12, 8)
    paste(fig, left_arm, cx + 8, 8)
    paste(fig, head, cx, 0)
    return fig


# Clods thrown up behind the tail: (dx, dy, size, grass or dirt), bigger
# near the board and thinning out as they fly back.
CLODS = [(-2, -1, 3, "g"), (-6, -4, 3, "d"), (-4, -9, 2, "g"), (-10, -7, 2, "g"),
         (-9, -13, 2, "d"), (-14, -10, 2, "g"), (-1, -6, 2, "d"), (-13, -16, 1, "g"),
         (-17, -13, 1, "d"), (-17, -8, 1, "g"), (-6, -15, 1, "d"), (-12, -3, 1, "d")]


def build_icon():
    canvas = solid(N, N, SKY)
    grass = vanilla("block/grass_block_side.png")
    dirt = vanilla("block/dirt.png")
    for x in range(N):
        top = hill(x)
        for y in range(top, N):
            d = y - top
            canvas[y][x] = grass[d][x % 16] if d < 16 else dirt[d % 16][x % 16]

    figure = solid(N, N, CLEAR)
    board_top = hill(TAIL) - 12
    paste(figure, shield_board(), TAIL, board_top)
    paste(figure, rider(), TAIL - 10, board_top - 23)
    paste(canvas, outline(figure, RIM), 0, 0)

    green = [grass[0][i] for i in range(16)]
    brown = [dirt[i][i] for i in range(16)]
    tx, ty = TAIL - 2, hill(TAIL) - 7
    for i, (dx, dy, size, kind) in enumerate(CLODS):
        colour = (green if kind == "g" else brown)[(i * 5) % 16]
        for yy in range(size):
            for xx in range(size):
                canvas[ty + dy + yy][tx + dx + xx] = colour
    return scale(canvas, 2)


if __name__ == "__main__":
    icon = build_icon()
    assert len(icon) == 128 and len(icon[0]) == 128, "mod menu icons are 128x128"
    write_png(OUT, icon)
