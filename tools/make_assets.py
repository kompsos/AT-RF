"""Draws the textures and writes the models, block states, recipes and loot tables of AT/RF.

Run from the project folder: python tools/make_assets.py [path to Spleen 8x16 bdf]
The font is only rebuilt when the path is given. Needs Pillow.
"""
import json, math, random, struct, sys
from pathlib import Path
from PIL import Image

RES = Path(__file__).resolve().parent.parent / "src/main/resources"
ASSETS, DATA = RES / "assets/atrf", RES / "data/atrf"

CASE, SHADE, DARK = (201, 198, 182), (170, 167, 152), (75, 75, 80)
WHITE, INK, SILVER, METAL = (238, 238, 234), (40, 40, 46), (206, 210, 216), (150, 154, 160)
INSIDE = (154, 157, 163)
BLACK, STEEL, BLUE = (26, 27, 31), (174, 178, 184), (47, 95, 168)
SIDES = {"north": (0, 1), "south": (0, 1), "east": (2, 1), "west": (2, 1), "up": (0, 2), "down": (0, 2)}


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8", newline="\n")


def tint(c, d):
    """Darker or lighter. Shadows get a little colder and lights a little warmer, which is what a painter would do."""
    if d < 0: d *= min(1, (sum(c) / 3 + 30) / 150)  # Otherwise dark colors would all end up black
    k = max(-1, min(1, d / 80))
    return tuple(max(0, min(255, round(v + d + warm * k))) for v, warm in zip(c, (4, 0, -7)))


def even(x0, y0, x1, y1):
    """The same field on whole pixels, which are two dots wide."""
    x0, y0 = x0 // 2 * 2, y0 // 2 * 2
    return x0, y0, max(x0 + 2, (x1 + 1) // 2 * 2), max(y0 + 2, (y1 + 1) // 2 * 2)


class Face:
    """The picture on one side of a box. Counted in dots from the top left corner."""

    def __init__(self, img, x, y, w, h):
        self.img, self.x, self.y, self.w, self.h = img, x, y, w, h
        self.late, self.over = [], False

    def turned(self):
        """The same side upside down. The top of a thing is read by somebody in front of it, who sees it that way."""
        f = Face(self.img, self.x, self.y, self.w, self.h)
        f.dot = lambda x, y, c: self.dot(self.w - 1 - int(x), self.h - 1 - int(y), c)
        f.late, f.over = self.late, True
        return f

    def dot(self, x, y, c):
        """Without a color it becomes a hole. Only whole pixels can be holes, see small."""
        if 0 <= x < self.w and 0 <= y < self.h: self.img.putpixel((self.x + int(x), self.y + int(y)), tuple(c) + (255,) if c else (0, 0, 0, 0))

    def get(self, x, y):
        return self.img.getpixel((self.x + x, self.y + y))[:3]

    def rect(self, x0, y0, x1, y1, c):
        """The last column and row are not part of it. Negative numbers count from the other end."""
        x0, x1 = (v + self.w if v < 0 else v for v in (x0, x1))
        y0, y1 = (v + self.h if v < 0 else v for v in (y0, y1))
        for y in range(y0, y1):
            for x in range(x0, x1): self.dot(x, y, c)

    def sunk(self, x0, y0, x1, y1, c):
        """A field that lies deeper: dark above, light below."""
        x0, y0, x1, y1 = even(x0, y0, x1, y1)
        self.rect(x0, y0, x1, y1, c)
        if y1 - y0 > 5: self.rect(x0, y0, x1, y0 + 2, tint(c, -34)); self.rect(x0, y1 - 2, x1, y1, tint(c, 14))

    def raised(self, x0, y0, x1, y1, c):
        x0, y0, x1, y1 = even(x0, y0, x1, y1)
        self.rect(x0, y0, x1, y1, c)
        if y1 - y0 > 3: self.rect(x0, y0, x1, y0 + 2, tint(c, 20)); self.rect(x0, y1 - 2, x1, y1, tint(c, -30))

    def slots(self, x0, y0, x1, y1, c, step=2, upright=False):
        """Openings for air. They are two dots wide, which is one pixel."""
        x0, y0 = x0 // 2 * 2, y0 // 2 * 2
        for y in range(y0, y1):
            for x in range(x0, x1):
                if ((x - x0) if upright else (y - y0)) % 4 < 2: self.dot(x, y, c)

    def ring(self, cx, cy, r, c, width=1.0):
        for y in range(self.h):
            for x in range(self.w):
                if abs(((x + 0.5 - cx) ** 2 + (y + 0.5 - cy) ** 2) ** 0.5 - r) < width / 2: self.dot(x, y, c)

    def disk(self, cx, cy, r, c):
        for y in range(self.h):
            for x in range(self.w):
                if (x + 0.5 - cx) ** 2 + (y + 0.5 - cy) ** 2 < r * r: self.dot(x, y, c)

    def text(self, x, y, words, c):
        """Letters are drawn after the picture is made coarse, so that they stay readable. The place still counts in dots."""
        self.small(lambda f: f.letters(x // 2, y // 2, words, c))

    def line(self, points, c):
        """Along the points, straight or at 45 degrees."""
        for (x, y), (u, v) in zip(points, points[1:]):
            n = max(abs(u - x), abs(v - y), 1)
            for i in range(n + 1): self.dot(round(x + (u - x) * i / n), round(y + (v - y) * i / n), c)

    def small(self, draw):
        """Draws with whole pixels after the picture is made coarse."""
        self.late.append((self.over, draw))

    def pixels(self, x, y, rows, colors):
        """A little picture. The place counts in dots, the picture in pixels."""
        self.small(lambda f: f.art(x // 2, y // 2, rows, colors))

    def letters(self, x, y, words, c):
        for letter in words:
            for j, row in enumerate(FONT.get(letter, "000" * 5)[i:i + 3] for i in range(0, 15, 3)):
                for i, on in enumerate(row):
                    if on == "1": self.dot(x + i, y + j, c)
            x += 4

    def middle(self, y, words, c):
        self.text((self.w // 2 - len(words) * 4 + 1) // 2 * 2, y, words, c)

    def art(self, x, y, rows, colors):
        for j, row in enumerate(rows):
            for i, k in enumerate(row):
                if k in colors: self.dot(x + i, y + j, colors[k])


FONT = {"0": "111101101101111", "1": "010110010010111", "2": "111001111100111", "3": "111001111001111", "4": "101101111001001", "5": "111100111001111",
        "6": "111100111101111", "7": "111001010010010", "8": "111101111101111", "9": "111101111001111", "A": "010101111101101", "B": "110101110101110",
        "C": "111100100100111", "D": "110101101101110", "E": "111100110100111", "F": "111100110100100", "G": "111100101101111", "H": "101101111101101",
        "I": "111010010010111", "K": "101101110101101", "L": "100100100100111", "M": "101111111101101", "N": "110101101101101", "O": "111101101101111",
        "P": "111101111100100", "R": "110101110101101", "S": "111100111001111", "T": "111010010010010", "U": "101101101101111", "V": "101101101101010",
        "W": "101101111111101", "X": "101101010101101", "Y": "101101010010010", "Z": "111001010100111", "-": "000000111000000"}


def ramp(c, d):
    """A shade of a color as Minecraft paints them: the shadows a little colder, the lights a little warmer."""
    k = max(-1, min(1, d / 60))
    r, g, b = (v * (1 + k * (0.42 if k < 0 else 0.24)) for v in c)
    return tuple(max(0, min(255, round(v))) for v in (r + 5 * k, g + 2 * k, b - 7 * k))


def clusters(rng, w, h, sx, sy, least=0.3):
    """Soft patches of one step lighter or darker, as somebody would dab them on. The numbers are how large the patches are."""
    grid = [[rng.uniform(-1, 1) for _ in range(w // sx + 3)] for _ in range(h // sy + 3)]
    ox, oy = rng.random(), rng.random()

    def at(x, y):
        u, v = x / sx + ox, y / sy + oy
        i, j = int(u), int(v)
        p, q = u - i, v - j
        p, q = p * p * (3 - 2 * p), q * q * (3 - 2 * q)
        n = (grid[j][i] * (1 - p) + grid[j][i + 1] * p) * (1 - q) + (grid[j + 1][i] * (1 - p) + grid[j + 1][i + 1] * p) * q
        return 1 if n > least else -1 if n < -least else 0
    return [[at(x, y) for x in range(w)] for y in range(h)]


def surface(rng, side, w, h, mat):
    """How much lighter or darker every pixel of a plain side is. Light comes from above, so only an edge that faces up catches it."""
    if mat == "flat" or w * h < 9: return [[0] * w for _ in range(h)]
    upright = side not in ("up", "down")
    patch = {"metal": (9, 1, 4), "wood": (10, 1, 9), "board": (6, 5, 2)}.get(mat, (6, 4, 3))
    marks = clusters(rng, w, h, *patch[:2]) if w * h > 40 else [[0] * w for _ in range(h)]
    shade = [[v * patch[2] for v in row] for row in marks]
    if mat == "metal" and w > 7 and h > 5:  # The sky in it, at a slant
        at = rng.randrange(w // 4, w // 2 + 1)
        for y in range(h):
            for x in range(w):
                d = x + y * (1 if upright else 0.7) - at
                if 0 <= d < 2 or 3 <= d < 4: shade[y][x] += 9
    if upright and h > 3:
        for x in range(w):
            shade[0][x] = 15
            if h > 5: shade[h - 1][x] = -13
    elif side == "up":
        for y in range(h):
            for x in range(w): shade[y][x] += 5
    elif side == "down": shade = [[v - 12 for v in row] for row in shade]
    return shade


def px(draw, turned=False):
    """A painter that works on whole pixels. Turned is for the top of a thing, as somebody in front of it sees it."""
    return lambda f: (f.turned() if turned else f).small(draw)


def apart(elements):
    """Faces of two boxes in one plane flicker in the game: the later box moves out of it by a hair."""
    for i, e in enumerate(elements):
        for side, (k, end) in {"west": (0, "from"), "east": (0, "to"), "down": (1, "from"), "up": (1, "to"), "north": (2, "from"), "south": (2, "to")}.items():
            if side not in e["faces"]: continue
            near = {o[end][k] for o in elements[:i] if side in o["faces"] and o.get("rotation") == e.get("rotation")
                    and all(min(o["to"][q], e["to"][q]) - max(o["from"][q], e["from"][q]) > 0.02 for q in range(3) if q != k)}
            while any(abs(e[end][k] - v) < 0.01 for v in near): e[end][k] = round(e[end][k] + (0.02 if (end == "to") == (-15.9 < e[end][k] < 31.9) else -0.02), 3)
    return elements


class Atlas:
    """Packs one picture per cube face into one texture.

    Pictures are drawn with fine dots per model unit. When it is saved, every two by two dots become one pixel, which keeps
    the pixels as large as they look good next to Minecraft's own. Plain surfaces are painted by what they are made of,
    see surface. Only edges that catch the light get a highlight: a frame around every side would look like a pillow.
    """

    def __init__(self, name, size, fine=1):
        self.name, self.size, self.fine = name, size, fine
        self.img = Image.new("RGBA", (size, size), CASE + (255,))
        self.x = self.y = self.row = 0
        self.rng = random.Random(name)
        self.elements, self.sides, self.coarse = [], [], None
        self.mat = "plastic"
        self.shared = None  # A dictionary here lets plain sides of the same size and color use one picture.

    def region(self, w, h):
        w, h = w + w % 2, h + h % 2
        if self.x + w > self.size:
            self.x, self.y, self.row = 0, self.y + self.row, 0
        assert self.y + h <= self.size, f"texture of {self.name} is full"
        at = (self.x, self.y)
        self.x += w
        self.row = max(self.row, h)
        return at

    def box(self, a, b, color=CASE, paint=None, skip=(), glow=False, turn=None, mat=None):
        """Paint has a function for some sides, which gets a {@link Face}. The material is plastic, metal, wood, board or flat."""
        mat = mat or ("metal" if tuple(color) in (SILVER, METAL, STEEL, INSIDE) else self.mat)
        faces = {}
        for side, (u, v) in SIDES.items():
            if side in skip:
                continue
            w, h = (max(1, int(-(-round((b[i] - a[i]) * self.fine, 3) // 1))) for i in (u, v))
            plain = self.shared is not None and not (paint and side in paint) and (w, h, tuple(color))
            if plain and plain in self.shared: x0, y0 = self.shared[plain]
            else:
                x0, y0 = self.region(w, h)
                if plain: self.shared[plain] = (x0, y0)
                face = Face(self.img, x0, y0, w, h)
                face.rect(0, 0, w, h, color)
                if paint and side in paint: paint[side](face)
                self.sides.append((face, tuple(color), glow, side, mat))
            w, h = w + w % 2, h + h % 2
            k = 16 / self.size
            faces[side] = {"uv": [x0 * k, y0 * k, (x0 + w) * k, (y0 + h) * k], "texture": "#all"}
        e = {"from": [round(v, 3) for v in a], "to": [round(v, 3) for v in b], "faces": faces}
        if turn: e["rotation"] = {"axis": turn[0], "angle": turn[1], "origin": list(turn[2])}
        if glow:
            e["neoforge_data"] = {"block_light": 15, "sky_light": 15}
            e["shade"] = False
        self.elements.append(e)

    def save(self, **extra):
        self.save_texture()
        self.model(f"block/{self.name}", **extra)

    def model(self, name, shift=(0, 0, 0), **extra):
        tex = f"atrf:block/{self.name}"

        def moved(e):
            e = {**e, "from": [round(v + d, 3) for v, d in zip(e["from"], shift)], "to": [round(v + d, 3) for v, d in zip(e["to"], shift)]}
            if "rotation" in e: e["rotation"] = {**e["rotation"], "origin": [round(v + d, 3) for v, d in zip(e["rotation"]["origin"], shift)]}
            return e
        write(ASSETS / f"models/{name}.json", {"parent": "block/block", **extra, "textures": {"all": tex, "particle": tex}, "elements": apart([moved(e) for e in self.elements])})

    def pixels(self):
        out = Image.new("RGBA", (self.size // 2, self.size // 2), CASE + (255,))
        far = lambda a, b: sum(abs(p - q) for p, q in zip(a, b))
        for face, color, glow, side, mat in self.sides:
            w, h = (face.w + 1) // 2, (face.h + 1) // 2
            shade = surface(self.rng, side, w, h, "flat" if glow else mat)
            for y in range(h):
                for x in range(w):
                    dots = [face.get(i, j) for j in range(y * 2, min(face.h, y * 2 + 2)) for i in range(x * 2, min(face.w, x * 2 + 2))]
                    # Small things win over the surface they are on.
                    c = max(set(dots), key=lambda c: (dots.count(c) + (0.9 if far(c, color) > 60 else 0), far(c, color), c))
                    if far(c, color) < 100: c = ramp(c, shade[y][x])
                    out.putpixel((face.x // 2 + x, face.y // 2 + y), tuple(c) + (255,))
            small = Face(out, face.x // 2, face.y // 2, w, h)
            for over, draw in face.late: draw(small.turned() if over else small)
        return out

    def save_texture(self):
        self.img, whole = self.pixels(), self.img
        path = ASSETS / f"textures/block/{self.name}.png"
        path.parent.mkdir(parents=True, exist_ok=True)
        self.img.save(path)
        self.img = whole


FACINGS = (("north", 0), ("east", 90), ("south", 180), ("west", 270))
GREEN, CREAM, BROWN, GOLD, CHIP = (47, 125, 70), (232, 228, 210), (74, 48, 38), (224, 185, 74), (38, 38, 43)


def big(scale):
    """How a small thing is shown as an item. The model is in the middle of its space."""
    return {"gui": {"rotation": [30, 225, 0], "scale": [scale] * 3},
            "ground": {"translation": [0, 2, 0], "scale": [min(1.6, scale * 0.5)] * 3},
            "fixed": {"rotation": [0, 180, 0], "scale": [scale * 0.8] * 3},
            "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [min(1.5, scale * 0.45)] * 3},
            "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 2, 0], "scale": [min(1.8, scale * 0.55)] * 3},
            "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 2, 0], "scale": [min(1.8, scale * 0.55)] * 3}}


BEHIND = (0, 0, -1)  # Room for the cables behind a case, see Chassis.BEHIND
HELD = {"thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375] * 3},
        "firstperson_righthand": {"rotation": [0, 225, 0], "translation": [0, 3, 0], "scale": [0.4] * 3},
        "firstperson_lefthand": {"rotation": [0, 45, 0], "translation": [0, 3, 0], "scale": [0.4] * 3},
        "ground": {"translation": [0, 3, 0], "scale": [0.25] * 3}, "fixed": {"rotation": [0, 180, 0], "scale": [0.5] * 3}}


def seen(points, turn):
    """Where points land on the screen, across and up, after a model is turned in the inventory."""
    rx, ry, rz = (math.radians(a) for a in turn)
    for x, y, z in points:
        x, y, z = x - 8, y - 8, z - 8
        x, y = x * math.cos(rz) - y * math.sin(rz), x * math.sin(rz) + y * math.cos(rz)
        x, z = x * math.cos(ry) + z * math.sin(ry), z * math.cos(ry) - x * math.sin(ry)
        yield x, y * math.cos(rx) - z * math.sin(rx)


def slot_view(points, turn, room=14.8, most=4):
    """Fills a slot of the inventory with it, in the middle. The game allows no scale above 4."""
    sides = list(zip(*seen(points, turn)))
    scale = min(most, room / max(0.1, *(max(c) - min(c) for c in sides)))
    return {"rotation": list(turn), "translation": [round(-scale * (max(c) + min(c)) / 2, 2) for c in sides] + [0], "scale": [round(scale, 3)] * 3}


def live_item(name, texture, low, high, turn=(30, 225, 0)):
    """An item that the renderer of its block draws, so that it looks the way the block did. low and high are the corners of what it shows."""
    corners = [[(low, high)[i >> k & 1][k] for k in range(3)] for i in range(8)]
    gui, display = slot_view(corners, turn), {**HELD}
    in_hand(name, corners, display, [{"from": low, "to": high}])
    write(ASSETS / f"models/item/{name}.json", {"parent": "builtin/entity", "gui_light": "side", "textures": {"particle": texture},
                                                "display": {**display, "gui": gui}})


def cables_inside(box):
    """Flat cable from the board to the disks, and wires from the power supply."""
    wires = lambda f: [f.rect(0, y, f.w, y + 1, (170, 172, 180)) for y in range(0, f.h, 2)] + [f.rect(0, 0, f.w, 1, (200, 60, 50))]
    box([10.2, 0.5, 10.3], [13.6, 0.6, 10.9], (206, 208, 214), skip=("down",), paint={"up": wires})
    for i, c in enumerate(((240, 180, 41), (184, 58, 46), (36, 36, 40), (240, 180, 41))): box([10.1, 0.5, 11.3 + i * 0.35], [10.5, 1.3, 11.55 + i * 0.35], c, skip=("down",))


def plug(f, x, y, color=BLUE, w=8):
    """A socket in a metal frame, eight dots wide."""
    w //= 2
    f.pixels(x, y, ("s" + "l" * (w - 2) + "s", "s" + "d" * (w - 2) + "s"), {"s": STEEL, "l": tint(color, 20), "d": tint(color, -50)})


def round_socket(f, x, y, color):
    """For a keyboard or a mouse."""
    f.pixels(x, y, ("ll", "dd"), {"l": tint(color, 20), "d": tint(color, -60)})


def slits(f, x0, y0, x1, y1, color, step=4):
    """Openings for air."""
    for y in range(y0 // 2 * 2, y1 - 1, 4): f.rect((x0 + 1) // 2 * 2, y, x1 // 2 * 2, y + 2, tint(color, -84))


def rear(f, color, y=0):
    """The back of a case that lies flat, seen from behind: com1 on the left, under a row of slits, and the sockets of the mouse and the keyboard."""
    def covers(g):  # Strips of metal where cards could look out
        for x in (4, 9, 14): g.rect(x - 1, y // 2 + 1, x + 2, y // 2 + 4, tint(color, -70)); g.rect(x, y // 2 + 1, x + 1, y // 2 + 4, STEEL); g.dot(x, y // 2 + 1, (100, 104, 112))
    f.small(covers)
    for i in range(4): plug(f, 8 + i * 12, y + 8)
    for x, c in ((40, (79, 166, 106)), (48, (138, 95, 192))): round_socket(f, x, y + 2, c)
    for x in (1, f.w - 2): f.dot(x, y + 1, tint(color, -80)); f.dot(x, y + 12, tint(color, -80))


def rear_sockets(box, top, tower=False):
    """What stands out from the back of a case: the shells of the sockets and the ends of the cards."""
    shell = px(lambda g: g.art(0, 0, ("ss", "ld", "ld", "ss") if tower else ("slls", "sdds"), {"s": STEEL, "l": tint(BLUE, 16), "d": tint(BLUE, -50)}))
    ring = lambda c: px(lambda g: (g.rect(0, 0, 2, 1, tint(c, 20)), g.rect(0, 1, 2, 2, tint(c, -60))))
    for i in range(4):
        x, y = (2, 10 - 3 * i) if tower else (3 + 3 * i, top - 3)
        box([x, y, 16], [x + (1 if tower else 2), y + (2 if tower else 1), 16.25], STEEL, skip=("north",), paint={"south": shell}, mat="flat")
    for i, c in enumerate(((79, 166, 106), (138, 95, 192))):
        x, y = (3.5, 3 - 2 * i) if tower else (11 + 2 * i, top - 1.5)
        box([x, y, 16], [x + 1, y + 1, 16.2], c, skip=("north",), paint={"south": ring(c)}, mat="flat")
    for i in range(2 if tower else 3):
        x, y = (3.5, 9 - 3 * i) if tower else (3 + 2.5 * i, top - 2)
        box([x, y, 16], [x + 0.5, y + 1.5, 16.12], STEEL, skip=("north",), mat="flat")


def around(box, x0, y0, x1, y1, color, z=5, deep=0.2, wide=0.25):
    """A raised edge around something on the front."""
    for p, q in (((x0 - wide, y1), (x1 + wide, y1 + wide)), ((x0 - wide, y0 - wide), (x1 + wide, y0)), ((x0 - wide, y0), (x0, y1)), ((x1, y0), (x1 + wide, y1))):
        box([p[0], p[1], z - deep], [q[0], q[1], z], color, skip=("south",), mat="flat")


def drive(box, y, color, live=True):
    """The front of a drive, 4.2 wide. A live one has a slit for discs, the other is an empty bay with a plate on it."""
    def face(f):
        for x in range(1, f.w - 1): f.dot(x, f.h - 1, tint(color, -40))
        if live:
            f.rect(2, 2, f.w - 2, 4, BLACK); f.pixels(f.w - 4, 4, ("k",), {"k": tint(color, -80)}); f.pixels(2, 4, ("g",), {"g": (70, 120, 50)})
        else: f.rect(2, 2, f.w - 2, 4, tint(color, -30))
    box([5.7, y, 4.82], [9.9, y + 1.45, 5], tint(color, 6), paint={"north": face}, skip=("south",))


def hollow(f):
    """The inside of a sheet of metal."""
    f.rect(0, 0, f.w, f.h, INSIDE)
    f.rect(0, 0, f.w, 1, tint(INSIDE, -20))


def recess(f, x0, y0, x1, y1, color):
    """Where the power button sits."""
    x0, y0, x1, y1 = even(x0, y0, x1, y1)
    f.rect(x0, y0, x1, y1, tint(color, -58))


def flat_case(name="dellslate_433d", CASE=CASE, badge=None, lid_paint=None, plate=None, body=None, extra=None):
    """The front is plastic in the color CASE, and the sheet metal behind it has the color of the body."""
    a = Atlas(name, 256, 4)
    plate, body = plate or CASE, body or CASE

    def front(f):
        if badge: badge(f)
        for x in (16, 40): f.rect(x, 2, x + 2, -2, tint(CASE, -34))
        if not badge:  # Lines across the plastic, around the drives
            for x0, x1 in ((2, 14), (42, 54)): f.rect(x0, 10, x1, 12, tint(CASE, -26))
        # The USB socket is under the badge. See Chassis.usb.
        recess(f, 46, 2, 54, 10, CASE)

    side = lambda f: slits(f, 5, 4, f.w - 5, 11, body)
    a.box([1, 0, 5], [15, 3.5, 5.5], CASE, paint={"north": front, "south": hollow})
    around(a.box, 1.5, 1, 3.5, 3, tint(CASE, 8))
    if extra: extra(a.box)
    else:
        a.box([1, 3.25, 4.8], [15, 3.5, 5], tint(CASE, 10), skip=("south",), mat="flat")  # The lip of the plastic front
        a.box([11.3, 2, 4.88], [14.7, 3.1, 5], BLUE, skip=("south",), paint={"north": px(lambda g: g.art(0, 0, ("bwwbwbb", "bwbwwwb"), {"b": BLUE, "w": (226, 232, 240)}))}, mat="flat")  # The maker's plate
    drive(a.box, 2.02, plate)
    drive(a.box, 0.4, plate, False)
    a.box([1, 0, 4.85], [15, 0.35, 5], tint(plate, -40), skip=("south",), mat="flat")
    a.box([1, 0, 15.5], [15, 3.5, 16], body, paint={"south": lambda f: rear(f, body), "north": hollow})
    rear_sockets(a.box, 3.5)
    a.box([1, 0, 5.5], [1.5, 3.5, 15.5], body, paint={"west": side, "east": hollow}, skip=("north", "south"))
    a.box([14.5, 0, 5.5], [15, 3.5, 15.5], body, paint={"east": side, "west": hollow}, skip=("north", "south"))
    a.box([1.5, 0, 5.5], [14.5, 0.5, 15.5], INSIDE, skip=("north", "south", "east", "west"))
    cables_inside(a.box)
    a.save_texture()
    a.model(f"block/{name}_case", BEHIND)
    lid(name, body, lid_paint or (lambda f: slits(f, 6, 30, 22, 38, body)))
    live_item(name, f"atrf:block/{name}", (1, 0, 3.8), (15, 4, 15))


def lid(name, color, paint=None):
    """In a case that lies flat, also for towers."""
    b = Atlas(f"{name}_lid", 256, 4)

    def top(f):
        if paint: paint(f)
        f.rect(3, 3, f.w - 3, 4, tint(color, -24)); f.rect(3, f.h - 4, f.w - 3, f.h - 3, tint(color, 14))
        for x in (3, f.w - 4): f.rect(x, 3, x + 1, f.h - 3, tint(color, -16))

    def under(f):
        f.rect(1, 1, f.w - 1, f.h - 1, INSIDE)
        for x in (6, f.w - 7): f.rect(x, 3, x + 1, f.h - 3, tint(INSIDE, -24)); f.rect(x + 1, 3, x + 2, f.h - 3, tint(INSIDE, 18))
    b.box([1, 3.5, 5], [15, 4, 16], color, paint={"up": top, "down": under})
    b.save()


def tower_case(name, color, front, lid_paint=None, side_paint=None, plate=None, extra=None, ring=None):
    """The same case standing on its side. The front is painted 14 dots wide and 56 high."""
    a = Atlas(name, 256, 4)

    def box(p, q, *args, **kw):  # Given for a case that lies flat.
        a.box([p[1] + 1, 15 - q[0], p[2]], [q[1] + 1, 15 - p[0], q[2]], *args, **kw)

    def back(f):  # Seen from behind, x runs from the case on the left to the lid on the right. Matches the sockets.
        for x in (4, 8): f.rect(x, 2, x + 2, 8, tint(color, -84))
        f.rect(10, 12, 12, 34, tint(color, -40)); f.rect(10, 14, 12, 20, STEEL); f.rect(10, 26, 12, 32, STEEL)  # Strips of metal where cards could look out
        for i in range(4):
            y = 9 + i * 12
            f.pixels(4, y, ("ss", "ld", "ld", "ss"), {"s": STEEL, "l": tint(BLUE, 20), "d": tint(BLUE, -50)})
        for y, c in ((48, (138, 95, 192)), (40, (79, 166, 106))): round_socket(f, 10, y, c)

    def bezel(y, live):
        c = plate or color

        def face(f):
            f.rect(0, f.h - 1, f.w, f.h, tint(c, -40))
            if live: f.rect(2, 2, f.w - 1, 4, BLACK); f.pixels(f.w - 3, 4, ("k",), {"k": tint(c, -80)}); f.pixels(2, 4, ("g",), {"g": (70, 120, 50)})
            else: f.rect(2, 2, f.w - 1, 4, tint(c, -30))
        a.box([1.15, y, 4.82], [4.4, y + 1.45, 5], tint(c, 6), paint={"north": face}, skip=("south",))

    foot = lambda f: slits(f, 2, 5, f.w - 2, f.h - 4, color, 4)
    a.box([1, 0, 5], [4.5, 14, 5.5], color, paint={"north": front, "south": hollow})
    bezel(11.03, True); bezel(9.4, False)
    around(a.box, 1.5, 6.5, 4, 9, ring or tint(color, 8))
    if extra: extra(a.box)
    for z in (5.6, 13.6): a.box([0.4, 0, z], [5.6, 0.45, z + 1.8], tint(plate or color, -60))  # Feet, so that it doesn't fall over
    a.box([1, 0, 15.5], [4.5, 14, 16], color, paint={"south": back, "north": hollow})
    rear_sockets(a.box, 14, True)
    a.box([1, 0, 5.5], [4.5, 0.5, 15.5], color, paint={"down": foot, "up": hollow}, skip=("north", "south"))
    a.box([1, 13.5, 5.5], [4.5, 14, 15.5], color, paint={"down": hollow}, skip=("north", "south"))
    a.box([1, 0.5, 5.5], [1.5, 13.5, 15.5], color, paint={"east": hollow, **({"west": side_paint} if side_paint else {})}, skip=("north", "south", "up", "down"))
    cables_inside(lambda p, q, c, skip, paint=None: box(p, q, c, skip=("west",), **({"paint": {"east": lambda f: [f.rect(x, 0, x + 1, f.h, (170, 172, 180)) for x in range(0, f.w, 2)]}} if paint else {})))
    a.save_texture()
    a.model(f"block/{name}_case", BEHIND)
    lid(name, color, lid_paint)
    live_item(name, f"atrf:block/{name}", (0.6, 0, 3.6), (5.4, 14, 15))


def server_case(name, color, grille, badge):
    """A flat case on top of six drive bays, with fans below them. It is lifted ten units, see Chassis.LIFT."""
    a = Atlas(name, 512, 4)

    def top(f):  # As on the flat case: badge on the left, drive in the middle, button on the right
        badge(f)
        for x in (16, 40): f.rect(x, 2, x + 2, -4, tint(color, -34))
        recess(f, 46, 2, 54, 10, color)
        f.rect(1, -2, -1, f.h - 1, tint(color, -44))

    def bottom(f):
        f.rect(4, 2, f.w - 4, f.h - 4, tint(grille, -76))
        f.small(lambda g: [g.dot(x, y, grille) for y in range(1, g.h - 2) for x in range(2, g.w - 2) if x % 2 == 0 or y % 2 == 0])  # Sheet metal with holes

    def back(f):
        rear(f, color)
        f.rect(1, 16, -1, 17, tint(color, -36))
        def fans(g):  # The socket for the mains between the fans
            g.rect(12, 21, 16, 25, INK); g.rect(13, 22, 15, 24, (14, 14, 16)); g.dot(13, 23, STEEL); g.dot(14, 22, STEEL)
        f.small(fans)

    def blower(g):  # Behind a guard of wire, with a screw in each corner
        fan(g, 6, 6, 5, (92, 96, 106), (62, 65, 73))
        g.ring(6, 6, 5.4, tint(color, -46)); g.ring(6, 6, 3.2, (168, 172, 180), 0.8)
        for x in (0, 11): g.dot(x, 0, (90, 94, 100)); g.dot(x, 11, (90, 94, 100))

    def side(f):
        slits(f, 5, 24, f.w - 5, 44, color)
        f.rect(1, 16, -1, 17, tint(color, -36))
        for y in (4, 10): f.rect(4, y, f.w - 4, y + 1, tint(color, -20))

    a.box([1, 9.5, 5], [15, 13.5, 5.5], color, paint={"north": top, "south": hollow})
    drive(lambda p, q, *args, **kw: a.box([p[0], p[1] + 10, p[2]], [q[0], q[1] + 10, q[2]], *args, **kw), 2.02, color)
    a.box([1, 0, 5], [15, 5, 5.5], color, paint={"north": bottom})
    for x in (1, 14.3): a.box([x, 5, 5], [x + 0.7, 9.5, 5.5], color)
    a.box([0.9, 0, 4.85], [15.1, 0.5, 5], tint(color, -50), skip=("south",))
    a.box([0.9, 9.3, 4.8], [15.1, 9.65, 5], tint(color, 8), skip=("south",), mat="flat")
    a.box([0.9, 13.2, 4.8], [15.1, 13.5, 5], tint(color, 10), skip=("south",), mat="flat")
    around(a.box, 1.5, 11, 3.5, 13, tint(color, 8))
    a.box([1, 0, 15.5], [15, 13.5, 16], color, paint={"south": back, "north": hollow})
    rear_sockets(a.box, 13.5)
    for x in (4.75, 11.25): a.box([x - 3, 3.1, 16], [x + 3, 9.1, 16.2], color, paint={"south": px(blower)}, skip=("north",), mat="flat")
    for x0, x1 in ((0.45, 1), (15, 15.55)):  # Two handles, as it takes two to carry one
        for z in (8, 12.4): a.box([x0, 10.9, z], [x1, 11.7, z + 0.6], (52, 54, 60), mat="flat")
        a.box([x0 if x0 < 1 else x1 - 0.3, 10.9, 8.6], [x0 + 0.3 if x0 < 1 else x1, 11.7, 12.4], (52, 54, 60), mat="flat")
    a.box([1, 0, 5.5], [1.5, 13.5, 15.5], color, paint={"west": side, "east": hollow}, skip=("north", "south"))
    a.box([14.5, 0, 5.5], [15, 13.5, 15.5], color, paint={"east": side, "west": hollow}, skip=("north", "south"))
    a.box([1.5, 0, 5.5], [14.5, 0.5, 15.5], color, skip=("north", "south", "east", "west"))
    a.box([1.5, 9.5, 5.5], [14.5, 10.5, 15.5], INSIDE, skip=("north", "south", "east", "west"))
    a.box([1.5, 4.7, 5.5], [14.5, 5, 9.7], (70, 72, 78), skip=("north", "south", "east", "west"))
    sockets = lambda f: [f.rect(x, 5, x + 2, 13, (20, 22, 26)) for x in range(3, f.w - 2, 8)]
    a.box([1.5, 5, 9.6], [14.5, 9.5, 9.7], (46, 60, 52), skip=("south", "east", "west", "up", "down"), paint={"north": sockets})
    for i in range(1, 6): a.box([1.7 + i * 2.1, 5, 5.2], [1.8 + i * 2.1, 9.5, 9.6], (96, 98, 104), skip=("up", "down", "south"))
    wind = lambda f: rotor(f, f.w / 2, f.h / 2, 4.2, (74, 76, 84), (96, 100, 110), (150, 154, 160))
    for z in (5.8, 8.2): a.box([11, 10.5, z], [14, 12.8, z + 1], (58, 60, 66), paint={"north": wind, "south": wind}, skip=("down",))
    for i, c in enumerate(((240, 180, 41), (184, 58, 46), (36, 36, 40), (240, 180, 41))): a.box([10.1, 10.5, 11.3 + i * 0.35], [10.5, 11.3, 11.55 + i * 0.35], c, skip=("down",))
    a.save_texture()
    a.model(f"block/{name}_case", BEHIND)
    lid(name, color)
    live_item(name, f"atrf:block/{name}", (0.5, 0, 3.8), (15.5, 14, 15))


def cases():
    flat_case(body=(190, 187, 176))
    pickaxe = lambda f: f.pixels(4, 2, (".bbb.", "..wbb", ".w..b", "w...b"), {"b": (40, 90, 180), "w": (130, 92, 54)})
    flower = lambda f: f.pixels(4, 2, (".y.y.", "yykyy", ".kkk.", "yykyy"), {"y": (240, 186, 40), "k": (96, 60, 30)})
    server_case("netherserver_lc", (206, 204, 196), (136, 136, 132), pickaxe)
    server_case("ultra_petal", (112, 104, 150), (92, 84, 128), flower)
    white, black, pink = (232, 230, 222), (38, 37, 40), (222, 150, 160)

    def spots(places):
        """The coat of a cow. Counted in half units."""
        def paint(f):
            for cx, cy, rx, ry in places:
                for y in range(f.h):
                    for x in range(f.w):
                        if ((x / 2 - cx) / rx) ** 2 + ((y / 2 - cy) / ry) ** 2 + ((x // 2 * 5 + y // 2 * 3) % 7) / 30 < 1: f.dot(x, y, tint(black, 8 if y and f.get(x, y - 1)[0] > 100 else 0))
        return paint

    def blockway(f):
        spots(((0, 10, 3.4, 3), (7, 21, 2.4, 3.4), (0, 27.5, 3, 2)))(f)
        recess(f, 2, 20, 11, 30, white)
        slits(f, 3, 50, 11, 54, white, 2)

    big_spots = spots(((6, 5, 5, 4), (20, 14, 6, 5), (24, 2, 3, 3), (9, 19, 4, 2)))
    tower_case("blockway_p5", white, blockway, big_spots, spots(((5, 6, 4, 4), (14, 18, 5, 6), (3, 24, 3, 2))),
               extra=lambda box: box([1.25, 1.9, 4.55], [4.25, 3.4, 5], pink, skip=("south",), paint={"north": px(lambda g: g.art(0, 0, ("pppppp", "pkppkp", "dppppd"), {"p": pink, "k": black, "d": tint(pink, -24)}))}, mat="flat"))  # The nose

    grey, wood, dark_wood, latch = (148, 151, 150), (166, 118, 58), (108, 72, 32), (214, 218, 222)

    def chestec(f):
        """A chest, with the drives in its lid."""
        for y in range(f.h):
            for x in range(f.w): f.dot(x, y, tint(wood, (y // 6 % 2) * -10 + (-14 if y % 6 == 5 else 6 if y % 6 == 0 else 0)))
        for y0, y1 in ((0, 2), (18, 20), (f.h - 2, f.h)): f.rect(0, y0, f.w, y1, dark_wood)
        f.rect(0, 0, 1, f.h, dark_wood); f.rect(-1, 0, f.w, f.h, dark_wood)
        recess(f, 2, 20, 11, 30, (120, 84, 44))
        slits(f, 3, 46, 11, 52, wood)

    def iron(box):  # The latch of a chest, and the beams around it
        box([2, 2.9, 4.6], [3.5, 4.6, 5], latch, skip=("south",), paint={"north": px(lambda g: (g.rect(1, 1, 2, 2, (84, 88, 96)), g.rect(0, 2, 3, 4, tint(latch, -40))))}, mat="flat")
        for y0, y1 in ((0, 0.5), (12.75, 14)): box([0.95, y0, 4.8], [4.55, y1, 5], dark_wood, skip=("south",), mat="wood")
        for x in (0.95, 4.2): box([x, 0.5, 4.85], [x + 0.35, 9.3, 5], dark_wood, skip=("south",), mat="flat")

    tower_case("chestec_pallet", grey, chestec, lambda f: slits(f, 34, 12, 50, 32, grey), plate=(74, 76, 80), extra=iron, ring=dark_wood)

    def crate(f):
        """Planks with a frame around them."""
        for y in range(f.h):
            for x in range(f.w): f.dot(x, y, tint(wood, -14 if y % 5 == 4 else 6 if y % 5 == 0 else 0))
        for x0, x1 in ((0, 2), (f.w - 2, f.w)): f.rect(x0, 0, x1, f.h, dark_wood)
        f.rect(0, 0, f.w, 1, dark_wood); f.rect(0, f.h - 1, f.w, f.h, dark_wood)
    crate_lid = lambda f: (crate(f), [f.rect(x, 4, x + 2, f.h - 4, dark_wood) for x in (14, f.w - 16)])
    def battens(box):
        for x in (1, 14.4, 4.2, 10.9): box([x, 0.35, 4.75], [x + 0.6, 3.5, 5], dark_wood, skip=("south",), mat="wood")
        for x0, x1 in ((1.6, 4.2), (11.5, 14.4)): box([x0, 3.2, 4.8], [x1, 3.5, 5], dark_wood, skip=("south",), mat="flat")
        for x in (1.2, 14.6, 4.4, 11.1): box([x, 2.9, 4.7], [x + 0.2, 3.1, 4.75], STEEL, skip=("south",), mat="flat"); box([x, 0.7, 4.7], [x + 0.2, 0.9, 4.75], STEEL, skip=("south",), mat="flat")  # Nails
    flat_case("chestec_crate", wood, crate, crate_lid, (74, 76, 80), extra=battens)

    purple, shell = (142, 100, 146), (108, 72, 112)

    def shulker(f):
        """Two shells, and somebody looks out between them."""
        f.rect(0, 0, f.w, 1, tint(purple, 24))
        for y in (18, 33): f.rect(0, y, f.w, y + 1, shell)
        f.rect(1, 1, 2, 18, tint(purple, 14)); f.rect(-2, 1, -1, 18, tint(purple, -20))
        recess(f, 2, 20, 11, 30, shell)
        f.rect(1, 35, f.w - 1, 43, (60, 40, 64))
        slits(f, 3, 47, 11, 53, purple, 2)
    def shells(box):  # The two halves stand out, and the head sits between them
        box([0.9, 12.7, 4.7], [4.6, 14, 5], tint(purple, 10), skip=("south",), mat="flat"); box([0.9, 0, 4.7], [4.6, 0.7, 5], shell, skip=("south",), mat="flat")
        for x in (0.9, 3.9): box([x, 0.7, 4.7], [x + 0.7, 3.2, 5], tint(purple, -6), skip=("south",), mat="flat")
        box([1.9, 3.5, 4.75], [3.6, 4.8, 5], (214, 208, 150), skip=("south",), paint={"north": px(lambda g: (g.dot(0, 1, (40, 34, 30)), g.dot(g.w - 1, 1, (40, 34, 30))))}, mat="flat")
    ribs = lambda f: [f.rect(4, y, f.w - 4, y + 2, shell) for y in range(6, f.h - 6, 10)]
    tower_case("chestec_shulker", purple, shulker, ribs, ribs, plate=(96, 64, 100), extra=shells)
    latches = lambda f: f.pixels(4, 2, ("wwww", "wllw", "dlkd", "dddd"), {"w": wood, "l": latch, "k": (84, 88, 96), "d": dark_wood})
    server_case("chestec_stack", (70, 72, 78), (104, 106, 112), latches)


def boards():
    """Drawn as large as they are, with the sockets where the slots are."""
    def board(name, color, line, heatsink, badge, modern, look=0):
        """Modern ones have plastic clips at the memory and white card slots. The look moves around what has no fixed place."""
        a = Atlas(name, 256, 8)
        a.mat = "flat"
        shift = (8 - 5.9, 8 - 0.9, 8 - 10.6)
        box = lambda p, q, *args, **kw: a.box([p[i] + shift[i] for i in range(3)], [q[i] + shift[i] for i in range(3)], *args, **kw)
        silk, pad = tint(color, 84), (188, 172, 128)

        def traces(g):
            """34 by 39 pixels. The back of the case is at the bottom, the memory on the left and the processor on the right."""
            for i in range(6): g.line([(16, 3 + i * 2), (17 + i // 2, 3 + i * 2)], line)                          # From the memory to the processor
            for i in range(7): g.line([(18 + i * 2, 16), (18 + i * 2, 17 + i % 2), (17 + i * 2, 20 + i % 2)], line)     # And on to the chip that ties it all together
            for i in range(5): g.line([(1 + i, 19), (1 + i, 24 + i * 2), (6, 29 + i)], line)                            # Around the left edge
            for y in (24, 27, 30, 33): g.line([(4, y), (24, y)], line)                                             # Along the cards
            for i in range(3): g.line([(31 + i, 14), (31 + i, 17 + i), (28 + i, 20 + i), (28 + i, 30)], line)
            for x, y in ((8, 25), (12, 28), (19, 31), (17, 25), (22, 28), (10, 34), (3, 20), (27, 19)): g.dot(x, y, pad)
            for x, y in ((0, 0), (g.w - 1, 0), (0, g.h - 1), (g.w - 2, g.h // 2 - 2)): g.dot(x, y, (206, 190, 140))      # Holes for the screws
            for x in range(18, 33): g.dot(x, 0, silk) if x % 5 else None                                            # What is printed on it
            for x, y, w in ((25, 19, 3), (3, 17, 4), (14, 20, 2), (19, 37, 4)): g.rect(x, y, x + w, y + 1, silk)
            f = g.turned()
            f.art(2, 6 + look * 2, badge, {"w": (232, 232, 228), "k": (24, 24, 26), "y": GOLD, "r": (204, 48, 42), "b": (110, 156, 230)})

        def under(g):
            for i in range(9): g.line([(2 + i * 3, 2 + i), (2 + i * 3, 20), (5 + i * 3, 23), (5 + i * 3, 36 - i % 3)], line)
            for x in range(3, g.w - 2, 3):
                for y in range(4, g.h - 3, 4): g.dot(x, y, pad)
        box([1.6, 0.65, 5.7], [10.2, 0.9, 15.5], color, paint={"up": px(traces), "down": px(under)}, mat="board")

        # The socket of the processor, with a lever on its side
        socket = (226, 220, 200) if not modern else (208, 214, 220)

        def holes(g):
            for x in range(g.w):
                for y in range(g.h):
                    ring = min(x, y, g.w - 1 - x, g.h - 1 - y)
                    if 1 <= ring <= 3 and x % 2 and y % 2: g.dot(x, y, tint(socket, -96))
                    elif ring > 3: g.dot(x, y, tint(socket, -40))
            g.dot(1, 1, socket)
        box([6, 0.9, 6], [9.5, 1.15, 9.5], socket, skip=("down",), paint={"up": px(holes)})
        box([9.52, 0.92, 6.2], [9.68, 1.1, 9.5], STEEL, skip=("down",))

        groove = px(lambda g: (g.rect(0, g.h // 2, g.w, g.h // 2 + 1, (24, 24, 28)), g.dot(g.w // 2, g.h // 2, bank)))
        bank = (222, 216, 196) if not modern else (48, 48, 54)
        for z in (6, 7.3, 8.6, 9.9):
            box([1.8, 0.9, z - 0.12], [5.6, 1.2, z + 0.62], bank, skip=("down",), paint={"up": groove})
            for x in (1.62, 5.55):
                box([x, 0.9, z], [x + 0.22, 1.65, z + 0.5], (232, 230, 222) if modern else STEEL, skip=("down",))
        if modern:
            deep = px(lambda g: [g.rect(g.w // 2, 1 if y == 0 else y, g.w // 2 + 1, y1, (30, 28, 28)) for y, y1 in ((0, 4), (5, g.h - 1))])
            tone = (232, 230, 220)
        else:
            deep = px(lambda g: [g.rect(g.w // 2, 1 if y == 0 else y, g.w // 2 + 1, y1, (16, 14, 14)) for y, y1 in ((0, 9), (10, g.h - 1))])
            tone = (66, 50, 44)
        for i, x in enumerate((2.9, 5.4, 7.9)):
            c = tone if not (modern and look == 2 and i == 2) else (128, 92, 62)                                  # The brown one is for a fast picture card
            box([x - 0.17, 0.9, 11], [x + 0.57, 1.3, 14.6], c, skip=("down",), paint={"up": deep})

        # The chip that ties it all together, some with a little heat sink
        chip(box, "up", 6.2, 0.9, 10, 1, 0.8)
        if heatsink != CHIP:
            for i in range(3): box([6.2 + i * 0.375, 1.04, 10], [6.45 + i * 0.375, 1.45, 10.8], heatsink, skip=("down",), mat="metal")
        # The chip with the first program sits in a socket, with a paper on it
        z = 11.3 + look * 0.9
        box([3.95, 0.9, z], [4.7, 1, z + 1.3], (110, 96, 84), skip=("down",)); box([4.05, 1, z + 0.05], [4.6, 1.2, z + 1.25], (46, 46, 52), skip=("down",))
        box([4.05, 1.21, z + 0.25], [4.6, 1.22, z + 1.05], (234, 232, 224), skip=("down", "north", "south", "east", "west"), paint={"up": px(lambda g: (g.rect(0, 0, 1, g.h, tint(line, 30)), g.dot(1, 1, INK)))})
        chip(box, "up", 6.5, 0.9, 11.6 + (look == 1) * 1.6, 0.6, 0.9)
        chip(box, "up", 4.05, 0.9, 13.3 - look * 1.0 if look else 13.3, 0.55, 0.55)
        if not modern:
            for i in range(3): box([2, 0.9, 11.2 + i * 1.1], [2.5, 1.05, 12 + i * 1.1], CHIP, skip=("down",), paint={"up": px(lambda g: g.dot(0, 0, tint(CHIP, 50)))})  # Fast memory of its own
        # What makes the voltage of the processor: coils, capacitors and what they feed
        blue, black_ = (44, 66, 122), (48, 50, 58)
        for i, z in enumerate((5.95, 6.6, 7.25, 7.9)): can(box, 9.97, 0.9, z, 0.19, 0.55, blue if look != 1 else black_)
        for x, z in (((8.2, 10.2), (8.7, 10.2), (6.65, 14.2)), ((7.7, 10.15), (8.2, 10.15), (4.3, 10.8 + 3.9)), ((8.5, 10.3), (6.7, 13.2), (6.7, 14.2)))[look]: can(box, x, 0.9, z, 0.17, 0.45, black_ if look != 1 else blue)
        if modern: box([9.72, 0.9, 8.35], [10.15, 1.2, 8.8], (128, 84, 52), skip=("down",), paint={"up": px(lambda g: g.dot(0, 0, (44, 40, 38)))})
        # The battery of the clock in its holder
        coin = px(lambda g: ([g.dot(x, y, None) for x in (0, g.w - 1) for y in (0, g.h - 1)], g.rect(1, 1, 2, 2, (244, 246, 250)), g.rect(1, g.h - 1, g.w - 1, g.h, (150, 154, 162))))
        box([8.8, 0.9, 13.2], [9.8, 1, 14.2], black_, skip=("down",)); box([8.8, 1.06, 13.2], [9.8, 1.08, 14.2], (206, 210, 216), paint={"up": coin}, skip=("down", "north", "south", "east", "west"))
        # Plugs for the disks, the power supply and the keyboard
        pins = px(lambda g: [g.dot(x, y, GOLD) for x in range(g.w) for y in range(1, g.h - 1) if y % 2 and x < 2])
        for x in (9.05, 9.6) if modern else (9.3,): box([x, 0.9, 10.7], [x + 0.45, 1.2, 12.7], (46, 74, 140) if modern and x > 9.1 else (40, 40, 46), skip=("down",), paint={"up": pins})
        box([9.0 if modern else 8.6, 0.9, 9.75], [10.1, 1.35, 10.25], (232, 230, 220), skip=("down",), paint={"up": px(lambda g: [g.dot(x, y, (92, 88, 80)) for x in range(g.w) for y in range(g.h) if x % 2 == 0])})
        behind = px(lambda g: [(g.dot(x, y, (40, 40, 46)), g.dot(x + 1, y, c)) for x, y, c in ((1, 1, (138, 95, 192)), (3, 1, (79, 166, 106)))])
        box([8.7, 0.9, 14.6], [10, 1.75, 15.5], SILVER, skip=("down",), paint={"south": behind}, mat="metal")
        a.save_texture()
        a.model(f"item/{name}", display={**big(1.35), "gui": {"rotation": [45, 25, 0], "scale": [1.35] * 3}})

    alu = (186, 190, 198)
    board("dellslate_d433", (44, 110, 70), (70, 142, 94), CHIP, ["bbb", "b.b", "bbb"], False)
    board("blockway_b5", (184, 164, 116), (156, 136, 90), CHIP, ["wkw", "kkw", "wwk"], True, 1)
    board("gigablock_ga486", (40, 82, 154), (72, 118, 192), (206, 150, 70), ["yyy", "y..", "y.y", "yyy"], False, 1)
    board("pickaxe_d5", (36, 92, 74), (60, 132, 106), alu, ["bbb", ".b.", ".b."], True)
    board("sunflower_u2", (88, 76, 126), (122, 108, 166), (212, 176, 84), ["y.y", ".k.", "y.y"], True, 1)
    board("asustone_pvi", (52, 66, 92), (84, 104, 140), CHIP, ["www", "w.w", "www"], False, 2)
    board("asustone_p55", (112, 76, 50), (146, 106, 74), (88, 120, 176), ["ww.", "w.w", "ww."], True, 2)
    board("gigablock_ga586", (44, 90, 170), (80, 130, 210), (206, 150, 70), ["yyy", "y..", "y.y", "yyy"], True, 2)
    board("asustone_xg", (42, 44, 50), (84, 86, 94), (206, 172, 84), ["y.y", ".y.", "y.y"], True, 2)
    board("minestar_ms5", (34, 70, 134), (68, 108, 178), (84, 86, 94), ["k..k", ".kk.", "kkkk", "k..k"], True)


ROUND = set()  # Names of discs


AWAY = {"polarock_600", "stony_handycart", "sandstone_stick", "netherelec_pebble", "hopperauge_pockettv", "davistone_stormstick"}  # Whoever holds a camera stands behind it, and sticks are held by the side


def turned(p, turn):
    """A point after the turns of a display, which go around z, y and x."""
    x, y, z = p
    rx, ry, rz = (math.radians(a) for a in turn)
    x, y = x * math.cos(rz) - y * math.sin(rz), x * math.sin(rz) + y * math.cos(rz)
    x, z = x * math.cos(ry) + z * math.sin(ry), z * math.cos(ry) - x * math.sin(ry)
    return x, y * math.cos(rx) - z * math.sin(rx), y * math.sin(rx) + z * math.cos(rx)


def in_hand(name, points, display, elements):
    """
    How a model is held, lies on the ground and hangs in a frame: by its middle and with its front to whoever looks at it.
    Many devices are low, and where the game holds a whole block they would be below the edge of the screen.
    """
    low, high = [min(c) for c in zip(*points)], [max(c) for c in zip(*points)]
    size, middle = [b - a for a, b in zip(low, high)], [(a + b) / 2 - 8 for a, b in zip(low, high)]
    large, side = max(size), size[0] < 0.4 * size[2] and size[0] < 0.6 * size[1]  # Cards have their parts on the east
    flat = size[1] < 0.35 * min(size[0], size[2])
    was = display.get("firstperson_righthand", {}).get("scale", [0.4])[0]
    scale = was if was > 0.5 else min(1.8, max(0.4, 8 * (large / 16) ** 0.35 / large))

    def put(turn, scale, at):
        t = turned([m * scale for m in middle], turn)
        return {"rotation": list(turn), "translation": [round(a - b, 2) for a, b in zip(at, t)], "scale": [round(scale, 3)] * 3}
    if name not in AWAY:
        # A thin mast on top may reach out of the picture, but the body may not
        top = max((e["to"][1] for e in elements if all(e["to"][k] - e["from"][k] > 0.4 * size[k] for k in (0, 2))), default=high[1])
        height, body = size[1] * scale, (min(top, high[1]) - low[1]) * scale
        display["firstperson_righthand"] = put((18 if flat else 0, 250 if side else 160, 0), scale, (0, 4.2 + 0.35 * max(0, body - 4) - body + height / 2, 0))
        display["firstperson_lefthand"] = display["firstperson_righthand"]  # The game mirrors it
    display["thirdperson_righthand"] = display["thirdperson_lefthand"] = put((75, 45, 0), scale * 0.85, (0, 2.5, 0))
    display["ground"] = put((0, 0, 0), scale * 0.62, (0, 2 + size[1] * scale * 0.31, 0))
    if name == "dellslate_keyboard" or was > 0.5 and size[1] < 0.6 * min(size[0], size[2]): flat = True  # In a frame, a part shows its label and not its edge
    wide, tall = (size[2], size[1]) if side else (size[0], size[2]) if flat else (size[0], size[1])
    display["fixed"] = put((0, 90, 0) if side else (-90, 0, 0) if flat else (0, 0, 0), min(4, 12 / max(wide, tall)), (0, 0, 0))


def fit():
    """Makes every model fill its slot in the inventory and stand in the middle of it."""
    for path in sorted((ASSETS / "models/item").glob("*.json")):
        own = whole = json.loads(path.read_text(encoding="utf-8"))
        while "elements" not in whole and ":" in whole.get("parent", ""):
            up = ASSETS / f"models/{whole['parent'].split(':')[1]}.json"
            if not up.exists(): break
            up = json.loads(up.read_text(encoding="utf-8"))
            whole = {**up, "display": {**up.get("display", {}), **whole.get("display", {})}}
        gui = whole.get("display", {}).get("gui")
        if "elements" not in whole or not gui: continue
        points = []
        for e in whole["elements"]:
            for i in range(8):
                p, turn = [(e["from"], e["to"])[i >> k & 1][k] for k in range(3)], e.get("rotation")
                if turn:
                    k, a, o = "xyz".index(turn["axis"]), math.radians(turn["angle"]), turn["origin"]
                    u, v = (k + 1) % 3, (k + 2) % 3
                    du, dv = p[u] - o[u], p[v] - o[v]
                    p[u], p[v] = o[u] + du * math.cos(a) - dv * math.sin(a), o[v] + du * math.sin(a) + dv * math.cos(a)
                points.append(p)
        own.setdefault("display", {})["gui"] = slot_view(points, gui.get("rotation", (0, 0, 0)), 17.5 if path.stem in ROUND else 14.8)  # The corners of discs are empty
        if path.stem not in ROUND and not path.stem.startswith(("cactuscraft_", "skyhopper_", "redstone_shack_telescope", "redstone_shack_rabbit")) and path.stem != "logo":
            display = {**whole["display"], **own["display"]}
            in_hand(path.stem, points, display, whole["elements"])
            own["display"] = display
        if path.stem in ROUND: own["display"]["fixed"] = {"rotation": [-90, 0, 0], "translation": [0, 0, 0], "scale": [3] * 3}
        write(path, own)


def disc(name="minestone_disc", label=(104, 186, 78), tone=(0, 0, 0), art=None):
    """Two round pictures with a rim between them."""
    ROUND.add(name)
    a = Atlas(name, 128, 8)
    R, mid = 1.875, 8

    def round_(g, hole=0.9):
        for y in range(g.h):
            for x in range(g.w):
                d = math.hypot(x + 0.5 - g.w / 2, y + 0.5 - g.h / 2)
                if d > g.w / 2 + 0.05 or d < hole: g.dot(x, y, None)

    def tracks(g):
        """Light on the tracks: wedges of color that turn around the middle."""
        for y in range(g.h):
            for x in range(g.w):
                dx, dy = x + 0.5 - g.w / 2, y + 0.5 - g.h / 2
                r, t = math.hypot(dx, dy), (math.atan2(dy, dx) + 0.5) % math.pi
                c = [198 + tone[k] for k in range(3)]
                if r < 2.3: c = [222, 226, 232]
                elif r < 3.1: c = [150 + tone[k] // 2 for k in range(3)]
                elif t < 0.75: c = ((244, 176, 170), (246, 232, 150), (164, 232, 172), (150, 200, 246), (206, 170, 240))[min(4, int(t / 0.15))]
                elif 1.5 < t < 1.9: c = [min(255, v + 34) for v in c]
                elif r > g.w / 2 - 1: c = [v - 30 for v in c]
                g.dot(x, y, c)
        round_(g)

    def printed(g):
        g = g.turned()
        for y in range(g.h):
            for x in range(g.w):
                r = math.hypot(x + 0.5 - g.w / 2, y + 0.5 - g.h / 2)
                g.dot(x, y, (206, 210, 216) if r > g.w / 2 - 1.1 or r < 2.2 else label)
        if art: art(g)
        round_(g)
    lo, hi = [mid - R, 7.95, mid - R], [mid + R, 8.05, mid + R]
    a.box([lo[0], 8.04, lo[2]], hi, SILVER, paint={"up": px(printed)}, skip=("down", "north", "south", "east", "west"), mat="flat")
    a.box(lo, [hi[0], 7.96, hi[2]], SILVER, paint={"down": px(tracks)}, skip=("up", "north", "south", "east", "west"), mat="flat")
    n = 15  # Pixels from edge to edge
    rows = [sum(math.hypot(x + 0.5 - n / 2, y + 0.5 - n / 2) <= n / 2 + 0.05 for x in range(n)) for y in range(n)]
    for first in range(n):  # The rim follows the steps of the pictures
        if first and rows[first] == rows[first - 1]: continue
        last = first
        while last + 1 < n and rows[last + 1] == rows[first]: last += 1
        half, z0, z1 = rows[first] * R / n, mid - R + first * 2 * R / n, mid - R + (last + 1) * 2 * R / n
        a.box([mid - half, 7.96, z0], [mid + half, 8.04, z1], (222, 226, 232), skip=("up", "down"), mat="flat")
    a.save_texture()
    a.model(f"item/{name}", display={**big(3.6), "gui": {"rotation": [60, 205, 0], "scale": [3.6] * 3}})


def monitor():
    a = Atlas("viewsculk_14", 256, 4)
    back, shadow = (190, 187, 171), (118, 115, 104)

    def glass(g):  # Dark, with the light of a window in one corner
        g.rect(2, 4, g.w - 2, g.h - 4, (34, 40, 40))
        for y in range(5, g.h - 5):
            for x in range(3, g.w - 3):
                d = (x - 3) + (y - 5)
                if d < 5 and d != 3: g.dot(x, y, (58, 67, 67) if d < 3 else (48, 56, 56))
        for x in (2, g.w - 3):
            for y in (4, g.h - 5): g.dot(x, y, (64, 62, 58))

    def chin(g):  # The eye of the maker, two wheels for brightness and contrast, and the switch beside its lamp
        g.rect(1, 1, 3, 3, (47, 55, 68)); g.dot(1, 1, (134, 150, 176)); g.rect(4, 2, 8, 3, tint(CASE, -60))
        for x in (11, 14): g.rect(x, 1, x + 2, 3, tint(CASE, -84)); g.dot(x, 1, tint(CASE, -30))
        g.rect(17, 1, 20, 3, tint(CASE, -18)); g.rect(17, 1, 20, 2, tint(CASE, 24))

    def grooves(x0, y0, y1): return px(lambda g: [g.rect(x, y0, x + 1, min(y1, g.h - 1), tint(back, -78)) for x in range(x0, g.w - x0, 2)])

    def behind(g):
        for x in range(3, g.w - 3, 2): g.rect(x, 1, x + 1, 4, tint(back, -78))
        g.rect(2, 7, 9, 12, (224, 222, 212)); g.rect(2, 7, 9, 8, (40, 128, 136)); g.rect(3, 9, 8, 10, (150, 150, 146)); g.rect(3, 11, 6, 12, (150, 150, 146))
        g.rect(g.w - 7, g.h - 6, g.w - 3, g.h - 3, INK); g.dot(g.w - 6, g.h - 5, STEEL); g.dot(g.w - 5, g.h - 5, STEEL)
    a.box([3.5, 0, 7], [12.5, 0.5, 14], tint(CASE, -16), skip=("down",))
    a.box([5.5, 0.5, 8.4], [10.5, 1.3, 13], SHADE, skip=("up", "down"))
    a.box([2.3, 1.3, 6], [13.7, 11.7, 10.4], tint(back, 4), paint={"north": px(glass)})
    a.box([2, 10.2, 5.4], [14, 12, 7], skip=())
    a.box([2, 1, 5.4], [14, 2.8, 7], paint={"north": px(chin)})
    for x in (2, 13.2): a.box([x, 2.8, 5.4], [x + 0.8, 10.2, 7], skip=("up", "down"))
    # The frame falls away towards the glass, all around the picture.
    a.box([2.8, 10, 5.65], [13.2, 10.2, 6], shadow, skip=("south", "up"), mat="flat")
    a.box([2.8, 2.8, 5.65], [13.2, 3, 6], tint(CASE, -30), skip=("south", "down"), mat="flat")
    for x in (2.8, 13): a.box([x, 3, 5.65], [x + 0.2, 10, 6], tint(CASE, -56), skip=("south", "up", "down"), mat="flat")
    # Around the tube it gets narrower, with a roof that slopes down
    a.box([3, 1.8, 10.4], [13, 9.75, 14.7], back, paint={"south": px(behind), "east": grooves(2, 7, 13), "west": grooves(2, 7, 13)}, skip=("north",))
    a.box([3, 9.4, 10.4], [13, 11.4, 15.05], back, paint={"up": px(lambda g: [g.rect(x, 2, x + 1, g.h - 2, tint(back, -78)) for x in range(3, g.w - 3, 2)])}, skip=("down", "north"), turn=("x", 22.5, (8, 11.4, 10.4)))
    a.save()
    a.model("item/viewsculk_14", (0, 2, -2), display={
        "gui": {"rotation": [30, 225, 0], "scale": [0.68] * 3},
        "firstperson_righthand": {"rotation": [0, 225, 0], "scale": [0.4] * 3}})


def tube(name, x0, x1, high, z0, z1, glass, color, chin, behind=None, size=512, roof=1.4, inset=1.0, stand=(0.2, 0.42)):
    """
    A monitor with a picture tube, built like the first one: a frame that falls away towards the glass, and a back that gets narrower around the tube.

    glass is left, bottom, right, top and how far back it is, as in Monitor.java. chin paints the strip below the glass.
    """
    a = Atlas(name, size, 4)
    gx0, gy0, gx1, gy1, gz = glass
    gz += 0.03
    back, slot, middle = tint(color, -8), tint(color, -78), (z0 + z1) / 2 - 0.3
    wide = x1 - x0

    def pane(g):
        g.rect(1, 1, g.w - 1, g.h - 1, (30, 34, 36))
        for y in range(2, g.h - 2):
            for x in range(2, g.w - 2):
                d = (x - 2) + (y - 2)
                if d < 6 and d != 4: g.dot(x, y, (54, 62, 64) if d < 4 else (44, 51, 53))

    def grooves(g): [g.rect(x, 3, x + 1, max(4, g.h - 7), slot) for x in range(2, g.w - 2, 2)]
    c = (x0 + x1) / 2
    a.box([c - wide * stand[1], 0, z0 + 1.4], [c + wide * stand[1], 0.45, z1 - 1.4], tint(color, -16), skip=("down",))
    a.box([c - wide * stand[0], 0.45, z0 + 2.6], [c + wide * stand[0], 1.1, z1 - 2.6], tint(color, -30), skip=("up", "down"))
    a.box([gx0 - 0.3, gy0 - 0.3, gz], [gx1 + 0.3, gy1 + 0.3, gz + 0.6], (30, 34, 36), paint={"north": px(pane)}, skip=("south", "east", "west", "up", "down"), mat="flat")
    a.box([x0 + 0.3, 1.2, z0 + 1.7], [x1 - 0.3, high - 0.3, middle], back, skip=("north",))
    a.box([x0, gy1 + 0.2, z0], [x1, high, z0 + 1.7], color)
    a.box([x0, 1, z0], [x1, gy0 - 0.2, z0 + 1.7], color, paint={"north": px(chin)})
    a.box([x0, gy0 - 0.2, z0], [gx0 - 0.2, gy1 + 0.2, z0 + 1.7], color, skip=("up", "down")); a.box([gx1 + 0.2, gy0 - 0.2, z0], [x1, gy1 + 0.2, z0 + 1.7], color, skip=("up", "down"))
    # The frame falls away towards the glass
    a.box([gx0 - 0.2, gy1, z0 + 0.25], [gx1 + 0.2, gy1 + 0.2, gz], tint(color, -72), skip=("south", "up"), mat="flat")
    a.box([gx0 - 0.2, gy0 - 0.2, z0 + 0.25], [gx1 + 0.2, gy0, gz], tint(color, -26), skip=("south", "down"), mat="flat")
    for x in (gx0 - 0.2, gx1): a.box([x, gy0, z0 + 0.25], [x + 0.2, gy1, gz], tint(color, -50), skip=("south", "up", "down"), mat="flat")
    long = z1 - middle - 0.1
    drop = long * math.sin(math.radians(22.5))
    a.box([x0 + inset, 1.7, middle], [x1 - inset, high - 0.6 - drop, z1 - 0.25], back, paint={"south": px(behind or (lambda g: None)), "east": px(grooves), "west": px(grooves)}, skip=("north",))
    a.box([x0 + inset, high - 0.6 - roof, middle], [x1 - inset, high - 0.6, middle + long], back, paint={"up": px(lambda g: [g.rect(x, 2, x + 1, g.h - 2, slot) for x in range(3, g.w - 3, 2)])}, skip=("down", "north"), turn=("x", 22.5, (8, high - 0.6, middle)))
    a.save()
    a.model(f"item/{name}", (0, 1, -2), display={"gui": {"rotation": [30, 225, 0], "scale": [0.68] * 3}, "firstperson_righthand": {"rotation": [0, 225, 0], "scale": [0.4] * 3}})


def monitors():
    """The other ones, see Monitor.java"""
    def plate(maker):  # The label with numbers nobody reads, and the socket for the mains
        def draw(g):
            g.rect(2, g.h - 8, 10, g.h - 2, (224, 222, 212)); g.rect(2, g.h - 8, 10, g.h - 7, maker); g.rect(3, g.h - 6, 9, g.h - 5, (150, 150, 146)); g.rect(3, g.h - 4, 7, g.h - 3, (150, 150, 146))
            g.rect(g.w - 7, g.h - 6, g.w - 3, g.h - 3, INK); g.dot(g.w - 6, g.h - 5, STEEL); g.dot(g.w - 5, g.h - 5, STEEL)
        return draw

    # Wysestone: an amber one of the eighties, warm beige, with a brown badge and two wheels
    old = (216, 210, 190)

    def chin(g):
        g.rect(1, 1, 7, 2, (122, 90, 48)); g.dot(1, 1, (232, 160, 40))
        for x in (10, 13): g.rect(x, 0, x + 2, 2, tint(old, -84)); g.dot(x, 0, tint(old, -30))
    tube("wysestone_amber_12", 2.7, 13.3, 10.6, 5.6, 14.8, (3.7, 3, 12.3, 9, 6.17), old, chin, plate((122, 90, 48)), 256, 1.3, 0.8, (0.16, 0.36))

    # Stony Multiscan: cool gray, a thin frame and a row of small buttons
    gray = (191, 192, 194)

    def chin(g):
        g.rect(2, 1, 6, 2, (43, 58, 87))
        for x in range(12, 20, 2): g.dot(x, 1, tint(gray, -70))
        g.rect(22, 0, 24, 2, tint(gray, -30)); g.rect(22, 0, 24, 1, tint(gray, 22))
    tube("stony_multiscan_17", 1.2, 14.8, 12, 4.8, 15.6, (2.1, 2.85, 13.9, 11.1, 5.37), gray, chin, plate((43, 58, 87)))

    # Necrite MultiSync: dark and heavy, with a flap for the settings, for people who draw all day
    dark = (74, 76, 84)

    def chin(g):
        g.rect(2, 2, 8, 3, (216, 218, 224)); g.rect(2, 2, 3, 3, (196, 66, 50))
        g.rect(11, 1, 21, 4, tint(dark, -30)); g.rect(11, 1, 21, 2, tint(dark, 22))
        for x in (23, 25): g.dot(x, 2, (150, 153, 162))
    tube("necrite_multisync_21", 0, 16, 14.6, 4.4, 16, (1, 3.8, 15, 13.6, 4.97), dark, chin, plate((196, 66, 50)), roof=1.6, inset=1.2, stand=(0.18, 0.4))

    # Viewsculk flat panel: thin, on one arm
    a = Atlas("viewsculk_flat_15", 256, 4)
    dark, silver = (60, 62, 69), (176, 180, 188)
    a.box([4, 0, 8.1], [12, 0.5, 12.3], dark, paint={"up": px(lambda g: g.rect(1, 1, g.w - 1, 2, tint(dark, 18)), True)}, skip=("down",))
    a.box([6.9, 0.5, 10], [9.1, 6, 10.9], silver, mat="metal")
    a.box([6.3, 4.6, 9.8], [9.7, 7.4, 10.5], tint(dark, -12))
    a.box([1.9, 2.3, 8.3], [14.1, 11.7, 9.8], tint(dark, -6), skip=("north",), paint={"south": px(lambda g: ([g.rect(4, y, g.w - 4, y + 1, tint(dark, -40)) for y in (3, 5)], g.rect(2, g.h - 5, 7, g.h - 2, (206, 206, 200))))})
    a.box([2.1, 3.1, 8.3], [13.9, 11.5, 8.5], (34, 38, 42), paint={"north": px(lambda g: [g.dot(x, y, (48, 54, 60)) for y in range(1, g.h - 1) for x in range(1, g.w - 1) if x + y in (5, 6, 7, 9)])}, skip=("south", "east", "west", "up", "down"), mat="flat")
    a.box([1.6, 11.3, 8.1], [14.4, 12, 9], dark)
    a.box([1.6, 2, 8.1], [14.4, 3.32, 9], dark, paint={"north": px(lambda g: (g.rect(9, 1, 16, 2, (201, 204, 210)), [g.dot(x, 1, (120, 124, 134)) for x in (18, 20)]))})
    a.box([1.6, 3.32, 8.1], [2.3, 11.3, 9], dark, skip=("up", "down")); a.box([13.7, 3.32, 8.1], [14.4, 11.3, 9], dark, skip=("up", "down"))
    a.save()
    a.model("item/viewsculk_flat_15", (0, 2, -2), display={"gui": {"rotation": [30, 225, 0], "scale": [0.68] * 3}, "firstperson_righthand": {"rotation": [0, 225, 0], "scale": [0.4] * 3}})


def keys(row, color, marks=None):
    """Paints one row of keys as somebody in front of them sees it: two pixels high, with the light on the top of every key and
    its front in the shade. The row is a list of widths in pixels, below zero for a gap."""
    def draw(g):
        x = 0
        for i, w in enumerate(row):
            c = marks.get(i, color) if marks else color
            for k in range(abs(w)):
                if w < 0: g.rect(x + k, 0, x + k + 1, g.h, tint(color, -120))
                else:
                    g.dot(x + k, 0, tint(c, 12 if k == 0 else -14 if k == w - 1 and w > 1 else 2))
                    for y in range(1, g.h): g.dot(x + k, y, tint(c, -40 if k < w - 1 or w == 1 else -58))
            x += abs(w)
        if x < g.w: g.rect(x, 0, g.w, g.h, tint(color, -120))
    return px(draw, True)


def keyboard():
    a = Atlas("dellslate_keyboard", 256, 8)
    light, dark = (226, 222, 206), (172, 169, 156)

    def top(g):
        g.rect(1, 0, 7, 1, tint(CASE, -30)); g.rect(1, 0, 3, 1, (62, 88, 140))                   # The badge
        for x in (32, 34, 36): g.dot(x, 1, (112, 168, 84)); g.dot(x, 0, tint(CASE, -50))          # Num, caps and scroll lock
        g.rect(0, g.h - 2, g.w, g.h - 1, tint(CASE, 10))
    # It is higher at the back, and stands on two feet there
    a.box([4.5, 0, 0.2], [15, 0.5, 4], tint(CASE, -10))
    a.box([4.5, 0.5, 0.35], [15, 0.75, 4], tint(CASE, -4), skip=("down",))
    a.box([4.5, 0.75, 3], [15, 0.95, 4], CASE, paint={"up": px(top, True)}, skip=("down",))
    a.box([4.75, 0.75, 0.45], [14.75, 0.78, 3], tint(CASE, -96), skip=("down",), mat="flat")
    d = lambda *places: {i: dark for i in places}
    rows = (([3, 2, 2, 16, 2, 2, 3, -1, 4, 2, 2], d(0, 1, 2, 4, 5, 6)),
            ([4, *[2] * 11, 4, -1, 2, 2, 2, 2], d(0, 12)),
            ([3, *[2] * 11, 5, -1, 2, 2, 2, 2], d(0, 12)),
            ([3, *[2] * 11, 5, -1, 2, 2, 2, 2], d(0, 12)),
            ([*[2] * 13, 4, -1, 2, 2, 2, 2], d(13, 15, 16, 17, 18)))
    for i, (row, marks) in enumerate(rows):
        a.box([4.9, 0.78, 0.5 + i * 0.5], [14.65, 1.0 + i * 0.05, 1.0 + i * 0.5], light, skip=("down",), paint={"up": keys(row, light, marks)}, mat="flat")
    a.box([4.9, 0.95, 3.2], [12.4, 1.2, 3.45], light, skip=("down",), paint={"up": px(lambda g: [g.dot(x, 0, tint((200, 74, 58) if x < 2 else dark if x // 8 % 2 else light, 0 if x % 2 == 0 else -46)) if x % 8 != 7 else g.dot(x, 0, tint(CASE, -80)) for x in range(g.w)], True)}, mat="flat")
    a.save()
    a.model("item/dellslate_keyboard", (-1.75, 7.3, 5.9), display={**big(1.05), "gui": {"rotation": [45, 205, 0], "scale": [1.15] * 3}})


def mouse():
    a = Atlas("dellslate_mouse", 128, 8)
    shell, lower = tint(CASE, 14), tint(CASE, -22)
    a.box([1.35, 0, 1.05], [3.05, 0.25, 3.8], lower)
    a.box([1.4, 0.25, 1.1], [3, 0.65, 3.75], shell, skip=("down",))
    # A round back for the palm in two steps, and two buttons with a gap between them that go down to the front
    a.box([1.5, 0.65, 1.2], [2.9, 0.9, 2.55], shell, skip=("down",))
    a.box([1.65, 0.9, 1.4], [2.75, 1.05, 2.4], tint(shell, 6), skip=("down",), paint={"up": px(lambda g: (g.rect(1, 3, 4, 4, (62, 88, 140)), g.dot(1, 3, (140, 164, 206))), True)})
    a.box([1.5, 0.65, 2.55], [2.9, 0.7, 3.65], (70, 68, 62), skip=("down",), mat="flat")
    for x0, x1 in ((1.5, 2.15), (2.25, 2.9)): a.box([x0, 0.65, 2.62], [x1, 0.84, 3.7], tint(shell, 8), skip=("down",))
    a.box([2.05, 0.15, 3.8], [2.35, 0.45, 4.1], (150, 147, 134)); a.box([2.1, 0.2, 4.1], [2.3, 0.4, 4.2], (120, 118, 108))
    a.save()
    a.model("item/dellslate_mouse", (5.8, 7.4, 5.6), display={**big(3.6), "gui": {"rotation": [40, 205, 0], "scale": [4] * 3}})


def laptop(name, GREY, KEY, NUB, LOGO, ENTER, ribbed=False):
    """Drawn shut and the right way up. The bottom is open where the parts go."""
    H = 2.8
    a = Atlas(f"{name}", 256, 4)
    line, dark = tint(GREY, -40), tint(GREY, -76)

    def deck(g):  # 28 by 21 pixels, drawn as somebody in front of it sees it. The hinge is at the top.
        for x in range(2, 12, 2): g.dot(x, 1, dark); g.dot(x + 1, 2, dark)                        # Speaker
        g.rect(1, 3, g.w - 1, 14, tint(GREY, -60))                                               # The keys lie in here.
        g.rect(1, 14, g.w - 1, 15, tint(GREY, 14))
        for x0, x1 in ((10, 13), (14, 17)): g.rect(x0, 15, x1, 16, tint(GREY, 40)); g.rect(x0, 16, x1, 17, tint(GREY, 8))
        g.rect(2, 18, 6, 19, LOGO)
        g.rect(22, 17, 26, 20, (214, 214, 208)); g.rect(22, 17, 26, 18, (62, 120, 190)); g.dot(23, 18, (120, 122, 126))   # The sticker that tells what is in it

    def back(f):  # com1 on the left, seen from behind
        for x, c, w in ((6, BLUE, 8), (16, BLUE, 8), (25, (90, 92, 100), 10)): plug(f, x, 1, c, w)
        for x, c in ((40, (138, 95, 192)), (48, (20, 22, 26))): f.small(lambda g, x=x, c=c: (g.rect(x // 2, 0, x // 2 + 2, 2, STEEL), g.dot(x // 2, 1, c), g.dot(x // 2 + 1, 1, tint(c, -40))))

    front = px(lambda g: g.rect(1, g.h - 1, g.w - 1, g.h, tint(GREY, -30)))
    side = px(lambda g: [g.rect(x, 1, x + 1, 3, dark) for x in range(3, 14, 2)])

    def drive(g):  # The slit for discs, in the right side
        g.rect(6, 0, 17, 3, tint(GREY, 10)); g.rect(7, 1, 16, 2, BLACK); g.dot(15, 2, (110, 160, 80)); g.dot(8, 2, line)

    a.box([1, 1.6, 2], [15, 1.8, 12.6], GREY, paint={"up": px(deck, True)})
    # Five rows of keys, the space bar in front
    soft = tint(KEY, -20)
    rows = (([2, 1, 2, 11, 2, 1, 2, 2, 2], {0: soft, 1: soft, 2: soft, 4: soft, 5: soft, 6: soft, 7: soft, 8: soft}), ([3, *[2] * 9, 4], {0: soft, 10: soft}), ([3, *[2] * 9, 4], {0: soft, 10: ENTER}),
            ([2, *[2] * 10, 3], {0: soft}), ([*[2] * 11, 3], {0: ENTER, 11: soft}))
    for i, (row, marks) in enumerate(rows): a.box([1.75, 1.8, 6.05 + i * 0.92], [14.25, 1.9, 6.97 + i * 0.92], KEY, paint={"up": keys(row, KEY, marks)}, skip=("down",), mat="flat")
    a.box([7.85, 1.9, 7.85], [8.15, 1.97, 8.15], NUB, skip=("down",))
    a.box([1, 0, 2], [15, 1.6, 2.6], GREY, paint={"north": front})
    a.box([1, 0, 12.2], [15, 1.6, 12.6], GREY, paint={"south": back})
    a.box([1, 0, 2.6], [2, 1.6, 12.2], GREY, paint={"west": px(drive)}, skip=("north", "south"))
    a.box([14, 0, 2.6], [15, 1.6, 12.2], GREY, paint={"east": side}, skip=("north", "south"))

    def under(p, q, color, **kw):
        """A box given for the laptop upside down."""
        a.box([16 - q[0], round(H - q[1], 3), p[2]], [16 - p[0], round(H - p[1], 3), q[2]], color, **kw)

    def traces(g):
        c, pad = (72, 144, 98), (188, 172, 128)
        for i in range(4): g.line([(6 + i, g.h - 1), (6 + i, 8 - i), (9 + i, 5 - i), (15, 5 - i)], c)
        for i in range(3): g.line([(16, 7 + i), (18 + i, 7 + i), (21 + i, 10 + i), (21 + i, g.h - 1)], c)
        for x, y in ((3, 2), (14, 9), (18, 3), (4, 7), (12, 1)): g.dot(x, y, pad)

    def plate(g):
        g.rect(2, 1, 9, 5, (224, 222, 212)); g.rect(2, 1, 9, 2, LOGO); g.rect(3, 3, 8, 4, (150, 150, 146)); g.rect(3, 4, 6, 5, INK)
    under([2, 1.2, 6], [14, 2.8, 6.6], GREY)
    under([2, 1.2, 2.6], [8.4, 2.8, 6], GREY, paint={"down": px(plate)})
    under([8.4, 1.2, 2.6], [14, 1.4, 6], (40, 42, 47))
    under([13.95, 1.2, 2.6], [14.2, 1.4, 6], (40, 42, 47))
    under([2, 1.2, 6.6], [14, 1.3, 12.2], (42, 104, 68), paint={"down": px(traces)}, mat="board")
    groove = px(lambda g: g.rect(0, 1, 1, g.h - 1, (30, 30, 34)))
    for z in (7.3, 9.7):
        under([2.3, 1.3, z - 0.1], [2.8, 2, z + 1.7], CREAM, paint={"down": groove})
        for d in (-0.1, 1.5): under([2.8, 1.3, z + d], [4, 1.5, z + d + 0.1], STEEL)
    under([7.2, 1.3, 8], [9, 1.6, 9.8], (92, 86, 98), paint={"down": px(lambda g: (g.rect(1, 1, g.w - 1, g.h - 1, GOLD), g.dot(1, 1, tint(GOLD, 40))))})
    for z in (10.4, 11.3): under([7.2, 1.3, z], [8.6, 1.45, z + 0.7], CHIP, paint={"down": px(lambda g: g.dot(0, 0, (110, 112, 120)))})
    under([9.4, 1.3, 7.2], [9.9, 1.9, 11.4], CHIP)
    for x, z in ((2, 3), (7.4, 3)): under([x + 0.2, 2.8, z - 0.2], [x + 1, 2.9, z + 0.6], CHIP)
    a.save_texture()
    a.model(f"block/{name}_base")

    s = Atlas(f"{name}_screen", 256, 4)

    def cover(g):  # Read from behind when it is open, so it is not turned.
        if ribbed:
            for y in range(5, g.h - 5, 2): g.rect(3, y, g.w - 3, y + 1, tint(GREY, -14))
        g.rect(0, g.h - 3, g.w, g.h - 2, line)
        g.rect(9, 7, 17, 10, tint(LOGO, -20)); g.rect(9, 7, 17, 8, tint(LOGO, 20)); g.rect(10, 8, 12, 9, WHITE); g.rect(13, 8, 16, 9, tint(LOGO, 90))

    def lcd(g):  # A flat screen that is off, with a soft light on it
        for y in range(g.h):
            for x in range(g.w):
                if x - y in (6, 7, 9): g.dot(x, y, (44, 50, 55))
    s.box([1, 2, 2], [15, 2.7, 12.4], GREY)
    s.box([1.3, 2.7, 2.3], [14.7, 2.8, 12.1], tint(GREY, 6), paint={"up": px(cover)}, skip=("down",))
    s.box([2.2, 1.99, 3.2], [13.8, 2, 10.6], (32, 36, 40), skip=("up", "north", "south", "east", "west"), paint={"down": px(lcd)}, mat="flat")
    s.box([1, 1.8, 2], [15, 2, 3.2], GREY, skip=("up",))
    s.box([1, 1.8, 10.6], [15, 2, 12.4], GREY, skip=("up",), paint={"down": px(lambda g: (g.rect(11, 1, 17, 2, LOGO), g.rect(12, 1, 14, 2, WHITE), [g.dot(x, 2, dark) for x in (4, 6, 21, 23)]))})
    s.box([1, 1.8, 3.2], [2.2, 2, 10.6], GREY, skip=("up", "north", "south"))
    s.box([13.8, 1.8, 3.2], [15, 2, 10.6], GREY, skip=("up", "north", "south"))
    for x in (2.6, 11.4): s.box([x, 1.7, 12.15], [x + 2, 2.3, 12.65], tint(GREY, -30))      # Hinges
    s.box([7.4, 1.95, 1.9], [8.6, 2.35, 2], tint(GREY, 40), skip=("south",))                 # The catch
    for x in (1.6, 14): s.box([x, 1.74, 2.3], [x + 0.4, 1.8, 2.7], (40, 40, 44), skip=("up",))   # Rubber
    s.save_texture()
    s.model(f"block/{name}_screen")

    c = Atlas(f"{name}_cover", 128, 4)

    def ribs(g):
        for x in range(4, g.w - 4, 2): g.rect(x, 4, x + 1, g.h - 2, dark)
        g.rect(g.w // 2 - 2, 1, g.w // 2 + 2, 2, line); g.rect(g.w // 2 - 2, 2, g.w // 2 + 2, 3, tint(GREY, 24))

    c.box([2.02, 2.5, 6.62], [13.98, 2.8, 12.18], tint(GREY, 8), paint={"up": px(ribs), "down": lambda f: f.rect(1, 1, f.w - 1, f.h - 1, (150, 154, 160))})
    c.save_texture()
    c.model(f"block/{name}_cover")

    live_item(name, f"atrf:block/{name}", (1, 0, 2), (15, 12, 14.5), (25, 215, 0))
    write(ASSETS / f"models/block/{name}.json", {"textures": {"particle": f"atrf:block/{name}"}})
    write(ASSETS / f"blockstates/{name}.json", {"variants": {"": {"model": f"atrf:block/{name}"}}})


def desk():
    parts = []
    for model, when in (*((f"{c}_case", {"case": "true", "chassis": c}) for c in ("dellslate_433d", "blockway_p5", "chestec_pallet", "chestec_crate", "chestec_shulker", "chestec_stack", "netherserver_lc", "ultra_petal")),
                        ("dellslate_keyboard", {"keyboard": "true"}), ("dellslate_mouse", {"mouse": "true"})):
        for f, y in FACINGS:
            parts.append({"when": {"facing": f, **when}, "apply": {"model": f"atrf:block/{model}", **({"y": y} if y else {})}})
    write(ASSETS / "blockstates/desk.json", {"multipart": parts})


def part(name, size, scale, draw, texture=256):
    """A part in the middle of its space. Draw gets a function that adds boxes measured from the corner of the part."""
    a = Atlas(name, texture, 8)
    o = [8 - v / 2 for v in size]

    def box(p, q, *args, turn=None, **kw):
        a.box([o[i] + p[i] for i in range(3)], [o[i] + q[i] for i in range(3)], *args, **kw,
              turn=turn and (turn[0], turn[1], [round(o[i] + turn[2][i], 3) for i in range(3)]))
    draw(box)
    a.save_texture()
    a.model(f"item/{name}", display=big(scale))


def chip(box, side, x, y, z, w, h, color=CHIP, high=0.14):
    """A chip with silver legs. Side is "east" on an upright card and "up" on a flat board."""
    def legs(g):
        """A row of legs with shadow between them: along the two long sides, or all around a big square chip."""
        square = min(g.w, g.h) > 6 and abs(g.w - g.h) < 3
        for i in range(g.w):
            for j in range(g.h):
                ends, sides = j in (0, g.h - 1) and 0 < i < g.w - 1, i in (0, g.w - 1) and 0 < j < g.h - 1
                leg = ends or sides if square else sides if g.h >= g.w else ends
                g.dot(i, j, (164, 168, 177) if leg and (i + j) % 2 else (104, 107, 116) if leg else None)

    def top(g):  # A dot where the first leg is, and the print of the maker
        g.dot(0, 0, tint(color, 44))
        if g.w > 3 and g.h > 3:
            g.rect(1, g.h // 2 - 1, g.w - 1, g.h // 2, tint(color, 60)); g.rect(1, g.h // 2 + 1, g.w - 2, g.h // 2 + 2, tint(color, 34))
    if side == "east":
        box([x, y - 0.24, z - 0.24], [x + 0.03, y + h + 0.24, z + w + 0.24], color, paint={"east": px(legs)}, skip=("west", "north", "south", "up", "down"))
        box([x, y, z], [x + high, y + h, z + w], color, paint={"east": px(top)}, skip=("west",))
    elif side == "up":
        box([x - 0.24, y, z - 0.24], [x + w + 0.24, y + 0.03, z + h + 0.24], color, paint={"up": px(legs)}, skip=("down", "north", "south", "east", "west"))
        box([x, y, z], [x + w, y + high, z + h], color, paint={"up": px(top, True)}, skip=("down",))


def can(box, x, y, z, r, tall, color=(44, 74, 150)):
    """A capacitor that stands on a flat board: a sleeve with a stripe for minus, and a bare top with a cross pressed into it."""
    sleeve = lambda f: f.rect(f.w - 2, 0, f.w, f.h, tint(color, 60))
    box([x - r, y, z - r], [x + r, y + tall, z + r], color, paint={"up": lambda f: (f.rect(0, 0, f.w, f.h, SILVER), f.rect(0, f.h // 2, f.w, f.h, tint(SILVER, -26))), "north": sleeve, "west": sleeve}, skip=("down",))


def fan(g, cx, cy, r, hub, blade=(74, 77, 86), back=(24, 25, 30)):
    """Five blades that lean, in a dark round hole. Counted in pixels."""
    import math
    for y in range(g.h):
        for x in range(g.w):
            dx, dy = x + 0.5 - cx, y + 0.5 - cy
            d = (dx * dx + dy * dy) ** 0.5
            if d > r: continue
            turn = (math.atan2(dy, dx) / math.tau * 5 + d / r * 0.7) % 1
            c = tint(hub, 18) if d < r * 0.34 and dx + dy < 0 else hub if d < r * 0.34 else tint(blade, 16) if turn < 0.3 else blade if turn < 0.62 else back
            g.dot(x, y, c)


def rotor(f, cx, cy, r, frame, blades, hub):
    """A fan in a painter that counts in dots."""
    f.small(lambda g: fan(g, cx / 2, cy / 2, r / 2, hub, blades))


FAN_WIRES = ((190, 50, 42), (34, 34, 38))


def parts():
    # -------------------------------------------------------------- processors
    def cpu(color, sink=None, fins=0, pins=0, hub=None, print_=None, lid=None):
        """Ceramic on a bed of pins. On top the print of the maker, or a heat sink of fins or of pins, some with a fan on it."""
        def draw(box):
            legs = px(lambda g: [g.rect(x, 0, x + 1, g.h, None if x % 2 else GOLD) for x in range(g.w)])
            field = px(lambda g: [g.dot(x, y, GOLD) for x in range(1, g.w - 1) for y in range(1, g.h - 1) if (x + y) % 2 and not (4 < x < g.w - 5 and 4 < y < g.h - 5)])
            box([0.25, 0, 0.25], [2.95, 0.25, 2.95], tint(GOLD, -30), paint={k: legs for k in ("north", "south", "east", "west")}, skip=("up", "down"), mat="flat")

            def top(g):
                g.dot(0, 0, None); g.dot(1, 0, GOLD); g.dot(0, 1, GOLD)  # The corner that shows which way around it goes
                if print_: print_(g)
            box([0, 0.25, 0], [3.2, 0.6, 3.2], color, paint={"down": field, "up": px(top)})
            if lid: box([0.7, 0.6, 0.7], [2.5, 0.7, 2.5], lid, skip=("down",), mat="metal")
            if not sink: return
            high = 1.2 if hub else 1.6
            box([0.1, 0.6, 0.1], [3.1, 0.8, 3.1], tint(sink, -16), skip=("down",), mat="flat")
            if fins:
                step = 2.75 / (fins - 1)
                for i in range(fins): box([0.1, 0.8, 0.1 + i * step], [3.1, high, 0.35 + i * step], sink, skip=("down",))
            if pins:
                step, thick = 2.6 / (pins - 1), 0.4
                for i in range(pins):
                    for k in range(pins): box([0.1 + i * step, 0.8, 0.1 + k * step], [0.1 + i * step + thick, high, 0.1 + k * step + thick], sink, skip=("down",))
            if hub:
                frame = (46, 47, 53)

                def blow(g):
                    fan(g, g.w / 2, g.h / 2, g.w / 2 - 0.4, hub)
                    for x in (0, g.w - 1):
                        for y in (0, g.h - 1): g.dot(x, y, (150, 154, 160))  # Screws
                box([0.1, 1.2, 0.1], [3.1, 1.6, 3.1], frame, paint={"up": px(blow)})
                for i, c in enumerate(FAN_WIRES): box([3.1, 1.25, 2.3 + i * 0.25], [3.25, 1.4, 2.5 + i * 0.25], c); box([3.2, 0.3, 2.3 + i * 0.25], [3.35, 1.4, 2.5 + i * 0.25], c)
            else:  # A spring that holds it down, hooked under the ceramic on both sides
                middle = 1.35 if fins % 2 == 0 and fins else 1.45
                for x in (-0.12, 3.08): box([x, 0.3, middle], [x + 0.24, high - 0.2, middle + 0.4], SILVER)
                box([0.12, 0.8, middle], [3.08, 0.95, middle + 0.4], SILVER, skip=("down",))
        return draw

    def mark(words, ink, more):
        """Three letters as they are printed on ceramic, with lines of small print."""
        def draw(g):
            g = g.turned()
            g.letters(1, 2, words, ink)
            for y, w in more: g.rect(1, y, 1 + w, y + 1, tint(ink, -70))
        return draw

    alu, black, purple_grey, tan = (186, 190, 198), (52, 54, 61), (112, 105, 118), (168, 152, 116)
    shard, obelisk = (74, 58, 98), (54, 46, 72)
    for name, draw in {"inblock_i486sx_25": cpu((126, 120, 128), print_=mark("486", (226, 224, 218), ((9, 7), (11, 4)))),
                       "inblock_i486dx_33": cpu(purple_grey, lid=GOLD),
                       "inblock_i486dx2_66": cpu(purple_grey, black, pins=5),
                       "inblock_i486dx4_100": cpu(purple_grey, (66, 92, 140), fins=5),
                       "ocs_shard_dx4_100": cpu(shard, (112, 92, 148), pins=4),
                       "ocs_shard_5x_133": cpu(shard, black, pins=4, hub=(186, 140, 246)),
                       "inblock_pentablock_75": cpu(tan, alu, fins=4),
                       "inblock_pentablock_100": cpu(tan, black, fins=6),
                       "inblock_pentablock_133": cpu(tan, alu, fins=5, hub=(66, 124, 206)),
                       "cyrock_6b86_166": cpu((78, 62, 104), (128, 96, 176), pins=4),
                       "ocs_obelisk_100": cpu(obelisk, (84, 88, 98), fins=5),
                       "inblock_pentablock_pro_200": cpu((206, 180, 108), alu, pins=5, hub=GOLD),
                       "inblock_pentablock_mmx_233": cpu((40, 70, 58), alu, fins=6, hub=(226, 178, 48)),
                       "ocs_obelisk_k6_300": cpu(obelisk, (112, 92, 148), fins=5, hub=(230, 120, 60)),
                       "ocs_obelisk_mp_266": cpu((40, 36, 54), (84, 88, 98), pins=5, hub=(150, 84, 230)),
                       "inblock_pentablock_zeon_400": cpu((36, 46, 60), (196, 164, 84), fins=6, hub=(90, 170, 240))}.items():
        part(name, (3.2, 1.6, 3.2), 3.6, draw)

    # -------------------------------------------------------------- memory
    def contacts(axis=0):
        """Gold fingers with a gap between them, on an edge that goes into a socket."""
        return px(lambda g: [g.dot(x, y, tint(GOLD, -88) if (x, y)[axis] % 2 else tint(GOLD, 16) if y == 0 else GOLD) for x in range(g.w) for y in range(g.h)])

    def ram(color, chips, tag, wide=False):
        """A row of chips on both sides, tiny capacitors under them, and a paper with a bar code over two of them."""
        def draw(box):
            def front(g):
                for x in range(1, g.w - 1, 2): g.dot(x, g.h - 1, (196, 176, 140))
                for x in (0, g.w - 1): g.dot(x, 1, None)  # Holes for the clips
            box([0, 0.25, 0.18], [3.8, 1.8, 0.32], color, paint={"north": px(front), "south": px(front)}, mat="board")
            for x0, x1 in ((0.15, 1.65), (1.9, 3.65)): box([x0, 0, 0.19], [x1, 0.25, 0.31], GOLD, paint={"north": contacts(), "south": contacts()}, mat="flat")
            step = 3.5 / chips
            for z0, z1, side in ((0.05, 0.18, "north"), (0.32, 0.45, "south")):
                def face(g):
                    if chips < 7:  # Wide enough to see the legs above and below
                        for x in range(g.w):
                            for y in (0, g.h - 1): g.dot(x, y, (146, 150, 158) if x % 2 == 0 else (98, 101, 109))
                    elif g.w > 2: g.rect(1, 2, g.w - 1, 3, tint(CHIP, 46))
                    g.dot(0, 1, tint(CHIP, 40))
                for i in range(chips):
                    x = 0.15 + i * step + step * 0.12
                    box([x, 0.65, z0], [x + max(0.25, step * 0.76), 1.62, z1], CHIP, paint={side: px(face)}, skip=("south" if side == "north" else "north",))

            def paper(g):
                g.rect(0, 0, g.w, 1, tag)
                g.rect(1, g.h - 2, g.w - 1, g.h - 1, (150, 150, 150))
            at = 2.2
            box([at, 0.85, 0.01], [at + 1.25, 1.5, 0.05], (236, 234, 226), paint={"north": px(paper)}, skip=("south",), mat="flat")
            box([at, 0.85, 0.45], [at + 1.25, 1.5, 0.49], (236, 234, 226), paint={"south": px(paper)}, skip=("north",), mat="flat")
        return draw

    red, blue, yellow = (172, 54, 46), (46, 92, 168), (242, 211, 74)
    size = {16: (212, 60, 48), 32: (60, 130, 220), 64: (78, 160, 92), 128: GOLD, 256: (146, 98, 200)}  # The same color for the same size, whoever made it
    for name, color, chips, tag in (("kingstone_16", red, 4, size[16]), ("kingstone_32", red, 6, size[32]), ("kingstone_64", red, 8, size[64]), ("kingstone_ecc_128", (124, 34, 62), 9, size[128]),
                                    ("minecron_64", blue, 8, size[64]), ("minecron_ecc_256", (34, 64, 118), 9, size[256]), ("corsalt_128", (112, 36, 32), 7, size[128])):
        part(name, (3.8, 1.8, 0.5), 3.4, ram(color, chips, tag))

    def slim(color, chips, tag):
        def draw(box):
            box([0, 0.1, 0], [3.6, 0.22, 1.36], color, paint={"up": px(lambda g: [g.dot(x, g.h - 1, (196, 176, 140)) for x in range(1, g.w - 1, 2)])}, mat="board")
            for x0, x1 in ((0.1, 1.2), (1.45, 3.5)): box([x0, 0.11, 1.36], [x1, 0.21, 1.6], GOLD, paint={"up": contacts(), "down": contacts()}, mat="flat")
            step = 3.4 / chips
            for i in range(chips): chip(box, "up", 0.2 + i * step, 0.22, 0.3, step * 0.72, 0.76, high=0.16)
            box([0.35, 0.38, 0.3], [1.6, 0.4, 1.0], (236, 234, 226), paint={"up": lambda f: (f.rect(0, 0, f.w, 2, tag), f.rect(0, f.h - 2, f.w - 2, f.h, (120, 120, 124)))}, skip=("down",), mat="flat")
        return draw

    part("kingstone_slim_16", (3.6, 0.4, 1.6), 3.6, slim(red, 2, size[16]))
    part("minecron_slim_32", (3.6, 0.4, 1.6), 3.6, slim(blue, 3, size[32]))
    part("minecron_slim_64", (3.6, 0.4, 1.6), 3.6, slim((34, 64, 118), 4, size[64]))

    # -------------------------------------------------------------- hard disks
    def disk(color, style, wide=3.4, tall=1.4, shell=(186, 190, 197)):
        """A cast body with a pressed cover on it, the electronics below, and the plugs at the back."""
        cast, slim_ = (132, 136, 144), tall < 1

        def label(g):
            """What every maker prints: the logo, a table with numbers, and a bar code."""
            paper, grey = (234, 232, 224), (172, 172, 170)
            bars = lambda x0, x1, y0, y1: [g.rect(x, y0, x + 1, y1, INK) for x in range(x0, x1) if x * 5 % 7 < 4]
            w, h = g.w, g.h
            if style == 0:    # A band across the top
                g.rect(0, 0, w, h, paper); g.rect(0, 0, w, 3, color); g.rect(1, 1, 4, 2, WHITE)
                for y in (4, 6): g.rect(1, y, w - 1 - y % 4, y + 1, grey)
                bars(1, w - 1, h - 2, h)
            elif style == 1:  # A colored half with a round logo
                g.rect(0, 0, w, h, paper); g.rect(0, 0, 4, h, color); g.rect(1, 1, 3, 3, WHITE)
                for y in range(1, h - 3, 2): g.rect(5, y, w - 1 - y % 3, y + 1, grey)
                bars(5, w - 1, h - 2, h)
            elif style == 2:  # Dark, with a stripe
                g.rect(0, 0, w, h, (44, 45, 51)); g.rect(0, h - 4, w, h - 3, color); g.rect(1, 1, 6, 3, color); g.rect(7, 1, w - 1, 2, grey)
                g.rect(1, h - 2, w - 1, h - 1, grey)
            else:             # All in color, with a white field
                g.rect(0, 0, w, h, color); g.rect(1, 1, w - 1, 2, tint(color, 60)); g.rect(1, 4, w - 1, h - 1, paper)
                for y in range(5, h - 2, 2): g.rect(2, y, w - 3, y + 1, grey)

        def draw(box):
            mid = (wide - 3.4) / 2
            holes = px(lambda g: [g.dot(x, g.h - 2 if g.h > 2 else 0, (58, 60, 66)) for x in (2, g.w // 2, g.w - 3)])
            green = (42, 98, 64)
            under = px(lambda g: (g.rect(3, 4, 7, 8, CHIP), g.rect(8, 9, 11, 12, CHIP), g.rect(3, 11, 6, 13, CHIP), [g.dot(x, y, (196, 176, 140)) for x, y in ((8, 5), (9, 5), (8, 7), (2, 9), (4, 9), (10, 14))]))
            box([0.2, 0, 0.3], [wide - 0.2, 0.25, 4.2], green, paint={"down": under}, mat="board")
            box([0, 0.25, 0], [wide, tall - 0.25, 4.4], cast, paint={"east": holes, "west": holes}, mat="metal")

            def cover(g):
                for x in (0, g.w - 1):
                    for y in (1, g.h // 2, g.h - 2): g.dot(x, y, (96, 100, 108))      # Screws
                if not slim_: g.dot(g.w // 2, 0, (96, 100, 108)); g.dot(g.w // 2, g.h - 1, (96, 100, 108))
            box([0.08, tall - 0.25, 0.08], [wide - 0.08, tall - 0.08, 4.32], shell, paint={"up": px(cover)}, skip=("down",), mat="metal")
            # The cover bulges over the plates
            box([0.35, tall - 0.08, 0.4], [wide - 0.35, tall - 0.02, 4], tint(shell, 6), skip=("down",), mat="metal")
            z0, z1 = ((0.75, 3.25), (0.75, 3.25), (1, 3.5), (0.75, 3.75))[style]
            box([0.55, tall - 0.02, z0], [wide - 0.55, tall, z1], WHITE, paint={"up": px(label, True)}, skip=("down", "north", "south", "east", "west"), mat="flat")
            pins = px(lambda g: [g.dot(x, y, tint(GOLD, -44)) for x in range(0, g.w, 2) for y in range(g.h) if y != 1])
            box([0.35 + mid, 0.02, 4.2], [2.05 + mid, 0.5, 4.5], CHIP, paint={"south": pins}, skip=("north",))
            jumpers = px(lambda g: [g.dot(x, y, GOLD) for x in range(g.w) for y in range(g.h) if x != 1])
            if not slim_: box([2.12 + mid, 0.12, 4.2], [2.4 + mid, 0.4, 4.42], CHIP, paint={"south": jumpers}, skip=("north",))
            power = px(lambda g: [g.dot(x, g.h // 2, (90, 90, 96)) for x in range(g.w)])
            box([2.45 + mid, 0.02, 4.2], [3.2 + mid, 0.5, 4.5], (232, 230, 220), paint={"south": power}, skip=("north",))
        return draw

    moss, sky, sea, navy = (96, 124, 108), (74, 140, 196), (44, 150, 112), (52, 84, 160)
    fern, pine, dark = (84, 172, 122), (30, 104, 84), (70, 73, 81)
    for name, color, style, shell in (("seagravel_rock_40", moss, 0, None), ("seagravel_boulder_170", sea, 0, None), ("western_diggital_cavern_80", sky, 1, dark), ("western_diggital_quarry_500", navy, 1, dark),
                                      ("maxtorch_lantern_250", fern, 2, None), ("maxtorch_beacon_800", (120, 196, 96), 2, dark), ("quantumine_bigboot_340", pine, 3, None)):
        part(name, (3.4, 1.4, 4.4), 3, disk(color, style, shell=shell or (186, 190, 197)))
    for name, color, style, shell in (("maxtorch_candle_200", (150, 190, 84), 2, None), ("seagravel_pebble_40", (74, 140, 132), 0, None), ("western_diggital_burrow_120", (72, 158, 146), 1, dark)):
        part(name, (3.2, 0.9, 4.4), 3, disk(color, style, 3.2, 0.9, shell or (186, 190, 197)))

    # -------------------------------------------------------------- cards
    def card(color, chips, sockets, sink=None, extra=None, slots=((0.4, 1.1), (1.3, 3))):
        """Chips are places along the card, height, width and height. Sockets are what sticks out of the back."""
        line, pad = tint(color, 24), (188, 172, 128)
        H = 2.3

        def at(g, z, y): return round(z * 4), round((H - y) * 4)

        def traces(g):
            """Bundles of wires, from the gold edge up to the chips and from one chip to the next, with bends of 45 degrees."""
            big_ = max(chips, key=lambda c: c[2] * c[3])
            bx, by = at(g, big_[0] + big_[2] / 2, big_[1])
            for i, (z0, z1) in enumerate(slots):
                x0, _ = at(g, z0, 0); x1, _ = at(g, z1, 0)
                for x in range(x0 + i, x1, 2):
                    goal = max(bx - 2, min(bx + 2, x)); n = min(abs(x - goal), max(0, g.h - 2 - by))
                    side = 1 if goal > x else -1
                    g.line([(x, g.h - 1), (x, by + n), (x + side * n, by)], line)
            for c in chips:
                if c is big_: continue
                x, y = at(g, c[0], c[1] + c[3] / 2)
                for k in (0, 2): g.line([(min(x, bx), y + k), (max(x, bx), y + k)], line)

        def solder(g):
            """The other side shows where everything is soldered on."""
            traces(g)
            for z, y, w, h in chips:
                x0, y1 = at(g, z, y); x1, y0 = at(g, z + w, y + h)
                for x in range(x0, x1 + 1, 2): g.dot(x, y0 - 1, pad); g.dot(x, y1, pad)
            for y in (1, 3): g.dot(g.w - 2, y, pad)

        mirrored = lambda draw: lambda g: draw(flip(g))

        def flip(g):
            f = Face(g.img, g.x, g.y, g.w, g.h)
            f.dot = lambda x, y, c: g.dot(g.w - 1 - int(x), y, c)
            return f

        def draw(box):
            box([0.1, 0.3, 0], [0.24, H, 3.75], color, paint={"east": px(mirrored(traces)), "west": px(solder)}, mat="board")
            box([0.1, 0.75, 3.75], [0.24, H, 4.2], color, mat="board")
            for z0, z1 in slots: box([0.11, 0, z0], [0.23, 0.3, z1], GOLD, paint={"east": contacts(), "west": contacts()}, mat="flat")
            for z, y, w, h in chips: chip(box, "east", 0.24, y, z, w, h)
            if sink:
                z, y, s, metal, hub = sink
                box([0.38, y, z], [0.46, y + s, z + s], tint(metal, -20), skip=("west",), mat="flat")
                if hub:
                    box([0.46, y, z], [0.64, y + s, z + s], (46, 47, 53), paint={"east": px(lambda g: fan(g, g.w / 2, g.h / 2, g.w / 2 - 0.4, hub))}, skip=("west",))
                    for i, c in enumerate(FAN_WIRES): box([0.3, y + s, z + 0.2 + i * 0.25], [0.45, min(y + s + 0.3, 2.28), z + 0.4 + i * 0.25], c)
                else:
                    n = max(3, round(s * 2.2))
                    for i in range(n): box([0.46, y, z + i * (s - 0.25) / (n - 1)], [0.7, y + s, z + 0.25 + i * (s - 0.25) / (n - 1)], metal, skip=("west",))
            if extra: extra(box)
            # The metal that is screwed to the case
            box([0, 0.2, 4.2], [0.4, 2.5, 4.28], SILVER)
            box([0.05, 2.42, 3.9], [0.4, 2.5, 4.2], SILVER, paint={"up": px(lambda g: g.dot(0, 0, (90, 94, 100)))})
            for y0, y1, z, inner, shell in sockets:
                if inner in (BLUE, (66, 68, 76)):  # A picture socket: a colored block with holes in a metal shell, between two nuts
                    holes = px(lambda g: [g.dot(x, y, tint(inner, -52 if (x + y) % 2 else 24)) for x in range(g.w) for y in range(g.h)])
                    box([0.05, y0 + 0.12, 4.28], [0.37, y1 - 0.12, z - 0.35], SILVER, skip=("north",))
                    box([0.09, y0 + 0.17, z - 0.35], [0.33, y1 - 0.17, z - 0.3], inner, paint={"south": holes}, skip=("north",))
                    for y in (y0 - 0.08, y1 - 0.08): box([0.13, y, 4.28], [0.3, y + 0.16, 4.45], METAL, skip=("north",))
                else:
                    hole = px(lambda g: g.rect(0 if g.w < 3 else 1, 1 if g.h > 2 else 0, g.w if g.w < 3 else g.w - 1, g.h - (1 if g.h > 1 else 0), inner))
                    box([0.02, y0, 4.28], [0.38, y1, z], shell, paint={"south": hole}, skip=("north",))
        return draw

    def caps(*places):
        """Capacitors that lie out from the card, with their bare tops towards you."""
        def draw(box):
            for z, y in places: box([0.24, y, z], [0.6, y + 0.25, z + 0.25], (44, 66, 122), paint={"east": lambda f: f.rect(0, 0, f.w, f.h, SILVER)}, skip=("west",))
        return draw

    def smd(*places):
        """Tiny things without wires: brown ones hold a charge, black ones resist."""
        def draw(box):
            for i, (z, y) in enumerate(places): box([0.24, y, z], [0.3, y + 0.25, z + 0.25], (184, 156, 112) if i % 3 else (60, 60, 66), skip=("west",), mat="flat")
        return draw

    crystal = lambda z, y: lambda box: box([0.24, y, z], [0.4, y + 0.25, z + 0.6], SILVER, skip=("west",))
    both = lambda *draws: lambda box: [d(box) for d in draws]
    vga = lambda inner: [(1.35, 2.15, 4.9, inner, METAL)]
    slab = (0.4, 2.5, 4.5)
    memory = lambda z, rows=(1.45, 0.6): [(z + i * 0.75, y, 0.4, 0.55) for i in range(2) for y in rows]
    isa, vlb, agp = ((0.4, 1.6), (1.8, 3)), ((0.3, 2), (2.2, 3.3)), ((1, 1.9), (2.1, 3.2))
    alu = (186, 190, 198)
    part("ocs_flint_mga", slab, 3, card((156, 128, 72), [(0.4, 1.45, 0.75, 0.5), (1.5, 1.45, 0.75, 0.5), (2.6, 1.45, 0.75, 0.5), (0.5, 0.6, 1.25, 0.5)], vga((66, 68, 76)), slots=isa, extra=both(crystal(2.2, 0.7), smd((3.1, 0.7), (3.4, 0.7)))))
    part("ocs_basalt_vga", slab, 3, card((84, 62, 124), [(0.4, 0.65, 1.2, 1.2), *memory(2.2)], vga(BLUE), slots=isa, extra=both(crystal(0.6, 2.02), smd((1.8, 1.7), (1.8, 0.6), (3.5, 0.9)))))
    part("ocs_gravel_1m", slab, 3, card((98, 80, 136), [(0.5, 0.75, 1, 1), *memory(2.1, (0.6,)), (2.2, 1.6, 1.1, 0.35)], vga(BLUE), extra=both(caps((3.5, 1.9)), smd((1.7, 1.8), (1.7, 0.6), (1.7, 1.4)))))
    part("ocs_obsidian_3d", slab, 3, card((52, 44, 70), [(0.4, 0.6, 1.4, 1.4), *memory(2.4)], vga(BLUE), sink=(0.5, 0.7, 1.2, (108, 84, 152), None), slots=agp, extra=caps((2, 2), (3.7, 0.95))))
    part("mvidibloc_prism_2m", slab, 3, card((44, 112, 66), [(0.4, 0.6, 1.3, 1.3), *memory(2.3)], vga(BLUE), sink=(0.55, 0.75, 1, alu, None), extra=both(caps((1.95, 1.9)), smd((1.95, 0.6), (1.95, 0.9)))))
    part("mvidibloc_rivet", slab, 3, card((40, 98, 60), [(0.3, 0.5, 1.6, 1.6), *memory(2.4)], vga(BLUE), sink=(0.35, 0.5, 1.6, (110, 114, 122), (150, 220, 60)), slots=agp, extra=caps((2.1, 2.0), (3.7, 0.95))))
    part("mvidibloc_tnt", slab, 3, card((36, 78, 52), [(0.3, 0.45, 1.75, 1.75), *memory(2.5)], vga(BLUE), sink=(0.3, 0.4, 1.8, (60, 62, 70), (196, 62, 48)), slots=agp, extra=caps((2.2, 2.0), (3.75, 0.95), (3.75, 1.3))))
    part("tridentite_9000", slab, 3, card((76, 60, 112), [(0.45, 0.65, 1.3, 1.05), *memory(2.3)], vga(BLUE), slots=vlb, extra=both(crystal(0.6, 1.95), smd((2, 0.6), (2, 1.9), (3.7, 1.0)))))
    part("matrocks_millstone", slab, 3, card((44, 106, 62), [(0.3, 0.55, 1.5, 1.5), *memory(2.3)], vga(BLUE), sink=(0.5, 0.75, 1.1, alu, None), extra=both(crystal(1.95, 2.02), caps((3.75, 1), (3.75, 1.35)))))
    part("blaze_voodrock", slab, 3, card((38, 88, 54), [(0.3, 0.55, 0.85, 0.75), (0.3, 1.5, 0.85, 0.55), *memory(1.5), (3, 0.6, 0.6, 0.75)], [(1.5, 2.25, 4.9, BLUE, METAL), (0.5, 1.25, 4.9, BLUE, METAL)],
                                          sink=(2.95, 1.45, 0.75, (124, 176, 70), None), extra=smd((3.75, 1.0), (3.75, 1.4))))

    # A socket for a network cable, and small ones for the phone
    lan = [(1.45, 2.2, 4.8, INK, SILVER)]
    phones = [(1.6, 2.1, 4.7, INK, CREAM), (0.9, 1.4, 4.7, INK, (110, 112, 120))]
    teal, deep = (52, 106, 114), (42, 86, 96)
    lamps = lambda box: [box([0.08, y, 4.28], [0.33, y + 0.25, 4.36], c, skip=("north",)) for y, c in ((1.0, (120, 220, 100)), (0.65, (250, 180, 60)))]
    magnet = lambda z, y: lambda box: box([0.24, y, z], [0.56, y + 0.5, z + 0.75], (40, 42, 48), paint={"east": px(lambda g: g.rect(0, 0, g.w, 1, tint(CHIP, 30)))}, skip=("west",))
    socket_ = lambda z, y: lambda box: box([0.24, y, z], [0.4, y + 0.5, z + 1], (116, 104, 92), paint={"east": px(lambda g: (g.rect(1, 0, g.w, g.h, (44, 44, 50)), g.dot(1, 0, SILVER)))}, skip=("west",))  # For a chip that starts the computer over the network
    part("cobble_etherstone", slab, 3, card(teal, [(0.6, 0.75, 1, 1)], lan, slots=isa, extra=both(crystal(2, 2.0), magnet(3, 1.4), socket_(2, 0.7), lamps, smd((1.9, 1.5), (2.2, 1.5)))))
    part("cobble_etherstone_xl", slab, 3, card(teal, [(0.4, 0.55, 1.3, 1.3), (2.1, 0.65, 0.65, 0.65)], lan, sink=(0.55, 0.7, 1, alu, None), extra=both(crystal(2.1, 1.85), magnet(3, 1.4), caps((3.4, 0.9)), lamps)))
    part("golem_ironlink", slab, 3, card(deep, [(0.4, 0.55, 1.3, 1.3), (2.1, 1.5, 0.45, 0.55)], lan, sink=(0.55, 0.7, 1, (120, 124, 132), None), extra=both(socket_(2, 0.65), magnet(3, 1.4), crystal(3.3, 0.85), lamps)))
    part("realtuff_8029", slab, 3, card((66, 122, 124), [(0.9, 0.75, 0.9, 0.9)], lan, extra=both(crystal(2.1, 1.9), magnet(3, 1.4), smd((2.1, 1.2), (2.4, 1.2), (2.1, 0.8), (0.4, 1)), lamps)))

    def speaker(z=2.8, y=0.7):
        """The little speaker that sings while it dials."""
        def face(g):
            g.disk(g.w / 2, g.h / 2, g.w / 2, (62, 64, 71)); g.rect(g.w // 2 - 1, g.h // 2 - 1, g.w // 2 + 1, g.h // 2 + 1, (18, 18, 22)); g.dot(0, 0, None); g.dot(g.w - 1, 0, None); g.dot(0, g.h - 1, None); g.dot(g.w - 1, g.h - 1, None)
        return lambda box: (box([0.24, y + 0.12, z + 0.12], [0.6, y + 0.88, z + 0.88], CHIP, skip=("west",)), box([0.61, y, z], [0.62, y + 1, z + 1], CHIP, paint={"east": px(face)}, skip=("west", "up", "down", "north", "south"), mat="flat"))
    relay = lambda z, y, c: lambda box: box([0.24, y, z], [0.7, y + 0.5, z + 0.75], c, paint={"east": px(lambda g: g.rect(0, g.h - 1, g.w - 1, g.h, tint(c, 50)))}, skip=("west",))
    part("cobble_dialstone", slab, 3, card(teal, [(0.5, 0.65, 0.95, 0.95), (1.8, 0.7, 0.6, 0.6)], phones, slots=isa, extra=both(speaker(), relay(1.7, 1.7, (226, 222, 208)), relay(3, 1.8, (52, 54, 60)), caps((2.6, 1.95)))))
    part("cobble_dialstone_2400", slab, 3, card(teal, [(0.4, 0.6, 0.65, 0.9), (1.3, 0.6, 0.65, 0.9), (2.1, 0.6, 0.4, 0.9)], phones, slots=isa, extra=both(speaker(), crystal(0.5, 1.9), relay(1.5, 1.75, (226, 222, 208)), caps((2.5, 1.9), (2.9, 1.9), (3.3, 1.9)))))
    part("golem_courier", slab, 3, card(deep, [(0.4, 0.55, 1.2, 1.2), (2, 0.65, 0.5, 0.7)], phones, slots=isa, extra=both(speaker(), relay(1.8, 1.75, (150, 58, 46)), relay(2.8, 1.8, (150, 58, 46)), caps((3.7, 1.9)))))
    part("golem_courier_56k", slab, 3, card(deep, [(0.4, 0.55, 1.3, 1.3), (2, 0.65, 0.5, 0.7)], phones, sink=(0.55, 0.7, 1, alu, None), extra=both(speaker(), relay(2, 1.75, (62, 96, 146)), caps((3, 1.9), (3.35, 1.9), (3.7, 1.9)))))

    # Sockets with a color for every use, and a wide one for a joystick
    jacks = [(2.0, 2.25, 4.45, INK, (226, 124, 164)), (1.65, 1.9, 4.45, INK, (120, 190, 116)), (1.3, 1.55, 4.45, INK, (96, 146, 210)), (0.45, 1.15, 4.6, (120, 92, 40), (222, 186, 84))]
    mark_ = lambda z, y, c, ink: lambda box: box([0.38, y, z], [0.4, y + 0.25, z + 0.75], c, paint={"east": px(lambda g: g.rect(1, 0, g.w - 1, 1, ink))}, skip=("west",), mat="flat")
    part("creeptive_noteblaster", slab, 3, card((66, 128, 72), [(0.4, 0.55, 1.1, 1.1), (1.9, 1.35, 0.6, 0.6), (1.9, 0.6, 0.6, 0.45)], jacks, slots=isa, extra=both(caps((2.8, 1.95), (3.15, 1.95), (3.5, 1.95), (2.9, 1.2), (3.3, 1.2)), crystal(0.6, 1.95), smd((2.9, 0.7), (3.2, 0.7), (3.5, 0.8)))))
    part("creeptive_noteblaster_32", slab, 3, card((52, 102, 62), [(0.3, 0.5, 1, 1), (1.6, 0.5, 0.8, 0.8), (1.9, 1.55, 0.45, 0.55), (2.6, 1.55, 0.45, 0.55)], jacks, sink=(0.4, 0.6, 0.8, (196, 164, 84), None), extra=both(caps((3.4, 1.95), (3.75, 1.95), (2.8, 0.6), (3.15, 0.6), (3.5, 0.8)), smd((2.8, 1.1), (3.1, 1.1), (3.4, 1.3)))))
    part("adlith_music", slab, 3, card((82, 144, 84), [(0.5, 0.8, 0.5, 1), (1.4, 0.8, 0.5, 0.75)], [(1.5, 1.8, 4.55, INK, (196, 198, 204)), (0.8, 1.1, 4.55, INK, (196, 198, 204))], slots=isa, extra=both(caps((2.6, 0.7), (3, 0.7), (3.4, 0.9), (2.6, 1.5)), crystal(1.4, 1.9), relay(2.9, 1.6, (196, 164, 84)))))

    box_of_tin = lambda z0, z1, y0, y1, color=SILVER: lambda box: box([0.24, y0, z0], [0.72, y1, z1], color, paint={"east": px(lambda g: ([g.dot(x, y, tint(color, -70)) for x in range(1, g.w - 1, 2) for y in (1, g.h - 2)], g.rect(1, g.h // 2, g.w - 2, g.h // 2 + 1, (236, 234, 226)) if g.h > 4 else None))}, skip=("west",))
    part("quartztronics_skylink", slab, 3, card((142, 44, 38), [(0.4, 0.55, 1.1, 1.1), (1.9, 0.6, 0.6, 0.55)], [(1.75, 2.1, 4.55, INK, (206, 104, 78)), (1.15, 1.5, 4.55, INK, (206, 104, 78))],
                                                extra=both(crystal(2.9, 0.75), box_of_tin(2, 3.5, 1.4, 2.15), smd((0.5, 1.9), (0.9, 1.9), (3.7, 1)))))
    part("hopperauge_wintv", slab, 3, card((38, 64, 114), [(0.3, 0.55, 1, 1), (1.45, 0.6, 0.6, 0.6)], [(1.7, 2.1, 4.75, INK, (206, 176, 96)), (0.9, 1.25, 4.6, INK, (222, 190, 60))],
                                          extra=both(caps((0.5, 1.95), (0.9, 1.95)), crystal(1.4, 1.6), box_of_tin(2.3, 4, 1.1, 2.25))))

    # -------------------------------------------------------------- power supplies
    def supply(body, color, grill=0, tag=0):
        """A box of folded sheet. At the back a fan, the socket for the mains and a switch, at the front the wires to everything."""
        dark = tint(body, -74)

        def behind(g):  # 16 by 12
            r = 4.9
            fan(g, 5.5, g.h / 2, r, (92, 96, 106), (62, 65, 73))
            for y in range(g.h):
                for x in range(11):
                    dx, dy = x + 0.5 - 5.5, y + 0.5 - g.h / 2
                    d = (dx * dx + dy * dy) ** 0.5
                    if d < r and ((grill == 0 and (abs(d - 3.2) < 0.45 or (abs(dx) == abs(dy) and d > 2)))                    # Rings of wire on four spokes
                                  or (grill == 1 and (x + y) % 2 == 0) or (grill == 2 and y % 2 == 0)):                       # Holes or slits in the sheet
                        g.dot(x, y, tint(body, 26 if y < g.h / 2 else 0) if grill else (186, 190, 198) if y < g.h / 2 else (140, 144, 152))
            for x in (0, 10):
                for y in (0, g.h - 1): g.dot(x, y, (96, 100, 108))
            g.rect(11, 1, 15, 5, INK); g.rect(12, 2, 14, 4, (14, 14, 16)); g.dot(12, 3, STEEL); g.dot(13, 2, STEEL)
            if grill != 1: g.rect(12, 6, 14, 7, (206, 60, 48)); g.dot(12, 6, WHITE)                                          # Which voltage
            g.rect(12, 8, 15, 11, (30, 30, 34)); g.rect(12, 8, 15, 9, tint(color if grill == 2 else (190, 50, 42), 10)); g.rect(12, 9, 15, 10, tint(color if grill == 2 else (190, 50, 42), -36))

        def side(g):
            g.rect(0, g.h - 3, g.w, g.h - 2, tint(body, -24))                                                               # Where the two halves meet
            for x in (1, g.w - 2): g.dot(x, g.h - 2, tint(body, -60))

        def vents(g):
            side(g)
            for x in range(3, g.w - 3, 2): g.rect(x, 2, x + 1, 5, dark); g.rect(x, 6, x + 1, g.h - 4, dark) if grill != 2 else None

        def front(g):
            for y in range(1, 4): g.rect(3, y * 2 - 1, g.w - 6, y * 2, dark)
            g.rect(g.w - 5, 5, g.w - 1, 9, (30, 30, 34))

        def label(g):  # Every maker has one with the voltages in a table, and a warning
            w, h, grey, paper = g.w, g.h, (150, 150, 150), (234, 232, 224)
            g.rect(0, 0, w, h, paper)
            if tag == 0: g.rect(0, 0, w, 2, color); g.rect(1, 1, 4, 2, WHITE)
            elif tag == 1: g.rect(0, 0, 3, h, color); g.dot(1, 1, WHITE)
            else: g.rect(0, 0, w, h, color); g.rect(1, 3, w - 1, h - 1, paper); g.rect(1, 1, 5, 2, WHITE)
            x0 = 4 if tag == 1 else 1
            for y in range(4 if tag == 2 else 3, h - 2, 2): g.rect(x0, y, w - 2, y + 1, grey)
            g.rect(x0 + 3, 3, x0 + 4, h - 2, paper)
            g.rect(w - 3, h - 3, w - 1, h - 1, (240, 196, 50)); g.dot(w - 2, h - 2, INK)

        def draw(box):
            box([0, 0, 0], [3.9, 2.9, 4.4], body, paint={"south": px(behind), "west": px(vents), "east": px(side), "north": px(front)}, mat="metal")
            box([0.75, 2.9, 1], [3.25, 2.92, 3.5], WHITE, paint={"up": px(label, True)}, skip=("down", "north", "south", "east", "west"), mat="flat")
            # The bundle comes out through a rubber ring and hangs down
            wires = ((236, 180, 50), (196, 50, 40), (34, 34, 38), (34, 34, 38))
            for i, c in enumerate(wires):
                x = 0.35 + (i % 4) * 0.22
                box([x, 0.95 + i % 2 * 0.2, -0.2 - i % 2 * 0.1], [x + 0.2, 1.15 + i % 2 * 0.2, 0], c, skip=("south",)); box([x, 0.05, -0.35 + i % 2 * 0.1], [x + 0.2, 1.15 + i % 2 * 0.2, -0.2 + i % 2 * 0.05], c)
        return draw

    for name, body, color, grill, tag in (("dellslate_145w", (164, 168, 175), (74, 84, 100), 1, 0), ("blockway_200w", (188, 190, 194), (44, 44, 50), 0, 0), ("redsonic_150w", (142, 104, 72), (196, 56, 44), 2, 1),
                                          ("redsonic_300w", (112, 66, 50), (236, 130, 56), 0, 2), ("enerminer_250w", (112, 84, 58), (226, 172, 48), 0, 2), ("pickaxe_350w", (152, 158, 168), (44, 104, 168), 1, 1),
                                          ("sunflower_380w", (118, 110, 146), (236, 184, 52), 2, 0), ("chestec_235w", (170, 134, 92), (134, 92, 46), 1, 2), ("corsalt_400w", (82, 62, 48), (232, 230, 222), 0, 1)):
        part(name, (3.9, 2.9, 4.4), 2.6, supply(body, color, grill, tag))

    # -------------------------------------------------------------- batteries of laptops
    def battery(body, color, lamps_, ribbed):
        """A shell with the print of the maker, a catch to push with a thumb, and a button that shows how full it is."""
        def draw(box):
            def label(g):
                g.rect(0, 0, g.w, g.h, (210, 210, 206)); g.rect(0, 0, g.w, 2, color); g.rect(1, 0, 5, 1, WHITE)
                for y in (3, 5): g.rect(1, y, g.w - 2 - y, y + 1, (120, 122, 126))
                g.rect(g.w - 3, g.h - 3, g.w - 1, g.h - 1, (240, 196, 50))

            def top(g):
                if ribbed: [g.rect(2, y, g.w - 2, y + 1, tint(body, -22)) for y in range(1, g.h - 2, 2)]
                g.rect(g.w - 7, g.h - 2, g.w - 2, g.h - 1, tint(body, 34))
                for i in range(4): g.dot(2 + i, 1, (130, 220, 100) if i < lamps_ else (52, 70, 52))
                g.dot(7, 1, tint(body, 60))
            seam = px(lambda g: g.rect(0, g.h // 2, g.w, g.h // 2 + 1, tint(body, -26)))
            box([0, 0, 0], [5.8, 1.28, 3.4], body, paint={k: seam for k in ("north", "south", "east", "west")})
            box([0.12, 1.28, 0.12], [5.68, 1.38, 3.28], tint(body, 6), paint={"up": px(top, True)}, skip=("down",))
            box([1, 1.38, 0.75], [4, 1.4, 2.75], WHITE, paint={"up": px(label, True)}, skip=("down", "north", "south", "east", "west"), mat="flat")
            box([1.3, 0.25, 3.4], [4.5, 0.9, 3.43], (26, 26, 30), paint={"south": px(lambda g: [g.rect(x, 0, x + 1, g.h, GOLD) for x in range(1, g.w, 2)])}, skip=("north",), mat="flat")
        return draw

    part("toshibamboo_pa24", (5.8, 1.4, 3.4), 2.4, battery((64, 66, 73), (188, 58, 46), 3, False))
    part("toshibamboo_pa30", (5.8, 1.4, 3.4), 2.4, battery((52, 54, 60), (214, 120, 40), 4, True))
    part("compick_cell_60", (5.8, 1.4, 3.4), 2.4, battery((44, 52, 60), (38, 136, 130), 4, False))


def port():
    """A plate of metal with a socket of nine pins, like the one on the back of a computer. The lamp shows redstone."""
    for name, lamp in (("serial_port", (36, 64, 26)), ("serial_port_on", (157, 255, 90))):
        a = Atlas(name, 128, 4)
        body = (92, 96, 103)

        def top(g):  # A screw in each corner, and two short lines beside the socket: in and out
            for x in (1, g.w - 2):
                for y in (1, g.h - 2): g.dot(x, y, STEEL)
            g.rect(6, 2, 9, 3, tint(body, 40)); g.dot(7, 1, tint(body, 40))

        def pins(g):
            for x in range(1, 7, 2): g.dot(x, 1, (226, 230, 236))
            for x in range(2, 7, 2): g.dot(x, 2, (226, 230, 236))
        a.box([4, 0, 4], [12, 1.3, 12], (62, 65, 71)); a.box([4.3, 1.3, 4.3], [11.7, 1.8, 11.7], body, paint={"up": px(top)}, skip=("down",), mat="metal")
        a.box([5.6, 1.8, 6.6], [10.4, 2.9, 9.4], STEEL, skip=("down",), mat="flat")
        a.box([6, 2.9, 7], [10, 2.92, 9], BLUE, skip=("down",), paint={"up": px(pins)}, mat="flat")
        for p, q in (((5.6, 6.6), (10.4, 7)), ((5.6, 9), (10.4, 9.4)), ((5.6, 7), (6, 9)), ((10, 7), (10.4, 9))): a.box([p[0], 2.9, p[1]], [q[0], 3.1, q[1]], tint(STEEL, 14), skip=("down",), mat="flat")
        for x in (4.7, 10.7): a.box([x, 1.8, 7.7], [x + 0.6, 2.5, 8.3], SILVER, skip=("down",), mat="flat")
        a.box([7.4, 1.8, 10.3], [8.6, 2.1, 11.2], (40, 42, 46), skip=("down",), mat="flat"); a.box([7.6, 2.1, 10.5], [8.4, 2.4, 11], lamp, skip=("down",), glow=name.endswith("on"), mat="flat")
        a.save()
        # What the game draws: the socket by itself, lying at the bottom of the space. See PortRenderer and PortFit.
        a = Atlas(name.replace("port", "port_socket"), 128, 4)
        a.box([4.6, 0, 4.8], [11.4, 0.8, 11.2], (62, 65, 71), skip=("down",), mat="flat")
        a.box([5.6, 0.8, 6.6], [10.4, 1.8, 9.4], STEEL, skip=("down",), mat="flat")
        a.box([6, 1.8, 7], [10, 1.82, 9], BLUE, skip=("down",), paint={"up": px(pins)}, mat="flat")
        for p, q in (((5.6, 6.6), (10.4, 7)), ((5.6, 9), (10.4, 9.4)), ((5.6, 7), (6, 9)), ((10, 7), (10.4, 9))): a.box([p[0], 1.8, p[1]], [q[0], 2.1, q[1]], tint(STEEL, 14), skip=("down",), mat="flat")
        for x in (4.8, 10.6): a.box([x, 0.8, 7.7], [x + 0.6, 1.4, 8.3], SILVER, skip=("down",), mat="flat")
        a.box([7.4, 0.8, 9.9], [8.6, 1, 10.8], (40, 42, 46), skip=("down",), mat="flat"); a.box([7.6, 1, 10.1], [8.4, 1.3, 10.6], lamp, skip=("down",), glow=name.endswith("on"), mat="flat")
        a.save()
    a = Atlas("serial_port_plate", 128, 4)  # Gets as wide and deep as the side of the block it is on
    a.box([0, 0, 0], [16, 1, 16], (92, 96, 103), skip=("down",), mat="metal")
    a.save()
    a = Atlas("serial_port_screw", 32, 4)
    a.box([7.4, 0, 7.4], [8.6, 0.3, 8.6], STEEL, skip=("down",), mat="flat"); a.box([7.5, 0.3, 7.9], [8.5, 0.32, 8.1], (40, 42, 46), skip=("down",), mat="flat")
    a.save()
    write(ASSETS / "models/block/shared.json", {"textures": {"particle": "atrf:block/serial_port_plate"}})
    write(ASSETS / "blockstates/shared.json", {"variants": {"": {"model": "atrf:block/shared"}}})
    turn = {"up": {}, "down": {"x": 180}, "north": {"x": 90}, "south": {"x": 90, "y": 180},
            "east": {"x": 90, "y": 90}, "west": {"x": 90, "y": 270}}
    write(ASSETS / "blockstates/serial_port.json", {"variants": {
        f"facing={f},power={p}": {"model": "atrf:block/serial_port" + ("_on" if p else ""), **t}
        for f, t in turn.items() for p in range(16)}})
    write(ASSETS / "models/item/serial_port.json", {
        "parent": "atrf:block/serial_port",
        "display": {"gui": {"rotation": [30, 225, 0], "translation": [0, 5, 0], "scale": [1.1] * 3}}})


def hub():
    """Eight sockets at the back, and two rows of little lamps in the front."""
    a = Atlas("cobble_hub", 256, 4)
    body, dark = (112, 118, 125), (34, 36, 40)

    def front(g):  # 28 by 5
        g.rect(2, 1, 5, 2, (226, 230, 232)); g.rect(6, 1, 7, 2, (56, 148, 156))
        g.rect(9, 1, 27, 4, dark)
        for i in range(8): g.dot(11 + i * 2, 1, (104, 176, 88)); g.dot(11 + i * 2, 3, (96, 74, 36) if i % 3 else (214, 150, 56))
        g.rect(1, 4, 9, 5, (56, 108, 116)); g.rect(27, 4, g.w - 1, 5, (56, 108, 116))
    side = lambda f: slits(f, 5, 3, f.w - 5, 9, body)
    a.box([1, 0.2, 5], [15, 2.6, 12], body, paint={"north": px(front), "east": side, "west": side}, mat="metal")
    a.box([1.2, 2.6, 5.4], [14.8, 3, 11.8], tint(body, 6), paint={"up": px(lambda g: [g.rect(x, 3, x + 1, 6, tint(body, -46)) for x in range(18, 25, 2)], True)}, skip=("down",), mat="metal")
    a.box([1.9, 0.7, 12], [14.1, 2.1, 12.1], dark, skip=("north",), mat="flat")
    for i in range(8):  # Each with a frame, a hole and the notch for the clip
        x = 2.2 + i * 1.5
        a.box([x, 0.8, 12.1], [x + 1.1, 2.0, 12.3], (196, 200, 206), skip=("north",), mat="flat")
        a.box([x + 0.2, 0.95, 12.2], [x + 0.9, 1.6, 12.32], (22, 24, 28), skip=("north", "east", "west", "up", "down"), mat="flat"); a.box([x + 0.38, 1.6, 12.2], [x + 0.72, 1.85, 12.32], (22, 24, 28), skip=("north", "east", "west", "up", "down"), mat="flat")
    for x in (2, 13):
        for z in (6, 10): a.box([x, 0, z], [x + 1, 0.2, z + 1], CHIP, skip=("up",))
    a.save()
    write(ASSETS / "blockstates/cobble_hub.json", {"variants": {f"facing={f}": {"model": "atrf:block/cobble_hub", **({"y": y} if y else {})} for f, y in FACINGS}})
    write(ASSETS / "models/item/cobble_hub.json", {"parent": "atrf:block/cobble_hub", "display": {
        "gui": {"rotation": [30, 225, 0], "translation": [0, 3, 0], "scale": [0.75] * 3}}})


def jack():
    """The socket of a telephone line in its plate, with a little flap of shade in the hole and four contacts of gold."""
    a = Atlas("phone_jack", 64, 4)
    a.box([5.5, 0, 5.5], [10.5, 0.5, 10.5], CREAM); a.box([5.8, 0.5, 5.8], [10.2, 0.7, 10.2], tint(CREAM, 6), skip=("down",))
    for x in (6.0, 9.4): a.box([x, 0.7, 7.7], [x + 0.6, 0.8, 8.3], STEEL, skip=("down",), mat="flat")
    a.box([6.9, 0.7, 6.8], [9.1, 1.4, 9.2], tint(CREAM, -10), skip=("down",))
    a.box([7.3, 1.4, 7.2], [8.7, 1.42, 8.3], (26, 26, 30), skip=("down",), mat="flat"); a.box([7.7, 1.4, 8.3], [8.3, 1.42, 8.8], (26, 26, 30), skip=("down",), mat="flat")
    for i in range(3): a.box([7.45 + i * 0.4, 1.42, 7.2], [7.65 + i * 0.4, 1.44, 7.7], GOLD, skip=("down",), mat="flat")
    a.save()
    turn = {"up": {}, "down": {"x": 180}, "north": {"x": 90}, "south": {"x": 90, "y": 180},
            "east": {"x": 90, "y": 90}, "west": {"x": 90, "y": 270}}
    write(ASSETS / "blockstates/phone_jack.json", {"variants": {f"facing={f}": {"model": "atrf:block/phone_jack", **t} for f, t in turn.items()}})
    write(ASSETS / "models/item/phone_jack.json", {"parent": "atrf:block/phone_jack", "display": {
        "gui": {"rotation": [45, 25, 0], "translation": [0, 9.5, 0], "scale": [1.8] * 3}}})


def sprite(name, rows, pal, parent="item/generated"):
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, r in enumerate(rows):
        for x, c in enumerate(r):
            if c in pal: img.putpixel((x, y), pal[c] + (255,))
    path = ASSETS / f"textures/item/{name}.png"
    path.parent.mkdir(parents=True, exist_ok=True)
    img.save(path)
    write(ASSETS / f"models/item/{name}.json", {"parent": parent, "textures": {"layer0": f"atrf:item/{name}"}})


def flat():
    coil = ["................", "................", "................", "................", "................",
            "...h............",
            "...d.hhhhh......",
            "...hhdddddhh....",
            "..hddhhhhhddh...",
            "..ddkkkkkkhdd...",
            "..dd......kdd...",
            "..kdh....h......",
            "..kddhhhhd......",
            "...kkddddk......",
            ".....kkkk.......",
            "................"]

    def cable(name, plug, pal, d):
        """A coil with the plug on both of its ends. Five by five, and it points up."""
        rows = [list(r) for r in coil]
        for y, r in enumerate(plug):
            for x, c in enumerate(r):
                if c != ".": rows[y][1 + x] = c; rows[15 - y][10 + x] = c
        sprite(name, ["".join(r) for r in rows], {"h": tint(d, 24), "d": d, "k": tint(d, -40), "s": (206, 210, 218), "m": (150, 155, 165), "x": (62, 65, 74), "g": GOLD, "w": (232, 240, 246), "l": (176, 194, 210), **pal})
    dark, light = (78, 80, 89), (196, 192, 176)
    hood = lambda c: {"A": tint(c, 30), "B": c, "C": tint(c, -36)}
    screwed, small_ = ("mssmm", "ABBBC", "ABBBC", ".BBC.", "..C.."), (".....", ".ggl.", ".wwl.", ".wll.", "..d..")
    cable("serial_cable", screwed, hood((120, 124, 134)), dark)
    cable("display_cable", screwed, hood((52, 96, 178)), dark)
    cable("peripheral_cable", ("..s..", ".smm.", ".ABC.", ".ABC.", "..C.."), hood((138, 95, 192)), light)
    cable("network_cable", (".ggg.", ".wwl.", "xwwl.", ".wwl.", "..d.."), {}, (92, 146, 212))
    cable("phone_cable", small_, {}, light)
    cable("antenna_cable", ("..g..", ".ABC.", "AABCC", ".ABC.", "..C.."), hood((206, 170, 88)), (50, 51, 58))
    cable("usb_cable", (".sss.", ".sxm.", "ABBBC", ".ABC.", "..C.."), hood((208, 204, 188)), light)
    cable("audio_cable", ("..s..", "..x..", "..s..", ".ABC.", ".ABC."), hood((201, 85, 60)), dark)
    cable("video_cable", ("..s..", ".smm.", ".ABC.", ".ABC.", "..C.."), hood((232, 196, 50)), dark)
    sprite("screwdriver", ["................",
                           "............st..",
                           "...........sst..",
                           "..........gsg...",
                           ".........gsg....",
                           "........gsg.....",
                           ".......gsg......",
                           "......gsg.......",
                           ".....hhg........",
                           "....hlrh........",
                           "...hlrdh........",
                           "..hlrdrh........",
                           ".hlrdrh.........",
                           ".hrdrh..........",
                           ".hhhh...........",
                           "................"],  # The handle is at the bottom, where the hand holds it
           {"h": (124, 36, 28), "r": (184, 58, 46), "l": (220, 100, 84), "d": (152, 44, 35), "s": (214, 218, 224), "g": (140, 144, 151), "t": (104, 108, 118)}, "item/handheld")
    sprite("page", ["................",
                    "..eeeeeeeeeee...",
                    "..hwwwwwwwwwhe..",
                    "..ewkkkwkkwwee..",
                    "..hwwwwwwwwwhe..",
                    "..egggggggggee..",
                    "..hgkkgkkkkghe..",
                    "..egggggggggee..",
                    "..hwwwwwwwwwhe..",
                    "..ewkkkkwkkwee..",
                    "..hwwwwwwwwwhe..",
                    "..egggggggggee..",
                    "..hgkkkgkggghe..",
                    "..egggggggggee..",
                    "...eeeeeeeeeee..",
                    "................"],
           {"e": (196, 198, 190), "h": (120, 124, 122), "w": (244, 242, 230), "g": (208, 232, 208), "k": (84, 82, 100)})
    Image.new("RGBA", (4, 4), (255, 255, 255, 255)).save(ASSETS / "textures/white.png")


def placed(name, item):
    """A block that looks to the player who puts it down."""
    write(ASSETS / f"blockstates/{name}.json", {"variants": {f"facing={f}": {"model": f"atrf:block/{name}", **({"y": y} if y else {})} for f, y in FACINGS}})
    if item: write(ASSETS / f"models/item/{name}.json", {"parent": f"atrf:block/{name}", "display": item})


ALU, COPPER, WHITE_PAINT, RED = (196, 201, 208), (190, 112, 70), (222, 226, 230), (214, 60, 46)


def aerial(name, top, wall, head, scale, up, foot, fixed=False, cap=None, drawn=False, size=512):
    """
    An antenna: one model for the ground, one for a wall, one for what turns on top of it, and the item. All share a texture.

    top is where the mast ends and wall how far in front of a wall it stands. A fixed head is part of both blocks. Some heads are drawn by GearRenderer.
    """
    a = Atlas(name, size, 4)
    a.shared = {}
    take = lambda draw: (a.elements.clear(), draw(), list(a.elements))[2]
    ground = take(lambda: (foot(a, top), cap and a.box([6.8, top - 1, 6.8], [9.2, top + 1.4, 9.2], cap)))
    tops = take(lambda: head(a))

    def bracket():
        steel, z = (96, 100, 106), wall
        a.box([6.2, 3, 15.4], [9.8, 13, 16], steel, skip=("south",), mat="metal", paint={"north": px(lambda g: [g.dot(x, y, (40, 42, 46)) for x in (1, g.w - 2) for y in (1, g.h - 2)])})
        a.box([6.8, 3.8, 13.2], [9.2, 7, 15.4], (76, 138, 70), skip=("south",)); a.box([6.6, 6.6, 13], [9.4, 7.2, 15.4], tint((76, 138, 70), 14), skip=("south",))
        for x, r in ((9.2, 0.65), (9.32, 0.45)): a.box([x, 5.5 - r, 14 - r], [x + (0.12 if r > 0.5 else 0.4), 5.5 + r, 14 + r], STEEL if r > 0.5 else (198, 170, 96), skip=("west",), mat="flat")
        a.box([9.6, 5.3, 13.8], [9.74, 5.7, 14.2], (18, 19, 22), skip=("west",), mat="flat")
        a.box([7.4, 9.4, z - 0.6], [8.6, 10.6, 15.4], ALU, skip=("south",), mat="metal")
        long = min(2.6, (14.4 - z) * 0.7)  # A strut to the top of the plate, as the cable needs the room below
        if long > 1.5: a.box([7.7, 10.2 + long / 2 - 0.3, 15.4 - long / 2 - long * 0.7], [8.3, 10.2 + long / 2 + 0.3, 15.4 - long / 2 + long * 0.7], tint(ALU, -20), turn=("x", -45, (8, 10.2 + long / 2, 15.4 - long / 2)), mat="flat")
        a.box([7.2, 9, z - 0.9], [8.8, 11, z + 0.9], steel)
        if top > 11: a.box([7.4, 11, z - 0.6], [8.6, top, z + 0.6], ALU, skip=("down",))
        if cap: a.box([6.8, max(top, 11) - 1, z - 1.2], [9.2, max(top, 11) + 1.4, z + 1.2], cap)
    held = take(bracket)

    def save(path, elements, shift=(0, 0, 0), **extra):
        a.elements = elements
        a.model(path, shift, **extra)
    a.save_texture()
    save(f"block/{name}", ground + (tops if fixed else []))
    if fixed: held += [{**e, "from": [e["from"][0], e["from"][1], round(e["from"][2] + wall - 8, 3)], "to": [e["to"][0], e["to"][1], round(e["to"][2] + wall - 8, 3)],
                        **({"rotation": {**e["rotation"], "origin": [e["rotation"]["origin"][0], e["rotation"]["origin"][1], e["rotation"]["origin"][2] + wall - 8]}} if "rotation" in e else {})} for e in tops]
    save(f"block/{name}_wall", held)
    if not fixed and not drawn: save(f"block/{name}_head", tops)
    save(f"item/{name}", ground + tops, display={"gui": {"rotation": [30, 45 if "dish" in name else 225, 0], "translation": [0, up, 0], "scale": [scale] * 3}})  # A dish shows its hollow side
    wall_state(name)


def wall_state(name):
    write(ASSETS / f"blockstates/{name}.json", {"variants": {f"facing={f},wall={w}": {"model": f"atrf:block/{name}{'_wall' if w == 'true' else ''}", **({"y": y} if y else {})} for f, y in FACINGS for w in ("false", "true")}})


def antennas(foot):
    """What turns on top of the masts. The front is at the south."""
    green, dark = (76, 138, 70), (70, 74, 80)
    def tube(a, axis, y, z, parts, x=8):
        """One arm on each side of the boom, from thinner and thinner tubes that go into each other. parts: until where, how thick, color."""
        for s in (-1, 1):
            at = 0.4
            for to, r, c in parts:
                lo, hi = sorted((s * at, s * to))
                a.box([x + lo, y - r, z - r] if axis == "x" else [x - r, y - r, z + lo], [x + hi, y + r, z + r] if axis == "x" else [x + r, y + r, z + hi], c, mat="flat"); at = to

    rod = lambda a, p, q, c=ALU, r=0.3, **kw: a.box([min(u, v) - (0 if u != v else r) for u, v in zip(p, q)], [max(u, v) + (0 if u != v else r) for u, v in zip(p, q)], c, mat="flat", **kw)

    def dipole(a):
        a.box([6.6, 14, 7], [9.4, 16, 9], green)
        tube(a, "x", 15, 8, ((7, 0.45, ALU), (11.5, 0.34, tint(ALU, -10)), (16, 0.25, ALU), (16.8, 0.4, RED)))
        for s in (-1, 1):
            a.box([8 + s * 1.8 - 0.4, 14.3, 7.3], [8 + s * 1.8 + 0.4, 15.7, 8.7], dark)  # Holds the tube
            a.box([8 + s * 8.4 - 1.2, 14.4, 7.4], [8 + s * 8.4 + 1.2, 15.6, 8.6], COPPER, paint={k: (lambda f: [f.rect(x, 0, x + 1, f.h, tint(COPPER, -50)) for x in range(1, f.w, 2)]) for k in ("north", "south", "up", "down")}, mat="flat")  # A coil, for a second band
        a.box([7.8, 13, 9], [8.2, 14.6, 9.4], (38, 40, 46), mat="flat"); a.box([7.6, 14.4, 9], [8.4, 15.2, 9.4], (198, 170, 96), mat="flat")

    def folded(a):
        a.box([6.6, 13.4, 7], [9.4, 15.2, 9], green)
        for s in (-1, 1):
            rod(a, (8 + s * 1.4, 14.4, 8), (8 + s * 12.2, 14.4, 8), COPPER); a.box([8 + s * 13.5 - 0.3, 15.5, 7.7], [8 + s * 13.5 + 0.3, 16.9, 8.3], COPPER, mat="flat")
            for y, t in ((14.95, 1), (17.45, -1)): a.box([8 + s * 12.85 - 1.05, y - 0.3, 7.7], [8 + s * 12.85 + 1.05, y + 0.3, 8.3], COPPER, turn=("z", 45 * s * t, (8 + s * 12.85, y, 8)), mat="flat")  # The pipe is bent, not sawn
            a.box([8 + s * 7 - 0.3, 14.7, 7.8], [8 + s * 7 + 0.3, 17.7, 8.2], WHITE_PAINT, mat="flat")
            a.box([8 + s * 1.8 - 0.35, 13.9, 7.5], [8 + s * 1.8 + 0.35, 14.9, 8.5], (198, 170, 96), mat="flat")
        rod(a, (-4.2, 18, 8), (20.2, 18, 8), COPPER); a.box([7.6, 15.2, 7.6], [8.4, 18.6, 8.4], dark)

    def inverted(a):
        a.box([7.4, 14, 7.4], [8.6, 28, 8.6], ALU, skip=("down",)); a.box([6.8, 27, 6.8], [9.2, 29.4, 9.2], green)
        for s in (-1, 1):
            turn = ("z", -45 * s, (8, 28, 8))
            a.box([8, 27.8, 7.8] if s > 0 else [-9, 27.8, 7.8], [25, 28.2, 8.2] if s > 0 else [8, 28.2, 8.2], COPPER, turn=turn)
            a.box([24.6, 27.4, 7.4] if s > 0 else [-9.6, 27.4, 7.4], [25.6, 28.6, 8.6] if s > 0 else [-8.6, 28.6, 8.6], WHITE_PAINT, turn=turn)
            a.box([25.6, 27.85, 7.85] if s > 0 else [-12.6, 27.85, 7.85], [28.6, 28.15, 8.15] if s > 0 else [-9.6, 28.15, 8.15], (176, 150, 104), turn=turn, mat="flat")  # Rope
        a.box([7.3, 29.4, 7.8], [8.7, 30.2, 8.2], STEEL, mat="flat"); a.box([7.7, 29.4, 7.75], [8.3, 29.8, 8.25], (60, 62, 68), mat="flat")

    def loop(a):
        y, r, h = 21, 8.5, 3.6  # The middle, half of its height and half of a side
        for s in (-1, 1):
            rod(a, (8, y + s * r, 8 - h), (8, y + s * r, 8 + h), COPPER, 0.4); rod(a, (8, y - h, 8 + s * r), (8, y + h, 8 + s * r), COPPER, 0.4)
            for t in (-1, 1): a.box([7.6, y + s * (r + h) / 2 - 0.4, 8 + t * (r + h) / 2 - 3.6], [8.4, y + s * (r + h) / 2 + 0.4, 8 + t * (r + h) / 2 + 3.6], COPPER, turn=("x", 45 * s * t, (8, y + s * (r + h) / 2, 8 + t * (r + h) / 2)))
        a.box([6.9, y + r - 1.6, 6.6], [9.1, y + r + 1.4, 9.4], green)
        a.box([7.5, 14, 7.5], [8.5, y - r + 0.2, 8.5], dark, skip=("down",))
        for s in (-1, 1): rod(a, (8, y - r + 0.4, 8 + s * 1.6), (8, y - r + 3.6, 8 + s * 1.6), ALU, 0.2)
        rod(a, (8, y - r + 3.6, 6.2), (8, y - r + 3.6, 9.8), ALU, 0.2)

    def ground_plane(a):
        a.box([6.9, 13, 6.9], [9.1, 15.4, 9.1], green); a.box([7.65, 15.4, 7.65], [8.35, 30, 8.35], ALU, skip=("down",)); a.box([7.4, 30, 7.4], [8.6, 31, 8.6], RED)
        for p, q, turn in (([8, 13.7, 7.75], [19, 14.2, 8.25], ("z", -45, (8, 14, 8))), ([-3, 13.7, 7.75], [8, 14.2, 8.25], ("z", 45, (8, 14, 8))), ([7.75, 13.7, 8], [8.25, 14.2, 19], ("x", 45, (8, 14, 8))), ([7.75, 13.7, -3], [8.25, 14.2, 8], ("x", -45, (8, 14, 8)))): a.box(p, q, ALU, turn=turn)

    def j_pole(a):
        a.box([7.6, 9, 7.6], [8.4, 32, 8.4], COPPER, skip=("down",)); a.box([9.9, 11, 7.6], [10.7, 20, 8.4], COPPER)
        for y in (10.7, 21.4): a.box([7.4, y, 7.4], [8.6, y + 1.3, 8.6], tint(COPPER, -18), mat="flat")  # Fittings, where the pipes meet
        a.box([9.7, 10.7, 7.4], [10.9, 12, 8.6], tint(COPPER, -18), mat="flat"); a.box([7.45, 31.6, 7.45], [8.55, 32, 8.55], tint(COPPER, -18), mat="flat")
        a.box([8.4, 11, 7.6], [9.9, 11.8, 8.4], tint(COPPER, -16)); a.box([8.4, 13, 7.7], [9.9, 13.5, 8.3], CHIP)
        a.box([7.3, 8.4, 7.3], [8.7, 10, 8.7], green); a.box([9.7, 20, 7.4], [10.9, 20.8, 8.6], WHITE_PAINT)

    def discone(a):
        a.box([7.3, 13, 7.3], [8.7, 26, 8.7], dark, skip=("down",)); a.box([6.8, 25, 6.8], [9.2, 27, 9.2], green)
        for t in (0, 45):
            turn = ("y", t, (8, 27.4, 8)) if t else None
            a.box([1, 27.1, 7.75], [15, 27.6, 8.25], ALU, turn=turn); a.box([7.75, 27.1, 1], [8.25, 27.6, 15], ALU, turn=turn)
        for p, q, axis, k in (((8, 7.75), (8.5, 8.25), "z", 1), ((7.5, 7.75), (8, 8.25), "z", -1), ((7.75, 8), (8.25, 8.5), "x", -1), ((7.75, 7.5), (8.25, 8), "x", 1)): a.box([p[0], 9.5, p[1]], [q[0], 26, q[1]], ALU, turn=(axis, 22.5 * k, (8, 26, 8)))
        r, y = 6.2, 10.6
        for s in (-1, 1): a.box([8 - r, y, 8 + s * r - 0.2], [8 + r, y + 0.4, 8 + s * r + 0.2], ALU); a.box([8 + s * r - 0.2, y, 8 - r], [8 + s * r + 0.2, y + 0.4, 8 + r], ALU)
        for k in (-1, 1):
            for s in (-1, 1): a.box([8 + k * r - 0.25, y, 8 + s * r - 0.25], [8 + k * r + 0.25, y + 0.9, 8 + s * r + 0.25], dark)

    def turnstile(a):
        a.box([7.4, 14, 7.4], [8.6, 24, 8.6], ALU, skip=("down",)); a.box([6.8, 22.6, 6.8], [9.2, 25.4, 9.2], green)
        a.box([7.1, 15.2, 7.1], [8.9, 16.8, 8.9], dark)
        for k in ("x", "z"):
            tube(a, k, 24, 8, ((6, 0.36, ALU), (11, 0.25, tint(ALU, -10)), (12, 0.36, RED))); tube(a, k, 16, 8, ((7, 0.36, tint(ALU, -26)), (13, 0.25, tint(ALU, -34))))
        for y in (17, 22.2): a.box([8.6, y, 7.7], [9, y + 0.4, 8.3], (206, 204, 194), mat="flat")
        a.box([8.6, 14, 7.8], [8.9, 22.6, 8.2], (38, 40, 46), mat="flat")

    def fishbone(a):
        for y in (14.6, 16.4): a.box([7.6, y - 0.35, -9], [8.4, y + 0.35, 25], ALU)
        a.box([7.2, 13.6, 6.8], [8.8, 17.2, 9.2], dark)
        half, z = 13, -8.0
        for i in range(10):
            for s in (-1, 1): rod(a, (8 + s * 0.4, 14.6 if (i % 2 == 0) == (s > 0) else 16.4, z), (8 + s * half, 14.6 if (i % 2 == 0) == (s > 0) else 16.4, z), r=0.22)
            z += half * 0.42; half *= 0.83
        a.box([7.4, 14, 24], [8.6, 17, 25.4], green)

    def quad(a):
        y = 20
        a.box([7.4, 14, 7.4], [8.6, y, 8.6], ALU, skip=("down",)); a.box([7.4, y - 0.6, -2.6], [8.6, y + 0.6, 19], ALU)
        for z, r, c in ((-2, 11, COPPER), (8, 10, RED), (18, 9, COPPER)):
            for s in (-1, 1): rod(a, (8 - r, y + s * r, z), (8 + r, y + s * r, z), c, 0.2); rod(a, (8 + s * r, y - r, z), (8 + s * r, y + r, z), c, 0.2)
            a.box([7.2, y - 0.8, z - 0.5], [8.8, y + 0.8, z + 0.5], dark, mat="flat")
            for t in (-45, 45): a.box([8 - r * 1.41, y - 0.25, z - 0.25], [8 + r * 1.41, y + 0.25, z + 0.25], (214, 206, 178), turn=("z", t, (8, y, z)))
        a.box([6.9, y - 10.8, 7.5], [9.1, y - 9.4, 8.7], green); a.box([7.8, y - 9.4, 8.6], [8.2, y - 0.6, 8.9], (38, 40, 46), mat="flat")

    def helix(a):
        y, r = 17, 3.4
        a.box([1.5, y - 6.5, 0], [14.5, y + 6.5, 0.7], ALU, paint={k: lambda f: [f.rect(x, 0, x + 1, f.h, tint(ALU, -46)) for x in range(3, f.w, 5)] + [f.rect(0, z, f.w, z + 1, tint(ALU, -46)) for z in range(3, f.h, 5)] for k in ("north", "south")})
        a.box([7.5, y - 0.5, 0.7], [8.5, y + 0.5, 25], WHITE_PAINT); a.box([7.2, 13, 7.2], [8.8, y - 0.5, 8.8], dark)
        k, z = 1.42, 2.0  # Half of a side. Eight straight pieces make one turn
        for i in range(48):
            t = i % 8
            x, up = ((0, -r), (1, -1), (r, 0), (1, 1), (0, r), (-1, 1), (-r, 0), (-1, -1))[t]
            if t % 2: x, up = x * r * 0.707, up * r * 0.707
            wide, tall = ((k, 0.28), (k, 0.28), (0.28, k), (k, 0.28))[t % 4]
            a.box([8 + x - wide, y + up - tall, z - 0.28], [8 + x + wide, y + up + tall, z + 0.28 + 0.18], COPPER, mat="flat", **({"turn": ("z", 45 if t in (1, 5) else -45, (8 + x, y + up, z))} if t % 2 else {}))
            if t in (2, 6) and i // 8 % 2 == t // 4: a.box([8 + min(0, x), y - 0.2, z - 0.2], [8 + max(0, x), y + 0.2, z + 0.2], WHITE_PAINT, mat="flat")
            z += 0.475
        a.box([7.3, y - 0.7, 24.4], [8.7, y + 0.7, 25.4], dark, mat="flat")
        a.box([6.9, y - r - 1, 0.7], [9.1, y - r + 0.5, 1.7], green)

    def dish(a):
        """A bowl from flat steps. Each step goes a little under the next, so that nobody looks through between them."""
        y, n, cell = 17, 16, 1.5
        far = lambda i, j: ((i - (n - 1) / 2) ** 2 + (j - (n - 1) / 2) ** 2) ** 0.5 * cell / 12
        level = lambda i, j: None if far(i, j) > 1 else round(far(i, j) ** 1.9 * 7)
        for j in range(n):
            i = 0
            while i < n:
                k, z = i, level(i, j)
                while k < n and level(k, j) == z: k += 1
                if z is not None: a.box([8 + (i - n / 2) * cell, y + (j - n / 2) * cell, 9 + z * 0.75], [8 + (k - n / 2) * cell, y + (j + 1 - n / 2) * cell, 10.6 + z * 0.75], tint((224, 227, 230), -3 * z) if z < 7 else (168, 174, 182), mat="flat")
                i = k
        a.box([6.4, y - 1.6, 7.7], [9.6, y + 1.6, 9.1], dark); a.box([7.1, 12.4, 7.1], [8.9, y + 1, 8.9], dark)  # The bowl stands in front of the mast, on a bracket
        a.box([7.7, y - 0.3, 10.5], [8.3, y + 0.3, 21.1], ALU, mat="flat")
        for s in (-1, 1): a.box([8 + s * 3.9 - 3.9, y - 0.2, 17.5], [8 + s * 3.9 + 3.9, y + 0.2, 17.9], ALU, turn=("y", 45 * s, (8 + s * 3.9, y, 17.7)), mat="flat")  # Two struts from the rim
        a.box([6.9, y - 1.1, 20.5], [9.1, y + 1.1, 22.7], (56, 60, 68)); a.box([7.2, y - 0.8, 19.9], [8.8, y + 0.8, 20.5], GOLD)
    A = lambda name, top, wall, head, scale, up, **kw: aerial(name, top, wall, head, scale, up, foot, **kw)
    A("cactuscraft_dipole", 14, -3, dipole, 0.42, -1); A("cactuscraft_folded_dipole", 13.4, 0, folded, 0.48, -1.5); A("cactuscraft_inverted_v", 14, 3, inverted, 0.44, -4)
    A("cactuscraft_loop", 14, 6, loop, 0.48, -3.5); A("cactuscraft_ground_plane", 13, 7, ground_plane, 0.46, -3.6); A("cactuscraft_j_pole", 9, 8, j_pole, 0.46, -3.8)
    A("cactuscraft_discone", 13, 8, discone, 0.52, -3.4); A("cactuscraft_turnstile", 14, 2, turnstile, 0.46, -2.6)
    A("skyhopper_log_periodic", 13.6, -4, fishbone, 0.44, -1.5); A("skyhopper_quad", 14, 1, quad, 0.42, -3); A("skyhopper_helix", 13, -3, helix, 0.46, -2); A("skyhopper_dish", 13, 4, dish, 0.5, -3)

    def tubes(a):  # As GearRenderer draws it, half pulled out
        y = 6.5
        for i, tall in enumerate((9, 5, 5, 5)):
            r = 0.5 - i * 0.1
            a.box([8 - r, y, 8 - r], [8 + r, y + tall, 8 + r], ALU if i % 2 == 0 else tint(ALU, -18)); y += tall
        a.box([7.5, y, 7.5], [8.5, y + 1, 8.5], RED)
    A("redstone_shack_telescope", 6.5, 8, tubes, 0.5, -3, cap=(48, 49, 55), drawn=True)

    # Rabbit ears stand on a table, or have a little box on the wall.
    a = Atlas("redstone_shack_rabbit_ears", 256, 4)
    wood, black = (92, 58, 40), (48, 49, 55)
    plate = px(lambda g: (g.rect(1, 1, g.w - 1, g.h - 1, GOLD), [g.dot(x, 1, (120, 92, 30)) for x in range(2, g.w - 2, 2)]))
    a.box([4, 0, 5], [12, 0.5, 9.7], black); a.box([4.4, 0.5, 5.4], [11.6, 2.6, 9.65], wood, skip=("down",), paint={"north": plate}, mat="wood")
    a.box([7.2, 0.8, 4.9], [8.8, 2.2, 5.4], black, skip=("south",)); a.box([7.8, 1.6, 4.85], [8.2, 2.2, 4.9], WHITE_PAINT, skip=("south",), mat="flat")  # The knob to tune with
    for x in (6.8, 9.2): a.box([x - 0.9, 2.6, 7.1], [x + 0.9, 3.4, 8.9], black, skip=("down",)); a.box([x - 0.6, 3.4, 7.4], [x + 0.6, 4, 8.6], tint(black, 20), skip=("down",), mat="flat")
    a.box([7.6, 1.1, 9.65], [8.4, 1.9, 10], (198, 170, 96), skip=("north",), mat="flat"); a.box([7.8, 1.3, 9.9], [8.2, 1.7, 10.02], (18, 19, 22), skip=("north",), mat="flat")
    a.model("block/redstone_shack_rabbit_ears")
    ground = list(a.elements)
    for s in (-1, 1):
        y = 3.4
        for i, tall in enumerate((7, 4, 4, 4)):
            r = 0.5 - i * 0.1
            a.box([8 + s * 1.2 - r, y, 8 - r], [8 + s * 1.2 + r, y + tall, 8 + r], ALU if i % 2 == 0 else tint(ALU, -18), turn=("z", -22.5 * s, (8 + s * 1.2, 3.4, 8))); y += tall
    a.model("item/redstone_shack_rabbit_ears", display={"gui": {"rotation": [20, 215, 0], "translation": [0, -3.4, 0], "scale": [0.66] * 3}})
    a.elements = []
    a.box([6.2, 3, 15.2], [9.8, 13, 16], black, skip=("south",)); a.box([6.6, 3.8, 13], [9.4, 7.2, 15.2], wood, skip=("south",))
    a.box([9.4, 5, 13.5], [9.85, 6, 14.5], (198, 170, 96), skip=("west",), mat="flat"); a.box([9.75, 5.3, 13.8], [9.87, 5.7, 14.2], (18, 19, 22), skip=("west",), mat="flat")
    a.box([4.4, 8.4, 6.4], [11.6, 10.4, 15.2], wood, skip=("south",), paint={"north": plate}, mat="wood"); a.box([7.2, 8.7, 5.9], [8.8, 10.1, 6.4], black, skip=("south",)); a.box([7.8, 9.5, 5.85], [8.2, 10.1, 5.9], WHITE_PAINT, skip=("south",), mat="flat")
    for x in (6.8, 9.2): a.box([x - 0.9, 10.4, 7.1], [x + 0.9, 11.2, 8.9], black, skip=("down",)); a.box([x - 0.6, 11.2, 7.4], [x + 0.6, 11.8, 8.6], tint(black, 20), skip=("down",), mat="flat")
    a.model("block/redstone_shack_rabbit_ears_wall"); a.save_texture(); wall_state("redstone_shack_rabbit_ears")


def gear():
    """Everything for radio. The front is at the north, and a front seen by a player has its left at a high x."""
    at = lambda scale, up=0: {"gui": {"rotation": [30, 225, 0], "translation": [0, up, 0], "scale": [scale] * 3}}
    brass, jackred, video = (198, 170, 96), (170, 70, 52), (232, 200, 50)
    hole = (18, 19, 22)

    def socket(a, x, y, z, color, r=0.55):
        """At the back. Those for antennas are screwed on with a plate, the others are a colored ring. A dark core makes both hollow."""
        if color == brass: a.box([x - r - 0.2, y - r - 0.2, z], [x + r + 0.2, y + r + 0.2, z + 0.12], STEEL, skip=("north",))
        a.box([x - r, y - r * 0.6, z], [x + r, y + r * 0.6, z + 0.35], color, skip=("north",), mat="flat")
        a.box([x - r * 0.6, y - r, z], [x + r * 0.6, y + r, z + 0.35], color, skip=("north",), mat="flat")
        a.box([x - r * 0.42, y - r * 0.42, z + 0.2], [x + r * 0.42, y + r * 0.42, z + 0.37], hole, skip=("north", "east", "west", "up", "down"), mat="flat")

    def serial(a, x, y, z):
        """Nine pins in a metal shell, and the two nuts beside it"""
        a.box([x - 1.1, y - 0.5, z], [x + 1.1, y + 0.5, z + 0.3], STEEL, skip=("north",))
        a.box([x - 0.85, y - 0.3, z + 0.2], [x + 0.85, y + 0.3, z + 0.32], BLUE, skip=("north", "east", "west", "up", "down"), mat="flat")
        for d in (-1.55, 1.15): a.box([x + d, y - 0.2, z], [x + d + 0.4, y + 0.2, z + 0.2], STEEL, skip=("north",), mat="flat")

    def usb(a, x, y, z):
        a.box([x - 0.6, y - 0.3, z], [x + 0.6, y + 0.3, z + 0.3], STEEL, skip=("north",), mat="flat")
        a.box([x - 0.42, y - 0.14, z + 0.2], [x + 0.42, y + 0.14, z + 0.32], hole, skip=("north", "east", "west", "up", "down"), mat="flat")

    def knob(a, v, y, r, z, color, cap=None, deep=0.7):
        """A round knob from crossed boxes. V counts from the left as a player sees it."""
        x = 16 - v
        for k in (1, 0.72):
            a.box([x - r * k, y - r * (1.72 - k), z - deep], [x + r * k, y + r * (1.72 - k), z], color, skip=("south",))
        if r > 1.1: a.box([x - r * 1.12, y - r * 0.8, z - 0.14], [x + r * 1.12, y + r * 0.8, z], tint(color, 26), skip=("south",)); a.box([x - r * 0.8, y - r * 1.12, z - 0.14], [x + r * 0.8, y + r * 1.12, z], tint(color, 26), skip=("south",))
        if cap: a.box([x - r * 0.55, y - r * 0.55, z - deep - 0.08], [x + r * 0.55, y + r * 0.55, z - deep], cap, skip=("south",), mat="flat")

    def frame(a, x0, y0, x1, y1, z, color, wide=0.4, deep=0.25):
        """Four bars that stand out around a window in the front, which is what lies between the given places"""
        for p, q in (((x0 - wide, y1), (x1 + wide, y1 + wide)), ((x0 - wide, y0 - wide), (x1 + wide, y0)), ((x0 - wide, y0), (x0, y1)), ((x1, y0), (x1 + wide, y1))):
            a.box([*p, z - deep], [*q, z], color, skip=("south",), mat="flat")

    def feet(a, xs, zs, high=0.4, size=1):
        for x in xs:
            for z in zs: a.box([x, 0, z], [x + size, high, z + size], CHIP, skip=("up",))

    def vents(c, edge=2, step=2, upright=False):
        """Slits from edge to edge, one pixel wide, with a bridge of metal in the middle when they are long"""
        def draw(g):
            if upright: [g.rect(x, edge, x + 1, g.h - edge, c) for x in range(edge, g.w - edge, step)]
            else:
                for y in range(edge, g.h - edge, step):
                    if g.w > 19: g.rect(edge, y, g.w // 2 - 1, y + 1, c); g.rect(g.w // 2 + 1, y, g.w - edge, y + 1, c)
                    else: g.rect(edge, y, g.w - edge, y + 1, c)
        return px(draw)

    def dial(g, x0, y0, x1, y1, red=2):
        """The paper of a meter. The numbers stand in an arc and the last ones are red. GearRenderer draws the needle."""
        g.rect(x0, y0, x1, y1, (240, 232, 204)); g.rect(x0, y0, x1, y0 + 1, (206, 196, 164))
        n = x1 - x0 - 2
        for i in range(n):
            up = 1 if 0 < i < n - 1 else 2
            g.dot(x0 + 1 + i, y0 + up, (196, 56, 40) if i >= n - red else (84, 78, 70))

    def screws(g, c, edge=0):
        for x in (edge, g.w - 1 - edge):
            for y in (edge, g.h - 1 - edge): g.dot(x, y, c)

    # Hollowcrafters S-38: a tube receiver from the forties. The hand of the dial is drawn by GearRenderer.
    a = Atlas("hollowcrafters_s38", 256, 4)
    body, gold, brown = (62, 62, 66), (222, 190, 120), (96, 60, 36)

    def front(g):  # A long scale of stations, and below it the slits of the speaker between the knobs
        g.rect(1, 0, g.w - 1, 7, (232, 212, 158)); g.rect(1, 0, g.w - 1, 1, (198, 172, 116))
        for x in range(3, g.w - 3):
            if x % 3 == 0: g.dot(x, 2, brown)
            if x % 4 == 1: g.dot(x, 5, (170, 70, 50))
        g.rect(3, 3, g.w - 3, 4, brown)
        for y in (9, 11): g.rect(9, y, 15, y + 1, (26, 26, 29))
        g.rect(9, 13, 15, 14, gold)

    def lid_(g):  # Slits in the lid, and the warm light of the tubes below
        for y in range(3, g.h - 3, 2): g.rect(3, y, g.w - 3, y + 1, (26, 26, 28))
        for x, y in ((7, 7), (13, 9), (19, 7)): g.rect(x, y, x + 2, y + 1, (232, 130, 50)); g.dot(x, y, (250, 186, 92))
    side = vents((32, 32, 35), 4)
    a.box([1, 0.4, 4], [15, 7.5, 13], body, paint={"north": px(front), "east": side, "west": side}, mat="metal")
    a.box([1.5, 7.5, 4.5], [14.5, 8, 12.5], tint(body, 6), paint={"up": px(lid_, True)}, skip=("down",), mat="metal")
    a.box([1.6, 1, 13], [14.4, 7, 13.06], (54, 44, 36), skip=("north",), paint={"south": px(lambda g: [g.dot(x, y, (28, 22, 18)) for y in range(2, 8, 2) for x in range(6, g.w - 3, 2)])})  # A lid of pressed board
    frame(a, 1.6, 4.1, 14.4, 7.3, 4, gold, 0.35, 0.3)
    knob(a, 3.4, 2.0, 0.95, 4, (30, 28, 28), gold)
    knob(a, 11.5, 2.05, 1.35, 4, (30, 28, 28), gold, 0.9)
    knob(a, 14.1, 1.5, 0.5, 4, (30, 28, 28), None, 0.5)
    socket(a, 3.5, 5, 13, brass); socket(a, 9, 2, 13, jackred); socket(a, 12, 2, 13, jackred)
    feet(a, (2, 13), (5, 11))
    a.save(); placed("hollowcrafters_s38", at(0.8, 2))

    # Kenwoodland TS-440: a transceiver from the eighties. The numbers and the meter are drawn by GearRenderer.
    a = Atlas("kenwoodland_ts440", 256, 4)
    body, face, light = (62, 65, 71), (44, 46, 52), (150, 154, 162)

    def front(g):  # 28 by 12: the switch, the glass of the display and the keys for a frequency
        g.rect(6, 1, 22, 5, (12, 22, 26)); g.rect(6, 1, 22, 2, (6, 12, 15))
        g.rect(1, 1, 4, 3, (92, 96, 104)); g.dot(1, 1, (214, 70, 46)); g.rect(1, 4, 4, 5, (92, 96, 104))
        for y in (1, 3, 5):
            for x in (23, 25): g.dot(x, y, light)
        for x in range(1, 8, 2): g.dot(x, 6, light)
        g.rect(1, 10, 3, 11, light)
        for x in (19, 22, 25): g.dot(x, 11, (200, 200, 196))

    def top(g):  # The speaker, and slits above the output stage
        for y in range(4, 10, 2): g.rect(4 + y % 4 // 2, y, 11, y + 1, (30, 32, 36))
        for y in range(4, g.h - 3, 2): g.rect(16, y, g.w - 3, y + 1, (30, 32, 36))
    a.box([1, 0.4, 3.2], [15, 6.5, 4.4], face, paint={"north": px(front)})
    a.box([1.2, 0.5, 4.4], [14.8, 6.3, 13.2], body, paint={"up": px(top, True)}, skip=("north",), mat="metal")
    a.box([1.6, 0.7, 13.2], [14.4, 3.1, 14], tint(body, -14), skip=("north",), mat="metal")
    a.box([1.6, 3.1, 13.2], [5, 6, 14], tint(body, -14), skip=("north", "down"), mat="metal")
    for i in range(7): a.box([5.7 + i * 1.3, 3.1, 13.2], [6.3 + i * 1.3, 6, 14], (36, 38, 42), skip=("north", "down"), mat="flat")  # The heat sink
    frame(a, 4.4, 4.2, 11.8, 6.15, 3.2, (30, 31, 35), 0.25, 0.2)
    knob(a, 8, 2.15, 1.45, 3.2, (28, 29, 33), (52, 54, 60), 0.75)
    for v, y in ((10.8, 1.3), (12.3, 1.3), (13.8, 1.3), (10.8, 2.9), (12.3, 2.9), (13.8, 2.9)): knob(a, v, y, 0.45, 3.2, (24, 25, 28), (112, 116, 124), 0.4)
    a.box([12.7, 1.6, 2.95], [13.9, 2.4, 3.2], SILVER, skip=("south",), mat="flat"); a.box([12.9, 1.4, 2.95], [13.7, 2.6, 3.2], SILVER, skip=("south",), mat="flat")  # For the microphone
    a.box([13.0, 1.7, 2.93], [13.6, 2.3, 2.95], hole, skip=("south",), mat="flat")
    socket(a, 3.5, 4.5, 14, brass); socket(a, 6, 2, 14, jackred); socket(a, 9, 2, 14, jackred); socket(a, 12, 2, 14, jackred)
    feet(a, (2, 13), (4, 12))
    a.save(); placed("kenwoodland_ts440", at(0.8, 2))

    # The small radios share the places of the numbers and the meter behind glass, a switch below them and one big knob. See GearRenderer.small.
    def small_radio(name, trim, knobs, extra, shell):
        a = Atlas(name, 256, 4)

        def front(g):  # 20 by 7
            g.rect(1, 0, 13, 5, (12, 15, 15)); g.rect(1, 0, 13, 1, (6, 8, 8))
            extra(g)
        shell(a, px(front))
        frame(a, 6.5, 1.72, 12.5, 3.75, 4, trim, 0.2, 0.15)
        knob(a, 11.1, 2.1, 1.1, 4, knobs, tint(knobs, 24), 0.6)
        socket(a, 4.5, 2.2, 12, brass); socket(a, 8, 1.6, 12, jackred); socket(a, 11, 1.6, 12, jackred)
        a.save(); placed(name, at(1.05, 4))

    def cb(a, front):  # Chrome around the front, and the bracket under a dashboard with its two thumbscrews
        c = (62, 58, 54)
        a.box([3, 0.3, 4], [13, 4, 5], (44, 41, 38), paint={"north": front})
        a.box([3.2, 0.4, 5], [12.8, 3.8, 12], c, paint={"up": vents((36, 33, 30), 3), "east": vents((36, 33, 30), 2), "west": vents((36, 33, 30), 2)}, skip=("north",), mat="metal")
        for p, q in (([2.9, 4, 3.8], [13.1, 4.15, 5]), ([2.9, 0.15, 3.8], [13.1, 0.3, 5])): a.box(p, q, (206, 208, 212), mat="flat")
        for x in (2.85, 12.8):
            a.box([x, 0, 7], [x + 0.35, 2.6, 9.4], (92, 94, 98), mat="metal")
        for x in (2.4, 13.15): a.box([x, 1.4, 7.7], [x + 0.45, 2.4, 8.7], (34, 33, 33), mat="flat")

    def car(a, front):  # A front that comes off, and fins of cast metal behind it
        c = (46, 48, 54)
        a.box([3, 0.2, 4], [13, 4, 5], (30, 31, 35), paint={"north": front})
        a.box([3.4, 0.3, 5], [12.6, 3.4, 12], c, skip=("north",), mat="metal")
        for i in range(7): a.box([3.4 + i * 1.44, 3.4, 5.6], [3.96 + i * 1.44, 3.9, 12], tint(c, 8), skip=("down",), mat="flat")
        for x in (3.05, 12.6): a.box([x, 1.2, 6.5], [x + 0.35, 2.4, 10.5], (34, 36, 40), mat="flat")

    def scanner(a, front):  # Light plastic with a dark front, and a grille above the speaker in the lid
        c = (196, 192, 180)
        a.box([3, 0.3, 4], [13, 4, 4.8], (60, 62, 68), paint={"north": front})
        a.box([3, 0.3, 4.8], [13, 3.6, 12], c, skip=("north",), paint={"up": px(lambda g: [g.dot(x, y, (112, 108, 98)) for y in range(4, 11) for x in range(6 + y % 2, 14, 2)])})
        a.box([3, 3.6, 4.8], [13, 4, 6.2], c, skip=("north", "down"))
        feet(a, (3.5, 11.5), (4.8, 10.6), 0.3)

    def cb_front(g):
        g.rect(1, 6, 4, 7, (206, 208, 212)); g.dot(1, 6, (214, 70, 46))
        for x in (6, 8): g.dot(x, 6, (180, 176, 166))
        g.rect(14, 0, 19, 1, (226, 150, 50))

    def car_front(g):
        g.rect(1, 6, 3, 7, (110, 114, 122)); g.dot(1, 6, (230, 70, 50))
        for x in range(4, 12, 2): g.rect(x, 6, x + 1, 7, (86, 90, 98))
        g.dot(18, 0, (230, 70, 50))

    def scanner_front(g):
        g.rect(1, 6, 3, 7, (214, 70, 46))
        for x in range(4, 13, 2): g.dot(x, 6, (226, 226, 220))
        g.dot(18, 0, (226, 226, 220)); g.dot(18, 6, (226, 226, 220))
    small_radio("midlantern_cb", (206, 208, 212), (30, 30, 33), cb_front, cb)
    small_radio("icoal_mobile", (62, 65, 72), (52, 54, 60), car_front, car)
    small_radio("redstone_shack_scanner", (120, 124, 132), (34, 35, 40), scanner_front, scanner)

    # The Kenwoodland boxes between a radio and its antenna. Needles and lamps are drawn by GearRenderer.
    case, orange, front_, slot = (62, 65, 72), (240, 122, 48), (44, 46, 52), (32, 34, 38)
    a = Atlas("amethytron_amplifier", 256, 4)

    def front(g):  # 28 by 13: the meter, a crystal as the badge, and two big tubes behind a window
        dial(g, 4, 2, 11, 7)
        g.art(12, 2, ("..g..", ".glg.", "ggldg", ".gdg.", "..d.."), {"g": orange, "l": (255, 176, 110), "d": (170, 74, 24)})
        g.rect(18, 2, 26, 8, (30, 20, 18))
        for x in (19, 23): g.rect(x, 3, x + 2, 8, (104, 64, 46)); g.dot(x, 4, (196, 150, 120)); g.rect(x, 7, x + 2, 8, (60, 60, 66))

    def behind(g):
        for i in (0, 1): g.ring(g.w / 2, g.h / 2, 4.6 - i * 2.4, (198, 200, 206), 0.9)
    a.box([1, 0.4, 3], [15, 7, 3.8], front_, paint={"north": px(front)}, mat="metal")
    a.box([1.3, 0.5, 3.8], [14.7, 6.8, 14], case, paint={"up": vents(slot, 3), "east": vents(slot, 3), "west": vents(slot, 3),
                                                       "south": px(lambda g: (fan(g, g.w / 2, g.h / 2, 5, (110, 114, 122), (72, 74, 84)), behind(g)))}, skip=("north",), mat="metal")
    frame(a, 9.55, 3.45, 12.95, 5.95, 3, (84, 88, 96), 0.2, 0.2); frame(a, 2, 2.9, 6.1, 6.1, 3, (84, 88, 96), 0.2, 0.2)
    for v in (5.2, 8, 10.6): knob(a, v, 1.7, 0.8, 3, (28, 29, 33), orange, 0.6)
    for x in (0.7, 14.9): a.box([x, 1.8, 2.3], [x + 0.4, 5.6, 2.7], SILVER, mat="flat"); a.box([x, 1.8, 2.7], [x + 0.4, 2.3, 3.1], SILVER, mat="flat"); a.box([x, 5.1, 2.7], [x + 0.4, 5.6, 3.1], SILVER, mat="flat")
    socket(a, 4, 4, 14, brass, 0.7); socket(a, 12, 4, 14, brass, 0.7)
    feet(a, (2, 13), (4, 12))
    a.save(); placed("amethytron_amplifier", at(0.8, 2))

    a = Atlas("amethytron_tuner", 256, 4)

    def front(g):  # 20 by 7
        dial(g, 2, 1, 8, 5)
        for x in (10, 12, 15, 17): g.dot(x, 1, (116, 120, 128))
        g.rect(14, 6, 18, 7, orange)
    a.box([3, 0.3, 4], [13, 4, 4.7], front_, paint={"north": px(front)}, mat="metal")
    a.box([3.2, 0.4, 4.7], [12.8, 3.8, 12], case, paint={"up": vents((116, 120, 128), 3)}, skip=("north",), mat="metal")
    frame(a, 9.05, 1.6, 12, 3.5, 4, (84, 88, 96), 0.2, 0.15)
    knob(a, 8.7, 2.2, 0.85, 4, (28, 29, 33), orange, 0.6); knob(a, 11.2, 2.2, 0.85, 4, (28, 29, 33), orange, 0.6)
    socket(a, 5, 2, 12, brass); socket(a, 11, 2, 12, brass)
    a.box([7.6, 1.4, 12], [8.4, 2.2, 12.2], STEEL, skip=("north",), mat="flat"); a.box([7.8, 1.5, 12.2], [8.2, 2.1, 12.5], STEEL, skip=("north",), mat="flat")  # The screw for the ground
    feet(a, (3.5, 11.5), (4.8, 10.6), 0.3)
    a.save(); placed("amethytron_tuner", at(1.05, 4))

    a = Atlas("amethytron_switch", 256, 4)

    def front(g):  # A mark for each antenna around the knob
        g.rect(1, 0, g.w - 1, g.h, (44, 46, 52))
        for x, y in ((3, 3), (4, 1), (g.w - 5, 1), (g.w - 4, 3)): g.dot(x, y, (150, 154, 162))
        g.rect(g.w - 4, g.h - 1, g.w - 2, g.h, orange)
    a.box([4.4, 0.4, 6], [11.6, 3, 11], case, paint={"north": px(front), "up": px(lambda g: g.rect(2, 7, 6, 8, orange), True)}, mat="metal")
    a.box([4, 0, 6.4], [12, 0.4, 10.6], tint(case, -20), mat="metal", paint={"up": px(lambda g: screws(g, (110, 114, 122)))})
    knob(a, 8, 1.1, 0.75, 6, (28, 29, 33), orange, 0.6)
    for x in (5.2, 7.1, 8.9, 10.8): socket(a, x, 1.5, 11, brass, 0.45)
    a.save(); placed("amethytron_switch", at(1.2, 5))

    # Kenwoodland paddle: two levers in a bridge of brass on a heavy base, with an orange finger piece on each.
    a = Atlas("vibroblock_paddle", 256, 4)
    a.box([5.5, 0.2, 6.5], [10.5, 1.2, 11], (66, 68, 76), mat="metal", paint={"up": px(lambda g: screws(g, (150, 154, 162), 1))})
    feet(a, (5.8, 9.4), (6.8, 9.9), 0.2, 0.8)
    a.box([6.4, 1.2, 8.7], [7.1, 2.9, 9.7], brass, mat="metal"); a.box([8.9, 1.2, 8.7], [9.6, 2.9, 9.7], brass, mat="metal")
    a.box([6.4, 2.9, 8.7], [9.6, 3.2, 9.7], tint(brass, 16), mat="metal"); a.box([7.7, 1.2, 8.9], [8.3, 2.9, 9.5], tint(brass, -24))
    for x, d in ((7.2, -0.1), (8.5, 0.1)):
        a.box([x, 1.7, 5.9], [x + 0.3, 2.3, 10.2], (196, 200, 206), mat="flat")
        a.box([x + d - 0.05, 1.3, 4.5], [x + d + 0.35, 2.8, 6.1], (240, 122, 48)); a.box([x + d - 0.05, 1.5, 4.3], [x + d + 0.35, 2.6, 4.5], (240, 122, 48), mat="flat")
    for x in (5.9, 9.5):  # A post on each side, with the screw that sets the gap
        a.box([x, 1.2, 7.2], [x + 0.6, 2.4, 7.8], tint(brass, 10))
        a.box([5.6 if x < 8 else 8.85, 1.85, 7.35], [7.15 if x < 8 else 10.4, 2.15, 7.65], STEEL, mat="flat")
    socket(a, 8, 0.8, 11, jackred, 0.4)
    a.save(); placed("vibroblock_paddle", at(1.6, 7))

    # Redstone Shack speaker: walnut around a front of dark cloth.
    a = Atlas("redstone_shack_speaker", 256, 4)
    walnut = (112, 74, 48)

    def cones(g):  # 12 by 20: the small one for the high notes above the big one
        for y in range(g.h):
            for x in range(g.w): g.dot(x, y, (50, 46, 43) if (x + y) % 2 else (60, 55, 51))
        g.disk(6, 4.5, 2.6, (30, 29, 30)); g.disk(6, 4.5, 1.1, (166, 164, 160))
        g.disk(6, 13, 5.2, (30, 29, 30)); g.ring(6, 13, 3.4, (58, 57, 60)); g.disk(6, 13, 1.6, (92, 91, 94)); g.dot(5, 12, (136, 135, 138))
    grain = px(lambda g: [g.rect((y * 5) % 4, y, g.w - (y * 3) % 5, y + 1, tint(walnut, -16)) for y in range(2, g.h - 1, 3)])
    a.box([4.5, 0, 5.4], [11.5, 11, 11], walnut, paint={"east": grain, "west": grain, "up": grain}, mat="wood")
    a.box([5, 0.5, 5.3], [11, 10.5, 5.4], (50, 46, 43), skip=("south", "up", "down", "east", "west"), paint={"north": px(cones)}, mat="flat")
    for p, q in (([4.5, 10.5, 5], [11.5, 11, 5.4]), ([4.5, 0, 5], [11.5, 0.5, 5.4]), ([4.5, 0.5, 5], [5, 10.5, 5.4]), ([11, 0.5, 5], [11.5, 10.5, 5.4])): a.box(p, q, tint(walnut, 8), skip=("south",), mat="wood")
    a.box([5.3, 0.8, 5.2], [6.4, 1.2, 5.3], (206, 60, 46), skip=("south",), mat="flat")
    a.box([6.5, 0.9, 11], [9.5, 3.1, 11.05], (40, 38, 38), skip=("north",))
    socket(a, 8, 2, 11, jackred)
    a.save(); placed("redstone_shack_speaker", at(0.95, 1))

    # Antennas
    alu, green = (196, 201, 208), (76, 138, 70)

    def foot(a, top):
        """A plate on the floor, a clamp and the mast. The cable comes in at the box on the side."""
        a.box([6, 0, 6], [10, 0.5, 10], (96, 100, 106), paint={"up": px(lambda g: screws(g, (44, 46, 50), 1))}, mat="metal")
        a.box([6.6, 0.5, 6.6], [9.4, 0.9, 9.4], (110, 114, 120), skip=("down",), mat="metal")
        a.box([7.1, 0.9, 7.1], [8.9, 2.6, 8.9], green, skip=("down",))
        a.box([7.4, 2.6, 7.4], [8.6, top, 8.6], alu, skip=("down",), mat="metal")
        a.box([7.4, 0.9, 8.9], [8.6, 2.1, 9.65], (74, 77, 84), skip=("north",))
        socket(a, 8, 1.5, 9.65, brass, 0.4)
        a.box([7.8, 2.1, 8.6], [8.2, top - 0.2, 9], (38, 40, 46), skip=("north",), mat="flat")  # The cable on its way up, tied to the mast
        for y in ([5.4, 9.8] if top > 11 else [5.2]): a.box([7.25, y, 7.25], [8.75, y + 0.5, 9.1], (206, 204, 194), mat="flat")
    copper = px(lambda g: [g.rect(0, y, g.w, y + 1, (196, 126, 66)) for y in range(1, g.h - 1, 2)])
    whip = lambda a: [a.box([7, 9, 7], [9, 11.5, 9], (58, 61, 68), paint={k: copper for k in ("north", "south", "east", "west")}),
                      a.box([7.4, 11.5, 7.4], [8.6, 12.2, 8.6], brass, skip=("down",)), a.box([7.5, 12.2, 7.5], [8.5, 22, 8.5], alu, skip=("down",), mat="metal"), a.box([7.64, 22, 7.64], [8.36, 31.3, 8.36], alu, skip=("down",), mat="flat"), a.box([7.55, 31.3, 7.55], [8.45, 32, 8.45], (214, 60, 46), mat="flat"),
                      *(a.box(p, q, alu, turn=turn, mat="flat") for p, q, turn in (([8, 8.7, 7.8], [14, 9.1, 8.2], ("z", -22.5, (8, 9, 8))), ([2, 8.7, 7.8], [8, 9.1, 8.2], ("z", 22.5, (8, 9, 8))), ([7.8, 8.7, 8], [8.2, 9.1, 14], ("x", 22.5, (8, 9, 8))), ([7.8, 8.7, 2], [8.2, 9.1, 8], ("x", -22.5, (8, 9, 8)))))]

    def beam(a):
        a.box([7.6, 15.4, -9], [8.4, 16.2, 25], alu, mat="metal")
        for z, half, c in ((-7, 8.5, alu), (0, 9.5, alu), (8, 10.5, alu), (15, 11.5, (214, 60, 46)), (23, 13, alu)):
            a.box([8 - half * 0.6, 16.15, z - 0.3], [8 + half * 0.6, 16.75, z + 0.3], c, mat="flat"); [a.box([min(8 + s * half * 0.6, 8 + s * half), 16.25, z - 0.2], [max(8 + s * half * 0.6, 8 + s * half), 16.65, z + 0.2], tint(c, -10), mat="flat") for s in (-1, 1)]; a.box([7.3, 15.3, z - 0.5], [8.7, 16.8, z + 0.5], (74, 77, 84), mat="flat")
    # The places on a wall are those in Aerial.java. The head of the first doesn't turn.
    aerial("cactuscraft_whip", 9, 6, whip, 0.45, -3.6, fixed=True, foot=foot)
    aerial("cactuscraft_beam", 14, -4, beam, 0.46, -2, foot=foot, cap=(70, 74, 80))
    antennas(foot)

    # Xerocks 32: a teletype with a punch for tape on its left. The paper and the head are drawn by GearRenderer.
    a = Atlas("tellystone_33", 256, 4)
    body, trim, key = (206, 198, 172), (128, 124, 112), (60, 62, 68)

    def row(n):  # Round keys, one row to a step
        def draw(g):
            for i in range(10):
                x = 1 + i * 2 + n % 2
                if n == 3 and i in (0, 1, 8, 9): continue
                g.dot(x, g.h - 1, (194, 59, 46) if i in (0, 9) else key)
            if n == 3: g.rect(6, g.h - 1, 16, g.h, key)
        return px(draw, True)
    a.box([1, 0, 2], [15, 3, 7], body, paint={"north": px(lambda g: g.rect(2, g.h - 2, g.w - 2, g.h - 1, trim))})
    a.box([1.4, 3, 2.3], [12.4, 3.2, 6], tint(trim, -20), skip=("down",))
    for i in range(4): a.box([1.7, 3.2, 2.5 + i * 0.85], [12.1, 3.5 + i * 0.3, 3.35 + i * 0.85], trim, skip=("down",), paint={"up": row(3 - i)}, mat="flat")
    a.box([12.7, 3, 2.5], [14.8, 4.2, 6], (92, 94, 100), skip=("down",), mat="metal", paint={"up": px(lambda g: (g.rect(1, 0, 3, g.h, (236, 214, 120)), [g.dot(1 + y % 2, y, (92, 74, 30)) for y in range(0, g.h, 2)]), True)})
    a.box([1, 0, 7], [15, 8.2, 14], body, paint={"north": px(lambda g: (g.rect(3, 2, g.w - 3, 8, (40, 41, 46)), g.rect(3, 6, g.w - 3, 7, (150, 152, 158)))), "south": vents(trim, 4)})
    for x in (1, 13.4): a.box([x, 3, 6], [x + 1.6, 8.2, 7], body, skip=("south", "down"))
    a.box([2.6, 7, 6], [13.4, 8.2, 7], body, skip=("south", "east", "west"), paint={"north": px(lambda g: g.rect(1, 1, 7, 2, (194, 59, 46)))})
    a.box([2.6, 8.2, 8.8], [13.4, 8.9, 10.6], (28, 29, 33), skip=("down",)); a.box([2.6, 8.9, 9.2], [13.4, 9.2, 10.2], (28, 29, 33), skip=("down",))
    for x in (1.9, 13.4): a.box([x, 8, 9.2], [x + 0.7, 9.2, 10.2], (150, 152, 158))
    socket(a, 8, 2, 14, jackred)
    a.save(); placed("tellystone_33", at(0.75, 1.5))

    # Xerocks telecopier: a flat bed with glass. The photos are drawn by GearRenderer.
    a = Atlas("xerocks_telecopier", 256, 4)
    body, stripe = (216, 214, 206), (194, 59, 46)

    def front(g):  # The slit where the paper comes out, with the shadow under its lip
        g.rect(4, 2, g.w - 4, 4, (34, 35, 40)); g.rect(4, 4, g.w - 4, 5, (238, 236, 230))
        g.rect(2, 6, 6, 7, (60, 62, 70))

    def glass(g):  # The rulers along the bed, and under the glass the carriage with its lamp
        g.rect(1, 1, g.w - 1, g.h - 1, (232, 230, 222)); g.rect(2, 2, g.w - 2, g.h - 2, (112, 144, 152))
        for x in range(3, g.w - 2, 3): g.dot(x, 1, (120, 118, 112))
        g.rect(2, 5, g.w - 2, 8, (74, 98, 106)); g.rect(3, 6, g.w - 3, 7, (206, 226, 222))
    a.box([1.5, 0, 2], [14.5, 1.2, 14], stripe); a.box([1.5, 1.2, 2], [14.5, 4.6, 14], body, paint={"north": px(front), "up": px(glass, True)}, skip=("down",))
    a.box([2, 4.6, 12.8], [14, 6, 13.8], tint(body, -12), paint={"north": px(lambda g: g.rect(1, 1, g.w - 1, 2, (60, 62, 70)))})
    for x in (3.4, 11.2): a.box([x, 4.6, 12.3], [x + 1.4, 5.4, 12.8], (74, 77, 84), skip=("down", "south"))
    a.box([10.2, 4.6, 2.3], [13.8, 4.95, 3.5], (60, 62, 68), skip=("down",), mat="flat")
    for x, c in ((12, (100, 210, 100)), (11.1, (226, 172, 48)), (10.4, (226, 226, 220))): a.box([x, 4.95, 2.6], [x + 0.55, 5.1, 3.2], c, skip=("down",), mat="flat")
    a.box([5.5, 0.8, 14], [10.5, 3.2, 14.05], (60, 62, 70), skip=("north",))
    socket(a, 8, 2, 14, jackred)
    a.save(); placed("xerocks_telecopier", at(0.8, 2.5))

    # Redstone Shack TNC-1200: the box between a radio and a serial port. Its lights are drawn by GearRenderer.
    a = Atlas("quartztronics_tnc", 256, 4)
    body, red = (74, 76, 82), (186, 50, 40)
    a.box([4.2, 0.3, 5.4], [11.8, 2.5, 11.7], body, paint={"up": px(lambda g: (g.rect(2, 2, 6, 3, red), g.rect(2, 4, 9, 5, tint(body, 30)), [g.rect(3, y, 12, y + 1, tint(body, -34)) for y in (8, 10)]), True)}, mat="metal")
    a.box([4, 0.2, 5], [12, 2.6, 5.4], (34, 35, 39), paint={"north": px(lambda g: (g.rect(1, 3, 15, 4, red), g.rect(1, 1, 4, 2, (214, 210, 220)), g.dot(5, 2, (120, 116, 128)), g.dot(6, 2, (120, 116, 128))))})
    a.box([4, 0.2, 11.7], [12, 2.6, 12], (34, 35, 39))
    serial(a, 6, 1.4, 12); socket(a, 10, 1.4, 12, jackred)
    feet(a, (4.5, 10.5), (5.5, 10.5), 0.2)
    a.save(); placed("quartztronics_tnc", at(1.15, 5))

    # Redstone Shack SmartStone: a finned metal stick with an antenna socket and USB. Its light is drawn by GearRenderer.
    a = Atlas("netherelec_sdr", 256, 4)
    body = (168, 46, 38)
    a.box([6.2, 0.1, 5.4], [9.8, 1.2, 11.6], body, mat="metal", paint={k: px(lambda g: g.rect(0, 1, g.w, 2, tint(body, -26))) for k in ("east", "west")})
    # Fins along the whole body, and a small plate between them
    for x in (6.2, 6.8, 8.9, 9.5): a.box([x, 1.2, 5.4], [x + 0.3, 1.6, 11.6], tint(body, 10), skip=("down", "north", "south"), mat="metal")
    a.box([7.3, 1.2, 6.6], [8.7, 1.4, 10.4], (52, 48, 54), skip=("down",), paint={"up": px(lambda g: (g.rect(0, 1, g.w, 3, (232, 228, 218)), g.rect(1, 4, 2, g.h - 1, (150, 146, 150))), True)}, mat="flat")
    ends = px(lambda g: screws(g, (150, 154, 162), 0))
    a.box([6.1, 0, 5], [9.9, 1.7, 5.4], (62, 60, 68), paint={"north": ends}, mat="metal"); a.box([6.1, 0, 11.6], [9.9, 1.7, 12], (62, 60, 68), paint={"south": ends}, mat="metal")
    usb(a, 7.1, 0.9, 12); socket(a, 9, 0.9, 12, brass, 0.5)
    a.save(); placed("netherelec_sdr", at(1.6, 6))

    # Stony studio camera: a tripod, and on it the head that GearRenderer turns, with a lens that comes out
    a = Atlas("stony_studiocam", 256, 4)
    tube, dark = (150, 154, 162), (44, 46, 52)

    def tripod(a):
        for p, q, turn in (([7.6, 0, 9.4], [8.4, 9.6, 10.2], ("x", -22.5, (8, 10, 8))), ([10.2, 0, 7.4], [11, 9.6, 8.2], ("z", 22.5, (8, 10, 8))), ([5, 0, 7.4], [5.8, 9.6, 8.2], ("z", -22.5, (8, 10, 8)))):
            dx, dz = (2 if turn[0] == "z" and turn[1] > 0 else -2 if turn[0] == "z" else 0), (2 if turn[0] == "x" else 0)
            leg = lambda y0, y1, grow, c: a.box([p[0] - dx - grow, y0, p[2] - dz - grow], [q[0] - dx + grow, y1, q[2] - dz + grow], c, turn=turn, mat="flat")
            leg(0.9, 5, 0, tube); leg(4.8, 9.6, 0.2, dark); leg(4.6, 5.4, 0.35, (92, 95, 102)); leg(0.2, 0.9, 0.2, CHIP)
        a.box([7.5, 2.6, 7.5], [8.5, 9.4, 8.5], tube, mat="metal"); a.box([6.8, 8.6, 6.8], [9.2, 9.4, 9.2], dark)
        a.box([6.4, 9.4, 6.4], [9.6, 10.2, 9.6], (92, 95, 102)); a.box([6.9, 10.2, 6.9], [9.1, 10.6, 9.1], dark)
        a.box([7.1, 0.2, 7.1], [8.9, 2.6, 10], dark, paint={"up": px(lambda g: g.dot(1, 1, (214, 56, 40)))})  # The cable comes in at a box between the legs
        socket(a, 8, 1.4, 10, video, 0.5)
    tripod(a)
    a.save(); placed("stony_studiocam", None)
    legs = len(a.elements)

    def side(g):  # A stripe along the body, the maker's plate, and slits for air
        g.rect(0, 5, g.w, 6, (36, 84, 156)); g.rect(2, 2, 6, 3, (70, 72, 80))
        for x in range(8, 13, 2): g.rect(x, 2, x + 1, 4, (128, 126, 120))
    a.box([6.1, 10.6, 3], [9.9, 14.4, 10], (212, 210, 200), paint={"east": px(side), "west": px(side), "south": px(lambda g: (g.rect(1, 1, 3, 3, (60, 62, 70)), g.dot(5, 1, (214, 56, 40)), g.dot(5, 3, video), g.dot(5, 5, video)))})
    a.box([6.4, 14.4, 5], [9.6, 14.7, 9.6], (188, 186, 176), skip=("down",))
    a.box([6.8, 11.3, 2.2], [9.2, 13.7, 3], dark); a.box([6.6, 11.1, 2.6], [9.4, 13.9, 3], (78, 80, 88), mat="flat")
    a.box([6.7, 14.7, 6.6], [7.3, 15.2, 7.4], (92, 95, 102)); a.box([6.2, 15.2, 5.2], [7.8, 16, 10.4], dark, paint={"south": px(lambda g: g.rect(1, 0, 2, 1, (90, 150, 190)))})
    head = a.elements[:]
    a.elements = []
    a.box([6.4, 10.9, 0.2], [9.6, 14.1, 1.4], (60, 62, 70), paint={"north": px(lambda g: (g.disk(3, 3, 3, (30, 32, 38)), g.disk(3, 3, 2.3, (30, 48, 92)), g.dot(1, 1, (150, 186, 230)), g.dot(2, 1, (92, 128, 190)), g.dot(4, 4, (60, 44, 110))))})
    a.box([7, 11.5, 1.4], [9, 13.5, 6], tint(dark, 18), skip=("north", "south"))
    lens = a.elements[:]
    a.elements = []
    a.box([8.5, 14.7, 3.6], [9.5, 15.2, 4.6], (214, 56, 40), skip=("down",), mat="flat")
    lamp = a.elements[:]
    a.save_texture()
    a.elements = head[legs:]; a.model("block/stony_studiocam_head"); a.elements = lens; a.model("block/stony_studiocam_lens")
    a.elements = head + lens + lamp
    a.model("item/stony_studiocam", display={"gui": {"rotation": [20, 215, 0], "translation": [0, -0.6, 0], "scale": [0.72] * 3}})

    # Stony Trinibrick: a television. The picture is drawn by GearRenderer.
    a = Atlas("stony_trinibrick", 256, 4)
    body = (52, 53, 60)

    def front(g):  # 28 by 24: the tube, slits of the speaker below it, and a column of controls
        g.rect(2, 2, 24, 20, (18, 19, 23)); g.rect(3, 3, 23, 18, (34, 40, 42))
        for i in range(5): g.rect(4 + i, 4 + i, 8 - i // 2, 5 + i, (58, 68, 70)) if i < 3 else None
        for y in (20, 22): g.rect(3, y, 15, y + 1, (24, 25, 29))
        g.rect(17, 21, 23, 22, (190, 192, 198))
        for y in (13, 16): g.rect(25, y, 27, y + 1, (120, 122, 130)); g.rect(25, y + 1, 27, y + 2, (34, 35, 40))
    a.box([1, 0.4, 2], [15, 12.5, 5], body, paint={"north": px(front)})
    a.box([1.4, 0.7, 5], [14.6, 12, 7.6], tint(body, -6), paint={"up": vents((28, 29, 33), 2)}, skip=("north",))
    side = vents((28, 29, 33), 2, 2, True)
    a.box([2.4, 0.8, 7.6], [13.6, 10.6, 11.4], tint(body, -6), paint={"east": side, "west": side}, skip=("north",))
    a.box([2.6, 9.7, 7.4], [13.4, 11.2, 11.6], tint(body, -2), turn=("x", 22.5, (8, 11.2, 7.4)), paint={"up": vents((28, 29, 33), 2)}, skip=("north", "down"))
    a.box([4.6, 4.6, 11.4], [11.4, 8.6, 14], tint(body, -12), paint={"south": vents((24, 25, 29), 2)}, skip=("north",))
    a.box([3, 1.4, 11.4], [12.4, 4.6, 14.1], tint(body, -4), paint={"south": px(lambda g: g.rect(1, 1, 5, 2, (150, 152, 158)))})
    frame(a, 3.5, 3.3, 14, 11.2, 2, tint(body, 14), 0.35, 0.3)
    for y in (9.2, 7.6): knob(a, 14, y, 0.55, 2, (150, 153, 160), (196, 198, 204), 0.4)
    socket(a, 4, 3, 14.1, brass); socket(a, 8, 3, 14.1, video); socket(a, 11, 3, 14.1, video)
    feet(a, (2, 13), (3,)); feet(a, (3, 12), (9.6,), 0.8)
    a.save(); placed("stony_trinibrick", at(0.74, 0))

    # Stony Vegarock: the large, flat and very expensive one. Silver, with a speaker on each side of the buttons.
    a = Atlas("stony_vegarock", 512, 4)
    body, silver = (58, 60, 68), (172, 176, 184)

    def front(g):  # 31 by 29
        g.rect(2, 1, g.w - 2, 21, (18, 19, 23))
        g.rect(12, 22, 20, 23, (52, 54, 62))
        for x in range(2, 14, 2): g.rect(x, 24, x + 1, 28, (92, 95, 104))
    a.box([0.2, 0.3, 1.5], [15.8, 14.6, 4], silver, paint={"north": px(front)}, mat="metal")
    a.box([0.6, 0.5, 4], [15.4, 14.2, 7.4], body, paint={"up": vents((32, 33, 38), 2)}, skip=("north",))
    side = vents((32, 33, 38), 2, 2, True)
    a.box([2, 0.6, 7.4], [14, 12, 11.6], tint(body, -6), paint={"east": side, "west": side}, skip=("north",))
    a.box([2.2, 11.4, 7.2], [13.8, 13.2, 11.7], tint(body, -2), turn=("x", 22.5, (8, 13.2, 7.2)), paint={"up": vents((32, 33, 38), 2)}, skip=("north", "down"))
    a.box([4.4, 5.2, 11.4], [11.6, 10, 13.9], tint(body, -12), paint={"south": vents((26, 27, 32), 2)}, skip=("north",))
    a.box([2.6, 1.2, 11.4], [13.2, 5, 14.1], tint(body, -4), paint={"south": px(lambda g: g.rect(1, 1, 6, 2, (150, 152, 158)))})
    frame(a, 1.6, 4.15, 14.4, 13.8, 1.5, (44, 46, 53), 0.3, 0.2)
    for v in (9.95, 11.15, 12.35, 13.55): a.box([15.05 - v, 1.4, 1.2], [16 - v, 2.6, 1.5], (206, 210, 216), paint={"north": px(lambda g: g.dot(0, 1, (84, 88, 98)))}, skip=("south",), mat="flat")
    a.box([7.55, 0.9, 1.35], [8.45, 1.8, 1.5], (44, 46, 53), skip=("south",), mat="flat")
    socket(a, 4, 3, 14.1, brass); socket(a, 8, 3, 14.1, video); socket(a, 11, 3, 14.1, video)
    feet(a, (1, 14), (2.4,), 0.3); feet(a, (3, 12), (10,), 0.6)
    a.save(); placed("stony_vegarock", at(0.68, 0))

    # Daewood: a television with a video recorder under the tube
    a = Atlas("daewood_combo", 512, 4)
    body = (42, 43, 49)

    def front(g):  # 28 by 27
        g.rect(2, 1, 26, 19, (16, 17, 21))
        for y in range(19, 23, 2):
            for x in range(24, 27, 2): g.dot(x, y, (20, 21, 25))
        g.rect(11, 18, 17, 19, (190, 192, 198))
        g.rect(1, 20, 19, 23, (24, 25, 30))
        g.rect(1, 23, 27, 24, tint(body, 14))
    a.box([1, 0.4, 2], [15, 14, 5.4], body, paint={"north": px(front)})
    a.box([1.3, 0.6, 5.4], [14.7, 13.5, 8], tint(body, -6), paint={"up": vents((22, 23, 27), 2)}, skip=("north",))
    side = vents((22, 23, 27), 2, 2, True)
    a.box([2.4, 4.4, 8], [13.6, 11.7, 11.6], tint(body, -6), paint={"east": side, "west": side}, skip=("north",))
    a.box([2.6, 11, 7.8], [13.4, 12.8, 11.7], tint(body, -2), turn=("x", 22.5, (8, 12.8, 7.8)), paint={"up": vents((22, 23, 27), 2)}, skip=("north", "down"))
    a.box([1.5, 0.6, 8], [14.5, 4.6, 13.6], tint(body, -4), paint={"south": px(lambda g: (g.rect(1, 1, 6, 2, (150, 152, 158)), [g.rect(x, 1, x + 1, 3, (22, 23, 27)) for x in range(12, g.w - 2, 2)]))}, skip=("north",))
    frame(a, 2.5, 5.0, 13.5, 13.3, 2, tint(body, 12), 0.35, 0.3)
    # The flap of the slot, with the mark of the tapes that fit
    a.box([6.6, 2.9, 1.85], [14.2, 4.2, 2], (30, 31, 37), paint={"north": px(lambda g: (g.rect(0, 0, g.w, 1, (54, 56, 64)), g.rect(1, 1, 4, 2, (196, 198, 204))))}, skip=("south",), mat="flat")
    key = (84, 87, 96)
    marks = {4.25: [(1, 0), (1, 1)], 5.55: [(0, 1), (1, 0)], 6.85: [(0, 0), (1, 1)], 8.15: [(1, 0), (0, 1)], 9.45: []}
    for v, dots in marks.items():
        a.box([16 - v - 1.15, 0.8, 1.7], [16 - v, 1.9, 2], (178, 58, 46) if v == 9.45 else key, paint={"north": px(lambda g, dots=dots: [g.dot(x, y, (212, 214, 220)) for x, y in dots])}, skip=("south",), mat="flat")
    a.box([12.7, 0.8, 1.7], [14.5, 1.9, 2], key, paint={"north": px(lambda g: (g.rect(1, 0, 3, 1, (212, 214, 220))))}, skip=("south",), mat="flat")  # Eject
    for v in (11.2, 12.8):
        for y in (0.7, 1.4): a.box([16 - v - 1.4, y, 1.7], [16 - v, y + 0.6, 2], key, skip=("south",), mat="flat")
    socket(a, 4, 3, 13.6, brass); socket(a, 8, 3, 13.6, video); socket(a, 11, 3, 13.6, video)
    feet(a, (1.8, 13.2), (3, 11.4))
    a.save(); placed("daewood_combo", at(0.7, 0))

    # Memorock Portavision: a little one for the day when nothing else works. The hand of its dial is drawn by GearRenderer.
    a = Atlas("memorock_portavision", 256, 4)
    body, pale, black = (66, 68, 76), (214, 216, 220), (30, 31, 36)

    def front(g):  # 18 by 15. The white line of the real one goes around everything
        g.rect(0, 0, g.w, 1, pale); g.rect(0, g.h - 1, g.w, g.h, pale); g.rect(0, 0, 1, g.h, pale); g.rect(g.w - 1, 0, g.w, g.h, pale)
        g.rect(1, 1, 13, 10, black)
        g.rect(14, 6, 17, 7, pale); g.rect(14, 8, 16, 9, (128, 131, 140))
        g.rect(1, 10, 17, 11, (92, 95, 104))
        g.rect(5, 11, 12, 14, black)
        for i, y in enumerate((11, 12, 13)):
            c = ((206, 208, 212), (126, 168, 126), (190, 160, 96))[i]
            g.rect(5, y, 12, y + 1, tint(c, -90)); [g.dot(x, y, c) for x in (5, 8, 11)]
    side = vents((38, 39, 45), 3, 2, True)
    a.box([3.5, 0.2, 5], [12.5, 7.5, 6], body, paint={"north": px(front)})
    a.box([3.7, 0.3, 6], [12.3, 7.3, 9.6], tint(body, -4), paint={"east": side, "west": side, "up": px(lambda g: g.rect(2, 3, g.w - 5, 4, tint(body, -40)))}, skip=("north",))
    a.box([4.6, 0.9, 9.6], [11.4, 6.5, 11], tint(body, -10), paint={"south": vents((38, 39, 45), 3)}, skip=("north",))
    frame(a, 6.2, 2.6, 12, 7.0, 5, (44, 46, 52), 0.2, 0.25)
    knob(a, 4.75, 1.4, 0.75, 5, black, None, 0.4); knob(a, 11.15, 5.8, 0.75, 5, black, None, 0.4)
    a.box([4.1, 1.05, 4.85], [5.95, 1.35, 5], black, skip=("south",), mat="flat")  # The band slides in it
    a.box([11.1, 7.3, 8.4], [12, 8, 9.3], black)
    turn = ("z", -22.5, (11.55, 7.8, 8.85))
    a.box([11.4, 7.9, 8.7], [11.7, 11.4, 9], (206, 208, 214), turn=turn, mat="flat"); a.box([11.47, 11.4, 8.77], [11.63, 15, 8.93], (226, 228, 232), turn=turn, mat="flat"); a.box([11.37, 15, 8.67], [11.73, 15.4, 9.03], black, turn=turn, mat="flat")
    socket(a, 6, 2, 11, brass, 0.45)
    feet(a, (4, 11), (5.6, 9), 0.2)
    a.save(); placed("memorock_portavision", at(0.95, 1))

    # Mulestang Deluxe: the larger portable, with a radio in it, a handle, and its antenna folded along the back
    a = Atlas("mulestang_deluxe", 256, 4)
    body, silver = (40, 41, 47), (196, 200, 208)

    def front(g):  # 24 by 14
        g.rect(1, 1, 14, 12, (18, 19, 23))
        g.rect(15, 1, 23, 5, (228, 222, 200)); g.rect(15, 1, 23, 2, (190, 184, 160))
        for x in (16, 18, 20, 22): g.dot(x, 2, (92, 88, 80))
        g.rect(16, 3, 22, 4, (170, 60, 44))
        g.rect(15, 6, 23, 7, (120, 123, 132))
        for x0, x1 in ((15, 18), (20, 23)): g.rect(x0, 7, x1 + 0, 8, (18, 19, 23))
        g.rect(15, 10, 23, 12, silver); g.rect(16, 11, 21, 12, (70, 72, 80))
    side = vents((20, 21, 25), 3, 2, True)
    a.box([2, 0.2, 5], [14, 7.1, 6], body, paint={"north": px(front)})
    a.box([2.2, 0.3, 6], [13.8, 6.3, 11], tint(body, -4), paint={"east": side, "west": side}, skip=("north",))
    a.box([2.2, 6.3, 6], [13.8, 7, 7], tint(body, -4), skip=("north", "down")); a.box([2.2, 6.3, 10], [13.8, 7, 11], tint(body, -4), skip=("down",))
    for x in (2.2, 12.8): a.box([x, 6.3, 7], [x + 1, 7, 10], tint(body, -4), skip=("north", "south", "down"))
    a.box([3.2, 6.9, 8], [12.8, 7.5, 9], tint(body, 16), paint={"up": px(lambda g: [g.rect(x, 0, x + 1, g.h, tint(body, -8)) for x in range(3, g.w - 3, 2)])})  # The handle over the hollow
    a.box([4, 0.9, 11], [12, 5.4, 11.4], tint(body, -10), paint={"south": vents((20, 21, 25), 2)}, skip=("north",))
    frame(a, 6.85, 1.8, 13.45, 6.8, 5, (62, 64, 72), 0.25, 0.4); frame(a, 6.85, 1.8, 13.45, 6.8, 5, (30, 31, 36), 0.08, 0.2)
    a.box([1.7, 4.9, 5.4], [2.1, 6.7, 7.2], (92, 95, 104), paint={"west": px(lambda g: [g.rect(x, 0, x + 1, g.h, (54, 56, 64)) for x in range(0, g.w, 2)])}, mat="flat")  # The wheel for tuning
    a.box([12.7, 6.9, 10.4], [13.5, 7.5, 11.2], (24, 25, 29))
    a.box([6.4, 7.1, 10.65], [12.7, 7.4, 10.95], (206, 208, 214), mat="flat"); a.box([3, 7.17, 10.72], [6.4, 7.33, 10.88], (226, 228, 232), mat="flat"); a.box([2.7, 7.07, 10.62], [3, 7.43, 10.98], (24, 25, 29), mat="flat")
    socket(a, 5, 2, 11.4, brass, 0.45)
    feet(a, (2.5, 12.5), (5.6, 9.6), 0.2)
    a.save(); placed("mulestang_deluxe", at(0.85, 1))

    # Memorock cassette: two windows with the reels, and a label somebody can write on
    def cassette(box):
        black = (38, 39, 45)

        def top(g):  # 18 by 10
            g.rect(4, 2, g.w - 4, 7, (226, 222, 208)); g.rect(4, 2, g.w - 4, 3, (206, 70, 50)); g.rect(6, 4, g.w - 7, 5, (170, 166, 154))
            for x in (1, g.w - 3): g.rect(x, 3, x + 2, 6, (92, 72, 60)); g.dot(x, 4, (214, 216, 220))
            g.rect(0, g.h - 1, g.w, g.h, (24, 25, 30))
        box([0, 0, 0], [4.6, 0.65, 2.6], black, paint={"up": px(top, True), "south": px(lambda g: g.rect(3, 0, g.w - 3, 1, (226, 222, 208)))})
        box([0.1, 0.1, -0.08], [4.5, 0.6, 0], (24, 25, 30), skip=("south",), mat="flat")  # The flap in front of the tape
    part("memorock_cassette", (4.6, 0.65, 2.6), 2.4, cassette)

    # Stony transmitter: gray steel with two meters. Needles, lamps and the number are drawn by GearRenderer.
    a = Atlas("harrisite_transmitter", 256, 4)
    body, face, line = (120, 128, 132), (166, 172, 174), (84, 88, 92)

    def front(g):  # 28 by 15
        screws(g, line, 1)
        for x in (3, 10): dial(g, x, 6, x + 6, 11); g.rect(x + 1, 12, x + 5, 13, line)
        g.rect(18, 2, 26, 6, (34, 14, 12)); g.rect(18, 2, 26, 3, (22, 8, 8))
        g.rect(7, 2, 15, 3, (36, 84, 156))
        for x in (19, 22): g.rect(x, 8, x + 2, 10, (70, 74, 80)); g.dot(x, 8, (226, 226, 222)); g.rect(x, 11, x + 2, 12, line)

    def behind(g):
        fan(g, 19.5, 6.5, 4.6, (110, 114, 122), (72, 76, 82)); g.ring(19.5, 6.5, 4.9, (150, 156, 160)); g.ring(19.5, 6.5, 2.6, (150, 156, 160), 0.8)
    fins = vents((66, 72, 76), 2)
    a.box([1, 0.3, 3], [15, 8, 3.8], face, paint={"north": px(front)}, mat="metal")
    a.box([1.4, 0.5, 3.8], [14.6, 7.6, 13], body, paint={"up": fins, "east": fins, "west": fins}, skip=("north",), mat="metal")
    a.box([1.6, 0.8, 13], [14.4, 7.4, 13.6], tint(body, -30), paint={"south": px(behind)}, skip=("north",), mat="metal")
    for x in (7.05, 10.55): frame(a, x, 2.55, x + 2.9, 4.95, 3, line, 0.2, 0.2)
    frame(a, 2, 5.05, 5.95, 6.95, 3, line, 0.2, 0.2)
    socket(a, 3.5, 5, 13.6, brass, 0.7); socket(a, 8, 2, 13.6, video); socket(a, 12, 2, 13.6, jackred)
    feet(a, (1.5, 13.5), (4, 11), 0.3)
    for x in (0.7, 14.7): a.box([x, 1.8, 2], [x + 0.6, 6.2, 2.5], SILVER, mat="flat"); a.box([x, 1.8, 2.5], [x + 0.6, 2.4, 3], SILVER, mat="flat"); a.box([x, 5.6, 2.5], [x + 0.6, 6.2, 3], SILVER, mat="flat")
    a.save(); placed("harrisite_transmitter", at(0.8, 2))

    # Stony FM-98: a flat transmitter for radio stations. The frequency, the lamps and the row of level lamps are drawn by GearRenderer.
    a = Atlas("stony_fm98", 256, 4)
    body, face, line = (58, 62, 74), (70, 76, 92), (38, 41, 52)

    def front(g):  # 28 by 11
        screws(g, line, 1)
        g.rect(8, 2, 18, 6, (12, 30, 34)); g.rect(8, 2, 18, 3, (6, 16, 20))
        g.rect(8, 7, 18, 10, line)
        g.rect(2, 7, 6, 8, (206, 210, 218)); g.rect(2, 9, 5, 10, (120, 126, 140))
        g.rect(0, 0, 28, 1, (48, 98, 176))
    fins = vents((34, 36, 45), 2)
    a.box([1, 0.3, 3], [15, 5.8, 3.8], face, paint={"north": px(front)}, mat="metal")
    a.box([1.4, 0.5, 3.8], [14.6, 5.5, 13], body, paint={"up": fins, "east": fins, "west": fins}, skip=("north",), mat="metal")
    a.box([1.6, 0.8, 13], [14.4, 5.3, 13.6], tint(body, -14), paint={"south": px(lambda g: fan(g, 14, 4.5, 3.4, (92, 97, 110), (50, 53, 64)))}, skip=("north",), mat="metal")
    frame(a, 5.95, 2.8, 11.05, 4.8, 3, (128, 134, 148), 0.2, 0.2)
    knob(a, 12.7, 3, 1.25, 3, (34, 36, 43), (92, 97, 110), 0.7)
    socket(a, 3.5, 3.4, 13.6, brass, 0.7); socket(a, 12, 2, 13.6, jackred)
    feet(a, (1.5, 13.5), (4, 11), 0.3)
    for x in (0.7, 14.7): a.box([x, 1.2, 2], [x + 0.6, 4.8, 2.5], SILVER, mat="flat"); a.box([x, 1.2, 2.5], [x + 0.6, 1.8, 3], SILVER, mat="flat"); a.box([x, 4.2, 2.5], [x + 0.6, 4.8, 3], SILVER, mat="flat")
    a.save(); placed("stony_fm98", at(0.82, 2.4))

    # Stony Boomblock: two speakers, two cassette decks, a handle and a telescopic antenna. The hand of the dial is drawn by GearRenderer.
    a = Atlas("stony_boombox", 256, 4)
    silver, black = (176, 180, 188), (44, 46, 53)

    def front(g):  # 28 by 15
        for x in (4.9, 23.1):
            g.disk(x, 9.6, 4.6, (112, 116, 126)); g.disk(x, 9.6, 3.9, (30, 31, 36)); g.ring(x, 9.6, 2.7, (62, 64, 72)); g.disk(x, 9.6, 1.3, (150, 154, 164))
        g.rect(8, 1, 18, 4, (238, 230, 200))
        for i, x in enumerate(range(9, 18)): g.rect(x, 1, x + 1, 3 if i % 2 == 0 else 2, (74, 70, 62))
        for y in (5, 10):
            g.rect(10, y, 18, y + 4, black); g.rect(12, y + 1, 16, y + 3, (92, 74, 62))
            for x in (11, 16): g.rect(x, y + 1, x + 1, y + 3, (206, 208, 214))
        g.rect(4, 0, 7, 4, black)
        g.rect(9, 14, 19, 15, (48, 98, 176))

    def lid(g):  # Keys of the cassette decks
        for x in range(9, 19, 2): g.rect(x, 1, x + 1, 3, (206, 208, 214))
    a.box([1, 0.3, 5.5], [15, 7.8, 6.3], silver, paint={"north": px(front), "up": px(lambda g: g.rect(9, 0, 19, 1, black))}, mat="metal")
    a.box([1.2, 0.4, 6.3], [14.8, 7.6, 10], black, paint={"up": px(lid)}, skip=("north",))
    a.box([1.8, 1, 10], [14.2, 6.6, 10.5], tint(black, -8), paint={"south": vents((26, 27, 32), 2)}, skip=("north",))
    frame(a, 5.95, 5.8, 11.05, 7.4, 5.5, (128, 132, 142), 0.2, 0.15)
    a.box([13.4, 6.2, 5.1], [14.4, 7.2, 5.5], (196, 66, 50), skip=("south",), mat="flat")  # Power
    a.box([11.7, 5.9, 5.2], [12.7, 6.3, 5.5], (206, 208, 214), skip=("south",), mat="flat")  # FM or AM
    knob(a, 11.1, 6.65, 0.6, 5.5, black, (150, 154, 164), 0.5); knob(a, 13.3, 6.65, 0.95, 5.5, (206, 208, 214), None, 0.7)
    for x in (2, 13.3): a.box([x, 7.8, 7.4], [x + 0.7, 9.3, 8.6], black, skip=("down",))
    a.box([2, 9.3, 7.4], [14, 10, 8.6], silver, mat="metal")
    a.box([12.6, 7.6, 9.2], [13.4, 8.2, 10], black)
    a.box([12.85, 8.2, 9.45], [13.15, 12, 9.75], (206, 208, 214), turn=("z", -22.5, (13, 8, 9.6)), mat="flat")
    a.box([12.92, 12, 9.52], [13.08, 15.4, 9.68], (226, 228, 232), turn=("z", -22.5, (13, 8, 9.6)), mat="flat")
    a.box([12.82, 15.4, 9.42], [13.18, 15.8, 9.78], black, turn=("z", -22.5, (13, 8, 9.6)), mat="flat")
    feet(a, (1.6, 13.4), (6, 9), 0.3)
    a.save(); placed("stony_boombox", at(0.8, 0))

    # Stony Handycart: a camcorder that a player holds. The rod sends the picture.
    def camcorder(box):
        silver, black = (176, 180, 188), (40, 41, 47)

        def strap(g):  # The hand goes under it
            g.rect(4, 3, g.w - 3, 8, (58, 60, 68)); g.rect(4, 3, g.w - 3, 4, (82, 85, 94)); g.rect(0, 1, g.w, 2, (36, 84, 156))

        def lens(g): g.disk(4, 4.5, 3.8, (24, 26, 30)); g.disk(4, 4.5, 2.7, (30, 48, 96)); g.rect(2, 3, 4, 4, (150, 186, 230)); g.dot(5, 6, (74, 56, 130))
        box([0.4, 0, 1.6], [2.4, 2.8, 7], silver, paint={"east": px(strap), "west": px(lambda g: g.rect(0, 1, g.w, 2, (36, 84, 156))), "south": px(lambda g: (g.rect(1, 3, 7, 10, (74, 77, 86)), g.rect(2, 4, 6, 5, (110, 114, 124))))})
        box([0.05, 0.4, 2.6], [0.4, 2.2, 6.2], black, paint={"west": px(lambda g: g.rect(1, 1, g.w - 1, 2, (150, 153, 160)))})  # The little screen, folded in
        box([0.7, 0.7, 0.9], [2.1, 2.3, 1.6], black); box([0.5, 0.5, 1.2], [2.3, 2.5, 1.4], (96, 99, 108), mat="flat")
        box([0.4, 0.3, 0], [2.4, 2.55, 0.9], (62, 64, 72), paint={"north": px(lens)})
        box([0.9, 2.8, 2.4], [1.9, 3.5, 6.2], (62, 64, 72)); box([0.8, 2.9, 6.2], [2.0, 3.8, 7.6], (26, 27, 31))
        box([1.0, 3.5, 2.8], [1.8, 3.75, 4.6], black, paint={"up": px(lambda g: [g.rect(0, y, g.w, y + 1, (70, 73, 82)) for y in range(1, g.h, 2)])})  # A microphone
        box([0.8, 2.8, 1.7], [1.3, 3.05, 2.2], (220, 50, 40), mat="flat")
        box([1.95, 2.8, 5.7], [2.2, 3.2, 6.05], black, mat="flat"); box([2.0, 3.2, 5.8], [2.15, 6.2, 5.95], (190, 194, 200), mat="flat")
    part("stony_handycart", (2.8, 5, 7.6), 1.55, camcorder, 256)

    # Shurestone 55: the ribbed microphone of the fifties, on a table stand. Its lamp is drawn by GearRenderer.
    a = Atlas("shurestone_55", 256, 4)
    chrome, gap = (190, 194, 202), (40, 42, 48)
    a.box([5.5, 0, 5.5], [10.5, 1, 10.5], (50, 52, 60)); a.box([6, 1, 6], [10, 1.5, 10], (62, 64, 73), skip=("down",))
    a.box([7.5, 1.5, 7.5], [8.5, 4, 8.5], chrome, mat="metal"); a.box([6.9, 3.9, 7], [9.1, 4.6, 9], (110, 114, 124))
    ribs = px(lambda g: ([g.rect(x, 0, x + 1, g.h, gap) for x in range(1, g.w - 1, 2)], g.rect(0, g.h // 2, g.w, g.h // 2 + 1, chrome)))
    sides = {k: ribs for k in ("north", "south", "east", "west")}
    a.box([6.4, 4.6, 6.7], [9.6, 5.4, 9.5], tint(chrome, -12), mat="metal")
    a.box([5.9, 5.4, 6.3], [10.1, 10, 9.9], chrome, paint=sides, mat="metal")
    a.box([6.3, 10, 6.6], [9.7, 10.9, 9.6], chrome, paint={**sides}, skip=("down",), mat="metal")
    a.box([6.9, 10.9, 7.1], [9.1, 11.5, 9.1], chrome, skip=("down",), mat="metal")
    a.box([7.6, 5, 6], [8.4, 10.5, 6.3], (222, 225, 232), skip=("south",), mat="metal")
    a.box([5.75, 7.35, 6.15], [10.25, 8, 10.05], tint(chrome, 14), mat="metal")  # The band around the middle
    socket(a, 8, 0.7, 10.5, jackred, 0.45)
    a.save(); placed("shurestone_55", at(1.05, 1))

    # Verbatlith Slab: a flat drive for floppy discs. Its lamp and the disc in it are drawn by GearRenderer.
    a = Atlas("iomegalith_slab", 256, 4)
    shell = (54, 74, 146)
    a.box([4.5, 0.2, 3], [11.5, 1.4, 12], shell, paint={"north": px(lambda g: (g.rect(2, 0, g.w - 2, 1, (14, 16, 20)), g.rect(2, 1, 4, 2, (206, 208, 212)))), "east": vents(tint(shell, -34), 1), "west": vents(tint(shell, -34), 1)})
    a.box([4.8, 1.4, 3.3], [11.2, 1.8, 11.7], tint(shell, 8), skip=("down",), paint={"up": px(lambda g: (g.rect(1, 1, 5, 2, WHITE), g.rect(1, 3, 4, 4, (150, 170, 230)), g.rect(4, 6, 9, 11, tint(shell, -14)), g.rect(4, 6, 9, 7, tint(shell, -30)), [g.rect(2, y, 11, y + 1, tint(shell, -26)) for y in (13, 15)]), True)})
    a.box([6.8, 1.4, 2.9], [9.2, 1.6, 3.3], tint(shell, -26), mat="flat")
    usb(a, 8, 0.9, 12)
    feet(a, (5, 10.2), (3.6, 10.6), 0.2, 0.8)
    a.save(); placed("iomegalith_slab", at(1.3, 4))

    # Hewlett-Pickaxe 8591: a spectrum analyzer. The trace, its lamp and the mark on the knob are drawn by GearRenderer.
    a = Atlas("pickaxe_8591", 256, 4)
    body, panel, key = (206, 200, 182), (178, 172, 154), (236, 232, 218)

    def front(g):  # 28 by 17: the screen, soft keys along it, the keys for numbers and the socket for a probe
        g.rect(1, 1, 19, 15, (58, 60, 62)); g.rect(2, 2, 18, 14, (10, 22, 20))
        for y in range(3, 14, 2): g.rect(20, y, 22, y + 1, key)
        for y in (9, 11, 13):
            for x in (23, 25): g.dot(x, y, key if (x, y) != (25, 13) else (112, 160, 206))
        g.rect(2, 16, 8, 17, (28, 116, 184))
    a.box([1.4, 0.4, 2.6], [14.6, 8.8, 13.6], body, paint={"east": vents(panel, 4), "west": vents(panel, 4)}, mat="metal")
    a.box([1, 0.3, 2], [15, 9, 2.8], tint(body, 6), paint={"north": px(front)}); a.box([1, 0.3, 13.4], [15, 9, 14], tint(body, -14), paint={"south": px(lambda g: ([g.rect(4, y, 14, y + 1, panel) for y in range(4, 13, 2)], g.rect(18, 9, 22, 12, (50, 52, 58)), g.rect(19, 10, 21, 11, STEEL)))})
    frame(a, 6.0, 2.05, 14.0, 8.05, 2, (74, 76, 80), 0.3, 0.25)
    knob(a, 12.5, 6.6, 1.1, 2, (70, 72, 78), (120, 122, 128), 0.42)
    a.box([2.3, 0.7, 1.6], [3.3, 1.7, 2], brass, skip=("south",), mat="flat"); a.box([2.6, 1, 1.55], [3, 1.4, 1.6], hole, skip=("south",), mat="flat")
    for x in (0.5, 14.8): a.box([x, 1.5, 3.4], [x + 0.7, 2.5, 4.4], (70, 72, 78)); a.box([x, 6.8, 3.4], [x + 0.7, 7.8, 4.4], (70, 72, 78)); a.box([x + (0 if x < 8 else 0.3), 2.5, 3.6], [x + (0.4 if x < 8 else 0.7), 6.8, 4.2], (92, 94, 100), mat="flat")
    socket(a, 4, 3, 14, brass)
    feet(a, (1.6, 12.8), (2.8, 11.6), 0.3, 1.6)
    a.save(); placed("pickaxe_8591", at(0.8, 1.5))

    # Xerocks LX-300: a dot matrix printer. The head, the paper and the lamps are drawn by GearRenderer.
    a = Atlas("epstone_lx300", 256, 4)
    body, dark = (222, 218, 202), (38, 39, 44)

    def panel_(g):  # 28 by 11: three keys beside the lamps, and the maker's plate
        g.rect(18, 1, 26, 5, (92, 96, 104)); g.rect(18, 1, 26, 2, (72, 76, 84))
        for x in (18, 20): g.dot(x + 1, 3, (206, 208, 212))
        g.rect(2, 1, 8, 2, (194, 59, 46)); g.rect(2, 7, g.w - 2, 8, tint(body, -30))
    side = vents(tint(body, -40), 5)
    a.box([1, 0.2, 3], [15, 5.6, 13], body, paint={"north": px(panel_), "east": side, "west": side, "up": px(lambda g: g.rect(3, 4, g.w - 3, g.h - 3, dark))})
    a.box([1, 5.6, 3], [15, 7, 5.6], body, skip=("down",)); a.box([1, 5.6, 11.4], [15, 7, 13], body, skip=("down",))
    a.box([1, 5.6, 5.6], [2.6, 7, 11.4], body, skip=("down", "north", "south")); a.box([13.4, 5.6, 5.6], [15, 7, 11.4], body, skip=("down", "north", "south"))
    a.box([2.6, 6.1, 6.4], [13.4, 6.4, 6.7], STEEL, mat="flat")  # The head slides on it
    a.box([2.6, 5.7, 7.5], [13.4, 6.8, 8.1], (30, 31, 35)); a.box([2.6, 5.9, 7.35], [13.4, 6.6, 8.25], (30, 31, 35))
    for x in (2.9, 12.3): a.box([x, 5.6, 9.2], [x + 0.8, 6.6, 11.2], (92, 95, 102), paint={"up": px(lambda g: [g.dot(g.w - 1, y, (206, 208, 212)) for y in range(0, g.h, 2)])})  # Pins that pull the paper
    a.box([15, 5.5, 7.4], [15.6, 6.9, 8.4], (70, 72, 78), skip=("west",)); a.box([15, 5.7, 7.2], [15.5, 6.7, 8.6], (70, 72, 78), skip=("west",))
    serial(a, 5, 2, 13)
    feet(a, (1.6, 12.8), (3.8, 10.8), 0.2, 1.4)
    a.save(); placed("epstone_lx300", at(0.8, 2))

    # The instant camera and what comes out of it
    def camera(box):
        white, black = (232, 230, 222), (38, 39, 44)
        rainbow = ((226, 60, 48), (240, 150, 40), (246, 212, 60), (90, 180, 80), (60, 130, 210))
        box([0, 0, 0.6], [4.6, 1.4, 4], white, paint={"north": px(lambda g: (g.rect(1, 2, g.w - 1, 4, black), g.rect(1, 4, g.w - 1, 5, (206, 203, 194)))), "south": px(lambda g: g.rect(2, 2, g.w - 2, 3, (190, 187, 178)))})
        box([0.1, 1.4, 1.1], [4.5, 2.3, 3.9], black); box([0.2, 2.3, 1.1], [4.4, 3.3, 3.2], black)
        box([0.5, 2.3, 3.2], [1.4, 3.0, 3.5], (26, 27, 31), paint={"south": px(lambda g: g.rect(1, 1, g.w - 1, 2, (110, 130, 160)))})  # Where the eye goes
        box([2.2, 2.3, 3.2], [3.9, 2.5, 3.6], (62, 64, 72), mat="flat")
        box([0.3, 1.5, 0.8], [4.3, 3.3, 1.1], white, skip=("south",), paint={"north": px(lambda g: [g.rect(g.w // 2 - 2 + i, g.h - 2, g.w // 2 - 1 + i, g.h, c) for i, c in enumerate(rainbow)])})
        box([1.4, 1.8, 0.5], [3.2, 3.2, 0.8], black, skip=("south",))
        box([1.6, 1.9, 0.2], [3.0, 3.1, 0.5], (62, 64, 72), skip=("south",), paint={"north": px(lambda g: (g.disk(3, 2.5, 2.4, (24, 26, 32)), g.disk(3, 2.5, 1.5, (34, 50, 92)), g.dot(2, 1, (150, 186, 230))))})
        box([0.35, 3.3, 0.8], [4.25, 3.4, 2.4], (226, 224, 216), mat="flat")
        box([0.4, 2.55, 0.65], [1.25, 3.2, 0.8], (190, 214, 226), skip=("south",), mat="flat"); box([3.4, 2.6, 0.65], [4.1, 3.2, 0.8], (60, 66, 80), skip=("south",), mat="flat")
        box([3.6, 1.7, 0.6], [4.05, 2.15, 0.8], (214, 60, 46), skip=("south",), mat="flat")
    part("polarock_600", (4.6, 3.4, 4), 2.1, camera)
    write(ASSETS / "models/item/photo.json", {"parent": "builtin/entity", "gui_light": "front", "display": {
        "ground": {"translation": [0, 2, 0], "scale": [0.5] * 3}, "head": {"rotation": [0, 180, 0], "translation": [0, 13, 7]}, "fixed": {"rotation": [0, 180, 0]},
        "thirdperson_righthand": {"translation": [0, 3, 1], "scale": [0.55] * 3}, "firstperson_righthand": {"rotation": [0, -8, 4], "translation": [-1.5, 3.5, 0], "scale": [0.75] * 3}}})


def usb_plug(box):
    """What goes into a USB socket: metal with two square holes, and the white tongue inside. Three long together with a stick of 2.2."""
    steel = (196, 200, 208)
    box([0.17, 0.06, 2.2], [0.93, 0.36, 3.1], steel, skip=("north",), mat="flat")
    for x in (0.27, 0.65): box([x, 0.36, 2.55], [x + 0.18, 0.37, 2.75], (52, 54, 62), skip=("down",), mat="flat")
    box([0.23, 0.1, 3.0], [0.87, 0.32, 3.11], (40, 42, 50), skip=("north",), mat="flat"); box([0.23, 0.1, 3.0], [0.87, 0.2, 3.12], (236, 236, 232), skip=("north",), mat="flat")


def drives():
    """What files go on, apart from CDs. The end that goes in first is at the south."""
    def stick(box):
        """Black with a blue slider for the thumb, and an eye for a string."""
        blue, black = (54, 74, 146), (44, 45, 52)
        box([0, 0, 0.2], [1.1, 0.4, 2.2], black, paint={"up": px(lambda g: g.rect(1, g.h - 3, g.w - 1, g.h - 1, (201, 168, 92)))})
        box([0.1, 0.02, 0], [1.0, 0.38, 0.2], blue, mat="flat"); box([0.18, 0.4, 0.4], [0.92, 0.48, 1.3], blue, skip=("down",), mat="flat")
        for z in (0.55, 0.8, 1.05): box([0.3, 0.48, z], [0.8, 0.53, z + 0.12], tint(blue, 30), skip=("down",), mat="flat")
        box([0.4, 0.4, 0.12], [0.7, 0.42, 0.28], (20, 20, 24), skip=("down",), mat="flat")
        usb_plug(box)
    part("sandstone_stick", (1.1, 0.42, 3.1), 4.4, stick)

    def pebble(box):
        """A round red stone with a stub antenna that stands up."""
        red, gold = (168, 46, 38), (232, 228, 218)
        box([-0.1, 0, 0.35], [1.2, 0.42, 1.95], red); box([0.05, -0.01, 0.1], [1.05, 0.41, 2.2], tint(red, -8)); box([0, 0.42, 0.45], [1.1, 0.52, 1.85], tint(red, 12), skip=("down",))
        box([0.2, 0.52, 1.35], [0.9, 0.53, 1.6], gold, skip=("down",), mat="flat"); box([0.75, 0.52, 1.68], [0.9, 0.56, 1.8], (102, 184, 255), skip=("down",), mat="flat")
        box([0.25, 0.52, 0.5], [0.85, 0.68, 1.1], (206, 170, 90), skip=("down",)); box([0.35, 0.68, 0.6], [0.75, 0.95, 1.0], (170, 134, 62), skip=("down",))
        box([0.4, 0.95, 0.65], [0.7, 2.9, 0.95], (44, 45, 52), skip=("down",)); box([0.45, 2.9, 0.7], [0.65, 3.0, 0.9], gold, skip=("down",), mat="flat")
        usb_plug(box)
    part("netherelec_pebble", (1.1, 0.42, 3.1), 3.6, pebble)

    def pocket(box):
        """A flat blue stick with two thin rods, like rabbit ears, and a picture of a screen on it."""
        blue, yellow = (44, 84, 144), (255, 226, 122)
        box([-0.15, -0.04, 0.1], [1.25, 0.44, 2.2], blue); box([-0.05, 0.44, 0.2], [1.15, 0.52, 2.1], tint(blue, 10), skip=("down",)); box([0, 0, 0], [1.1, 0.4, 0.1], tint(blue, -30), mat="flat")
        box([0.1, 0.52, 0.3], [1.0, 0.54, 1.0], (18, 24, 30), skip=("down",), mat="flat")
        for i, c in enumerate(((90, 190, 220), yellow, (214, 90, 70))): box([0.2 + i * 0.24, 0.54, 0.4], [0.44 + i * 0.24, 0.55, 0.9], c, skip=("down",), mat="flat")
        box([0.2, 0.52, 1.5], [0.9, 0.75, 2.0], (44, 45, 52), skip=("down",))
        for x, lean in ((0.36, 22.5), (0.6, -22.5)):
            at = (x + 0.07, 0.7, 1.75)
            box([x, 0.7, 1.68], [x + 0.14, 2.3, 1.82], (206, 210, 216), turn=("z", lean, at), skip=("down",), mat="flat")
            box([x + 0.03, 2.3, 1.71], [x + 0.11, 3.5, 1.79], (176, 180, 188), turn=("z", lean, at), skip=("down",), mat="flat"); box([x, 3.5, 1.68], [x + 0.14, 3.62, 1.82], (44, 45, 52), turn=("z", lean, at), mat="flat")
        usb_plug(box)
    part("hopperauge_pockettv", (1.1, 0.42, 3.1), 3.4, pocket)

    def floppy(box):
        """Three and a half inches, with the shutter at the end that goes in first."""
        shell, label = (52, 55, 66), (238, 234, 220)

        def top(g):  # The label with lines to write on. A corner is cut off, and an arrow says which way in
            g.rect(2, 0, g.w - 2, 7, label); g.rect(2, 0, g.w - 2, 2, (54, 74, 146)); g.rect(3, 0, 6, 1, WHITE)
            for y, x in ((3, 10), (5, 8)): g.rect(3, y, x, y + 1, (160, 166, 182))
            g.dot(0, g.h - 1, None); g.dot(1, g.h - 3, tint(shell, 44))

        def under(g): g.disk(7, 7, 2.2, (176, 180, 188)); g.rect(6, 6, 8, 8, (84, 88, 98)); g.dot(g.w - 1, 0, None)
        box([0, 0, 0], [3.5, 0.18, 3.6], shell, paint={"up": px(top), "down": px(under)})
        box([0.85, -0.03, 2.4], [2.65, 0.21, 3.63], (188, 192, 200), mat="metal", paint={k: px(lambda g: g.rect(g.w - 3, 1, g.w - 1, g.h - 1, (40, 42, 50))) for k in ("up", "down")})
        box([0.1, 0.0, 0.05], [0.35, 0.19, 0.3], (20, 20, 24), mat="flat")  # The hole that keeps it from being written on
    part("maxshell_floppy", (3.5, 0.18, 3.6), 3.6, floppy)


def brands():
    """The logos, in the order of Brand.java. Shapes on a 16 by 16 grid, drawn four times finer and scaled down to keep edges soft."""
    from PIL import ImageDraw
    W, K = (255, 255, 255), (28, 28, 32)
    logos = []

    def logo(back=None, shape="square"):
        img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
        d = ImageDraw.Draw(img)
        if back and shape == "square": d.rounded_rectangle((4, 4, 59, 59), 8, back)
        if back and shape == "round": d.ellipse((3, 3, 60, 60), back)
        logos.append(img)
        return d

    P = lambda *xy: [(x * 4, y * 4) for x, y in xy]
    R = lambda a, b, c, e: (a * 4, b * 4, c * 4 - 1, e * 4 - 1)
    d = logo(W, "round")                                                        # Dellslate: a tilted slab of slate
    d.polygon(P((4, 9), (9, 4), (13, 7), (8, 12)), (74, 84, 100)); d.polygon(P((4, 9), (8, 12), (8, 13.5), (4, 10.5)), (47, 55, 68)); d.polygon(P((8, 12), (13, 7), (13, 8.5), (8, 13.5)), (58, 68, 84))
    d = logo()                                                                  # Blockway: a spotted box
    d.polygon(P((8, 1), (15, 4.5), (8, 8), (1, 4.5)), W); d.polygon(P((1, 4.5), (8, 8), (8, 15), (1, 11.5)), (226, 224, 216)); d.polygon(P((15, 4.5), (8, 8), (8, 15), (15, 11.5)), (200, 198, 190))
    for s in (((3, 6.5), (5.5, 7.8), (5.5, 10), (3, 9)), ((9.5, 9), (12, 7.5), (12, 10.5), (9.5, 11.5)), ((6, 3.5), (9, 2.6), (10.5, 4), (8, 5.4)), ((4.5, 11.8), (7, 13), (7, 14.4), (4.5, 13.2)), ((13, 9.5), (15, 8.5), (15, 10.8), (13, 11.6))): d.polygon(P(*s), K)
    d = logo(W)                                                                 # Toshibamboo: bamboo canes
    for x, top in ((3.5, 4), (7, 2.5), (10.5, 5)):
        d.rectangle(R(x, top, x + 2, 14), (86, 156, 60))
        for y in range(int(top) + 2, 14, 3): d.rectangle(R(x - 0.25, y, x + 2.25, y + 0.5), (48, 104, 38))
    d.polygon(P((9, 5), (12.5, 2), (11, 5.5)), (120, 190, 80)); d.polygon(P((7, 7), (3, 5.5), (6, 8.5)), (120, 190, 80))
    d = logo((12, 64, 60))                                                      # Compick: a pick that is a C
    d.arc((14, 12, 54, 52), 60, 300, (150, 240, 226), 9); d.line(P((8, 8), (13.5, 8)), W, 7); d.polygon(P((12.5, 5.8), (15, 8), (12.5, 10.2)), W)
    d = logo(W, "round")                                                        # Hewlett-Pickaxe
    d.line(P((4.5, 12.5), (10.5, 5.5)), (120, 80, 44), 7); d.arc((8, 12, 56, 60), 215, 322, (28, 116, 184), 9)
    d = logo()                                                                  # Sunflower
    import math
    for i in range(12):
        a = i * math.pi / 6; x, y = 32 + 21 * math.cos(a), 32 + 21 * math.sin(a); d.ellipse((x - 8, y - 8, x + 8, y + 8), (255, 206, 48) if i % 2 else (240, 172, 30))
    d.ellipse((18, 18, 46, 46), (92, 56, 26)); d.ellipse((24, 24, 40, 40), (62, 36, 16))
    d = logo((178, 118, 54))                                                    # Chestec
    d.rectangle(R(1, 6.5, 15, 7.6), (74, 44, 18)); d.rectangle(R(6.5, 5.5, 9.5, 10), (206, 208, 214)); d.rectangle(R(7.4, 7.2, 8.6, 8.8), K)
    d = logo(W)                                                                 # Gigablock: G of blocks
    for x, y in ((4, 3), (6.7, 3), (9.4, 3), (4, 5.7), (4, 8.4), (4, 11.1), (6.7, 11.1), (9.4, 11.1), (9.4, 8.4)): d.rectangle(R(x, y, x + 2.4, y + 2.4), (31, 73, 176))
    d = logo((27, 63, 122))   # Asustone: a stone with wings
    d.polygon(P((8, 4), (11, 8), (8, 13), (5, 8)), W); d.polygon(P((4.4, 7), (1.8, 4), (2.6, 9.6), (5, 11)), (150, 190, 240)); d.polygon(P((11.6, 7), (14.2, 4), (13.4, 9.6), (11, 11)), (150, 190, 240))
    d = logo()                                                                  # Inblock: a block in a ring
    d.ellipse((3, 12, 61, 52), outline=W, width=5); d.polygon(P((8, 4), (11.5, 5.8), (8, 7.6), (4.5, 5.8)), (190, 226, 255)); d.polygon(P((4.5, 5.8), (8, 7.6), (8, 12), (4.5, 10.2)), W); d.polygon(P((11.5, 5.8), (8, 7.6), (8, 12), (11.5, 10.2)), (140, 192, 236))
    d = logo((20, 14, 32))                                                      # OCS: a crying obsidian shard
    d.polygon(P((8, 2), (12.5, 7), (8, 14), (3.5, 7)), (122, 62, 220)); d.polygon(P((8, 2), (12.5, 7), (8, 8.5)), (190, 140, 255)); d.polygon(P((8, 2), (3.5, 7), (8, 8.5)), (154, 94, 244)); d.polygon(P((8, 14), (12.5, 7), (8, 8.5)), (92, 40, 180))
    d = logo((22, 40, 12))                                                      # Mvidibloc: an eye
    d.polygon(P((2, 8), (6, 4), (14, 4), (14, 12), (6, 12)), (150, 220, 60)); d.ellipse((22, 20, 46, 44), (22, 40, 12)); d.ellipse((29, 27, 39, 37), W)
    d = logo()                                                                  # Kingstone: a crown of stone
    d.polygon(P((2, 5), (5, 8.5), (8, 3), (11, 8.5), (14, 5), (13, 13), (3, 13)), (212, 214, 218)); d.rectangle(R(3, 11.4, 13, 13), (150, 152, 158))
    for x, y in ((2, 4.4), (8, 2.6), (14, 4.4)): d.ellipse((x * 4 - 5, y * 4 - 5, x * 4 + 5, y * 4 + 5), (255, 210, 80))
    d = logo((8, 40, 84), "round")                                              # Minecron: M in orbit
    d.line(P((4.5, 11.5), (5.5, 5), (8, 9.5), (10.5, 5), (11.5, 11.5)), (217, 240, 255), 7, joint="curve"); d.arc((6, 20, 58, 44), 150, 40, (90, 190, 255), 4)
    d = logo((12, 78, 60), "round")                                             # Seagravel: waves over gravel
    for i, c in ((0, (150, 230, 200)), (1, (90, 190, 160))):
        for k in range(3): d.arc((8 + k * 16, 14 + i * 11, 24 + k * 16, 30 + i * 11), 180, 360, c, 5)
    for x, y, s in ((5, 11, 2.2), (7.6, 11.6, 2.6), (10.4, 11, 2)): d.ellipse(R(x, y, x + s, y + s * 0.8), (196, 196, 190))
    d = logo((245, 197, 66), "round")                                           # Western Diggital: a shovel like a sheriff
    d.line(P((8, 2.5), (8, 8.5)), (92, 60, 28), 7); d.polygon(P((5.4, 8), (10.6, 8), (10.2, 12), (8, 14), (5.8, 12)), (32, 56, 110)); d.rectangle(R(6.2, 2, 9.8, 3.2), (92, 60, 28))
    d = logo((190, 196, 200))                                                   # 3Cobble
    for box in ((2, 2, 7, 6), (8, 2, 14, 5), (2, 7, 5, 13), (11, 9, 14, 14), (6, 12, 10, 14)): d.rounded_rectangle(R(*box), 5, (128, 134, 140))
    d.line(P((6, 5), (10.5, 5), (8.4, 8), (10.8, 9.6), (9.6, 11.8), (6, 11.8)), (24, 70, 78), 7, joint="curve")
    d = logo((16, 60, 22))                                                      # Creeptive: a creeper that plays
    for box in ((3.5, 4, 6.5, 7), (9.5, 4, 12.5, 7), (6.5, 7, 9.5, 11), (5, 9, 7, 13), (9, 9, 11, 13)): d.rectangle(R(*box), (126, 230, 120))
    d = logo((42, 63, 143), "round")                                            # Verbatlith: a disc in a stone
    d.ellipse(R(3, 3, 13, 13), (206, 214, 226)); d.pieslice(R(3, 3, 13, 13), 200, 250, (250, 220, 130)); d.pieslice(R(3, 3, 13, 13), 20, 70, (150, 190, 250)); d.ellipse(R(6.4, 6.4, 9.6, 9.6), (42, 63, 143)); d.ellipse(R(7.3, 7.3, 8.7, 8.7), W)
    d = logo()                                                                  # Microbloc: four blocks
    for x, y, c in ((2, 2, (126, 190, 80)), (8.5, 2, (150, 110, 72)), (2, 8.5, (142, 146, 152)), (8.5, 8.5, (92, 206, 220))): d.rectangle(R(x, y, x + 5.5, y + 5.5), c)
    d = logo((255, 122, 42))                                                    # Kenwoodland: a dark oak that sends
    d.polygon(P((8, 5), (12, 11), (4, 11)), (35, 38, 44)); d.rectangle(R(7.3, 11, 8.7, 14), (35, 38, 44)); d.arc(R(4.4, 2, 11.6, 9), 215, 325, W, 5); d.arc(R(2, -0.4, 14, 11.6), 222, 318, W, 5)
    d = logo(W, "round")                                                        # Cactuscraft: a cactus as an antenna
    d.rounded_rectangle(R(6.8, 2.5, 9.2, 13.6), 5, (60, 122, 58)); d.line(P((4, 5), (4, 8.6), (7, 8.6)), (60, 122, 58), 7, joint="curve"); d.line(P((12, 4), (12, 7), (9, 7)), (60, 122, 58), 7, joint="curve")
    d = logo(W, "round")                                                        # Redstone Shack: a red ring with an R
    d.ellipse((7, 7, 56, 56), outline=(179, 38, 30), width=6); d.rectangle(R(5.6, 4.6, 7.4, 11.6), (179, 38, 30)); d.arc(R(5, 4.6, 10.8, 9), 270, 90, (179, 38, 30), 7); d.line(P((7.6, 8.4), (10.4, 11.4)), (179, 38, 30), 7)
    d = logo((22, 26, 34))                                                      # Stony: a stone with a lens
    d.polygon(P((3, 6), (6, 2.5), (11, 2.5), (14, 6.5), (13, 12), (8, 14), (3.5, 12)), (150, 154, 162)); d.polygon(P((3, 6), (6, 2.5), (11, 2.5), (8, 6)), (196, 200, 208)); d.ellipse(R(5.4, 5.4, 11, 11), (30, 48, 96)); d.ellipse(R(6.6, 6.4, 8.2, 8), (190, 214, 240))
    d = logo()                                                                  # Xerocks: a rock and its copy
    d.polygon(P((2, 9), (4.5, 3), (9, 3.5), (10.5, 9)), W); d.polygon(P((6, 14), (8.5, 7.6), (13, 8), (14.6, 14)), (255, 190, 180))
    d = logo()                                                                  # No brand: a plug
    d.rounded_rectangle(R(5, 6, 11, 11), 6, W); d.rectangle(R(6, 3, 7.2, 6), (200, 204, 210)); d.rectangle(R(8.8, 3, 10, 6), (200, 204, 210)); d.line(P((8, 11), (8, 15)), W, 6)

    sheet = Image.new("RGBA", (16, 16 * len(logos)), (0, 0, 0, 0))
    for i, img in enumerate(logos): sheet.paste(img.resize((16, 16), Image.LANCZOS), (0, i * 16))
    path = ASSETS / "textures/gui/brands.png"
    path.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(path)
    empty = ASSETS / "textures/item/brand_banner.png"
    Image.new("RGBA", (16, 16), (0, 0, 0, 0)).save(empty)
    write(ASSETS / "models/item/brand_banner.json", {"parent": "item/generated", "textures": {"layer0": "atrf:item/brand_banner"}})


def tab_logo():
    """The icon of the creative tab: a monitor that says AT/RF, with an antenna that sends."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    def box(x0, y0, x1, y1, c):
        for x in range(x0, x1 + 1):
            for y in range(y0, y1 + 1): img.putpixel((x, y), (*c, 255))
    CREAM, LIGHT, DARK, GLASS, GREEN, AMBER = (201, 198, 182), (232, 229, 216), (142, 139, 126), (16, 34, 24), (125, 240, 110), (255, 181, 46)
    # Antenna and waves
    box(15, 4, 16, 9, (150, 154, 162)); box(16, 4, 16, 9, (104, 108, 118)); box(15, 2, 16, 3, (226, 62, 48)); box(16, 3, 16, 3, (166, 36, 28))
    for distance, tall in ((4, 1), (7, 2), (10, 3)):
        for side in (-1, 1):
            at = (15 if side < 0 else 16) + side * distance
            box(at, 3 - tall + 1, at, 3 + tall - 1, AMBER)
            for y in (3 - tall, 3 + tall): box(at - side, y, at - side, y, AMBER)
    # Monitor
    box(1, 10, 30, 28, DARK); box(1, 10, 29, 27, LIGHT); box(2, 11, 29, 27, CREAM)
    for x, y in ((1, 10), (30, 10), (1, 28), (30, 28)): img.putpixel((x, y), (0, 0, 0, 0))
    box(3, 12, 28, 24, DARK); box(4, 13, 28, 24, LIGHT); box(4, 13, 27, 23, GLASS)
    box(24, 26, 26, 26, GREEN); box(4, 26, 9, 26, DARK)
    box(9, 29, 22, 29, DARK); box(6, 30, 25, 31, CREAM); box(6, 31, 25, 31, DARK)
    letters = {"A": ("0110", "1001", "1001", "1111", "1001", "1001", "1001"), "T": ("111", "010", "010", "010", "010", "010", "010"), "/": ("001", "001", "010", "010", "010", "100", "100"),
               "R": ("1110", "1001", "1001", "1110", "1010", "1001", "1001"), "F": ("1111", "1000", "1000", "1110", "1000", "1000", "1000")}
    x = 5
    for letter in "AT/RF":
        for y, row in enumerate(letters[letter]):
            for i, dot in enumerate(row):
                if dot == "1": img.putpixel((x + i, 15 + y), (*(AMBER if letter in "RF" else GREEN if letter in "AT" else LIGHT), 255))
        x += len(letters[letter][0]) + 1
    img.save(ASSETS / "textures/item/logo.png")
    write(ASSETS / "models/item/logo.json", {"parent": "item/generated", "textures": {"layer0": "atrf:item/logo"}})


def data():
    # The desk block drops its pieces by itself, see DeskBlock.getDrops.
    write(DATA / "loot_table/blocks/serial_port.json", {"type": "minecraft:block", "pools": [{
        "rolls": 1, "entries": [{"type": "minecraft:item", "name": "atrf:serial_port"}], "conditions": [{"condition": "minecraft:survives_explosion"}]}]})

    gear = ("hollowcrafters_s38", "kenwoodland_ts440", "midlantern_cb", "icoal_mobile", "redstone_shack_scanner", "amethytron_amplifier", "amethytron_tuner", "amethytron_switch", "vibroblock_paddle", "redstone_shack_speaker", "cactuscraft_whip", "cactuscraft_beam", *(f"cactuscraft_{n}" for n in ("dipole", "folded_dipole", "inverted_v", "loop", "ground_plane", "j_pole", "discone", "turnstile")),
            *(f"skyhopper_{n}" for n in ("log_periodic", "quad", "helix", "dish")), "redstone_shack_telescope", "redstone_shack_rabbit_ears", "tellystone_33", "xerocks_telecopier", "quartztronics_tnc", "netherelec_sdr", "stony_studiocam", "stony_trinibrick", "harrisite_transmitter", "shurestone_55", "iomegalith_slab", "pickaxe_8591", "epstone_lx300", "stony_fm98", "stony_boombox", "stony_vegarock", "daewood_combo", "memorock_portavision", "mulestang_deluxe")
    for name in ("cobble_hub", "phone_jack", *gear):
        write(DATA / f"loot_table/blocks/{name}.json", {"type": "minecraft:block", "pools": [{
            "rolls": 1, "entries": [{"type": "minecraft:item", "name": f"atrf:{name}"}], "conditions": [{"condition": "minecraft:survives_explosion"}]}]})

    known = {"I": "#c:ingots/iron", "G": "#c:glass_blocks", "R": "#c:dusts/redstone", "Q": "#c:gems/quartz", "N": "#c:nuggets/iron",
             "O": "#c:ingots/gold", "C": "#c:ingots/copper", "S": "#c:strings", "P": "#minecraft:planks", "B": "minecraft:stone_button",
             "T": "minecraft:stone", "D": "#c:gems/diamond", "L": "#c:gems/lapis", "M": "minecraft:comparator", "Y": "#c:dyes/green",
             "K": "minecraft:obsidian", "E": "#c:dyes/red", "U": "#c:dyes/blue", "W": "#c:dyes/white", "V": "minecraft:basalt",
             "F": "minecraft:flint", "A": "minecraft:amethyst_shard", "X": "minecraft:gravel", "H": "#c:rods/wooden", "Z": "minecraft:redstone_torch", "J": "#c:chests/wooden", "1": "minecraft:lightning_rod", "2": "minecraft:note_block", "3": "minecraft:glowstone_dust", "4": "minecraft:paper"}

    def shaped(name, count, *pattern):
        used = sorted(set("".join(pattern)) - {" "})
        write(DATA / f"recipe/{name}.json", {
            "type": "minecraft:crafting_shaped", "category": "redstone", "pattern": list(pattern),
            "key": {k: ({"tag": known[k][1:]} if known[k][0] == "#" else {"item": known[k]}) for k in used},
            "result": {"id": f"atrf:{name}", "count": count}})

    shaped("dellslate_433d", 1, "III", "RMR", "IQI")
    shaped("viewsculk_14", 1, "IGI", "GZG", "IRI")
    shaped("wysestone_amber_12", 1, "PGP", "GZG", "PRP")
    shaped("stony_multiscan_17", 1, "IGI", "GZG", "QRQ")
    shaped("necrite_multisync_21", 1, "IGI", "GZG", "DRD")
    shaped("viewsculk_flat_15", 1, "OGO", "GAG", "DRD")
    shaped("dellslate_keyboard", 1, "BBB", "IRI")
    shaped("dellslate_mouse", 1, "BB", "IR", "I ")
    shaped("serial_port", 2, " N ", "NRN", "TTT")
    shaped("serial_cable", 2, "NSN", "CCC", "NSN")
    shaped("display_cable", 2, "NUN", "CCC", "NSN")
    shaped("peripheral_cable", 2, "NWN", "CCC", "NSN")
    shaped("network_cable", 2, "NLN", "CCC", "NSN")
    shaped("phone_cable", 2, "NCN", "CSC", "NCN")
    shaped("cobble_hub", 1, "ILI", "CMC", "TTT")
    shaped("phone_jack", 2, " W ", "NCN", " R ")
    shaped("cobble_etherstone", 1, "ITQ", "ILC", " O ")
    shaped("golem_ironlink", 1, "IIQ", "IDC", " O ")
    shaped("cobble_dialstone", 1, "ITQ", "ICR", " O ")
    shaped("golem_courier", 1, "IIQ", "IMR", " O ")
    shaped("creeptive_noteblaster", 1, "IYQ", "IAR", " O ")
    shaped("quartztronics_skylink", 1, "ITQ", "IAR", " O ")
    shaped("hollowcrafters_s38", 1, "PGP", "323", "PRP")
    shaped("kenwoodland_ts440", 1, "IGI", "2MA", "IRI")
    shaped("cactuscraft_whip", 1, " 1 ", " C ", "NIN")
    shaped("cactuscraft_beam", 1, "111", " C ", "NIN")
    shaped("cactuscraft_dipole", 1, "1C1", " I ", "NIN")
    shaped("cactuscraft_folded_dipole", 1, "111", "1C1", "NIN")
    shaped("cactuscraft_inverted_v", 1, " 1 ", "CIC", "NIN")
    shaped("cactuscraft_loop", 1, "CCC", "C C", "NIN")
    shaped("cactuscraft_ground_plane", 1, " 1 ", "CCC", "NIN")
    shaped("cactuscraft_j_pole", 1, "1 C", "CC ", "NIN")
    shaped("cactuscraft_discone", 1, "C1C", "1 1", "NIN")
    shaped("cactuscraft_turnstile", 1, " 1 ", "1C1", "NIN")
    shaped("skyhopper_log_periodic", 1, "111", "C1C", "NIN")
    shaped("skyhopper_quad", 1, "C1C", "1D1", "NIN")
    shaped("skyhopper_helix", 1, "ICC", "1DC", "NIN")
    shaped("skyhopper_dish", 1, "I I", "I1I", "NDN")
    shaped("redstone_shack_telescope", 1, " 1 ", " N ", "NEN")
    shaped("redstone_shack_rabbit_ears", 1, "1 1", " E ", "PPP")
    shaped("tellystone_33", 1, "I4I", "BMB", "TRT")
    shaped("xerocks_telecopier", 1, "GGG", "3M3", "TRT")
    shaped("pickaxe_8591", 1, "INI", "GMA", "IQI")
    shaped("epstone_lx300", 1, "INI", "RMR", "IUI")
    shaped("quartztronics_tnc", 1, "INI", "RAR", "TTT")
    shaped("netherelec_sdr", 1, "INI", "QAR", "INI")
    shaped("usb_cable", 2, "NIN", "CCC", "NSN")
    shaped("antenna_cable", 2, "NCN", "SCS", "NCN")
    shaped("audio_cable", 2, "NEN", "CCC", "NSN")
    shaped("video_cable", 2, "N3N", "CCC", "NSN")
    shaped("stony_studiocam", 1, "IGI", "R3Q", "HHH")
    shaped("stony_trinibrick", 1, "PGP", "3QR", "PIP")
    shaped("stony_vegarock", 1, "DGD", "3QR", "OAO")
    shaped("daewood_combo", 1, "IGI", "3QR", "MCM")
    shaped("memorock_portavision", 1, "1G ", "NQR", "BIB")
    shaped("mulestang_deluxe", 1, "1HI", "GQ2", "BIB")
    shaped("memorock_cassette", 1, "VNV", "S4S", "VCV")
    shaped("harrisite_transmitter", 1, "I3I", "QDR", "IAI")
    shaped("stony_fm98", 1, "I3I", "QMR", "IAI")
    shaped("stony_boombox", 1, "1HI", "2R2", "I3I")
    shaped("shurestone_55", 1, "NIN", "NAN", "IRI")
    shaped("stony_handycart", 1, "1I ", "GQ3", "IRI")
    shaped("hopperauge_wintv", 1, "I3Q", "IGR", " O ")
    shaped("polarock_600", 1, "IBI", "GR3", "I4I")
    shaped("inblock_i486sx_25", 1, "OQO", "QRQ", "NQN")
    shaped("inblock_i486dx4_100", 1, "OQO", "QDQ", "OLO")
    shaped("ocs_shard_5x_133", 1, "ODO", "KAK", "ODO")
    shaped("inblock_pentablock_100", 1, "OQO", "QMQ", "OLO")
    shaped("cyrock_6b86_166", 1, "OCO", "QMQ", "ODO")
    shaped("inblock_pentablock_mmx_233", 1, "ODO", "DMQ", "ODO")
    shaped("ocs_obelisk_k6_300", 1, "ODO", "KMA", "ODO")
    shaped("inblock_pentablock_zeon_400", 1, "DOD", "OMO", "DOD")
    shaped("kingstone_64", 1, "QEQ", "QDQ", "OOO")
    shaped("corsalt_128", 1, "DQD", "QRQ", "OOO")
    shaped("minecron_ecc_256", 1, "DUD", "QRQ", "OOO")
    shaped("minecron_slim_64", 1, "QUD", "OOO")
    shaped("quantumine_bigboot_340", 1, "III", "ADA", "III")
    shaped("maxtorch_lantern_250", 1, "III", "3D3", "III")
    shaped("maxtorch_beacon_800", 1, "IDI", "3D3", "IDI")
    shaped("maxtorch_candle_200", 1, "II", "3D", "II")
    shaped("ocs_gravel_1m", 1, "IXQ", "ILR", " O ")
    shaped("tridentite_9000", 1, "ILQ", "IYR", " O ")
    shaped("matrocks_millstone", 1, "ITQ", "ILD", " O ")
    shaped("blaze_voodrock", 1, "I3D", "I3D", " O ")
    shaped("mvidibloc_tnt", 1, "IDD", "IYD", " O ")
    shaped("realtuff_8029", 1, "IXQ", "ILC", " O ")
    shaped("cobble_etherstone_xl", 1, "ITQ", "IDC", " O ")
    shaped("cobble_dialstone_2400", 1, "ITQ", "ICN", " O ")
    shaped("golem_courier_56k", 1, "IDQ", "IMR", " O ")
    shaped("adlith_music", 1, "I2Q", "ICR", " O ")
    shaped("creeptive_noteblaster_32", 1, "I2Q", "IAD", " O ")
    shaped("chestec_235w", 1, "ICI", "PRP", "ICI")
    shaped("redsonic_300w", 1, "IOI", "ERE", "IOI")
    shaped("corsalt_400w", 1, "IOI", "DMD", "IOI")
    shaped("asustone_pvi", 1, "NQN", "CTC", "RMR")
    shaped("asustone_p55", 1, "OQN", "CTC", "RMR")
    shaped("gigablock_ga586", 1, "OQN", "CUC", "RMR")
    shaped("asustone_xg", 1, "OQO", "CTC", "RMR")
    shaped("toshibamboo_pa30", 1, "ICI", "RDR", "III")
    shaped("chestec_crate", 1, "PPP", "I J", "PPP")
    shaped("chestec_shulker", 1, "IAI", "I J", "III")
    shaped("chestec_stack", 1, "III", "J J", "PPP")
    shaped("midlantern_cb", 1, "IGI", "2R3", "PPP")
    shaped("icoal_mobile", 1, "IGI", "2RA", "III")
    shaped("redstone_shack_scanner", 1, "IGI", "3MA", "IEI")
    shaped("amethytron_amplifier", 1, "IAI", "3D3", "IRI")
    shaped("amethytron_tuner", 1, "IAI", "CMC", "III")
    shaped("amethytron_switch", 1, "IAI", "CBC", "III")
    shaped("vibroblock_paddle", 1, "E E", "ORO", "III")
    shaped("redstone_shack_speaker", 1, "PSP", "S2S", "PRP")
    shaped("screwdriver", 1, "I", "I", "E")
    shaped("inblock_i486dx_33", 1, "OQO", "QRQ", "OQO")
    shaped("inblock_i486dx2_66", 1, "OQO", "QLQ", "ODO")
    shaped("ocs_shard_dx4_100", 1, "OKO", "ADA", "OKO")
    shaped("kingstone_16", 1, "QEQ", "OOO")
    shaped("kingstone_32", 1, "QEQ", "QRQ", "OOO")
    shaped("minecron_64", 1, "QUQ", "QDQ", "OOO")
    shaped("seagravel_rock_40", 1, "III", "XRX", "III")
    shaped("western_diggital_cavern_80", 1, "III", "LRL", "III")
    shaped("seagravel_boulder_170", 1, "III", "XDX", "III")
    shaped("ocs_flint_mga", 1, "IFQ", "IYR", " O ")
    shaped("ocs_basalt_vga", 1, "IVQ", "ILR", " O ")
    shaped("dellslate_145w", 1, "ICI", "CRC", "ICI")
    shaped("blockway_p5", 1, "IQI", "KMW", "IRI")
    shaped("chestec_pallet", 1, "III", "I J", "PPP")
    shaped("inblock_pentablock_75", 1, "OQO", "QMQ", "OQO")
    shaped("inblock_pentablock_133", 1, "ODO", "QMQ", "ODO")
    shaped("ocs_obelisk_100", 1, "OKO", "AMA", "OKO")
    shaped("mvidibloc_prism_2m", 1, "IAQ", "IYD", " O ")
    shaped("ocs_obsidian_3d", 1, "IQA", "IOD", " O ")
    shaped("mvidibloc_rivet", 1, "IDA", "IDQ", " O ")
    shaped("blockway_200w", 1, "ICI", "CMC", "ICI")
    shaped("redsonic_150w", 1, "ICI", "ERE", "ICI")
    shaped("enerminer_250w", 1, "IOI", "CMC", "IOI")
    shaped("dellslate_d433", 1, "NQN", "CYC", "RMR")
    shaped("blockway_b5", 1, "NQN", "CWC", "RMR")
    shaped("gigablock_ga486", 1, "NQN", "CUC", "RMR")
    shaped("minestar_ms5", 1, "NQN", "CEC", "RMR")
    shaped("netherserver_lc", 1, "III", "QMQ", "IOI")
    shaped("ultra_petal", 1, "III", "AMA", "IOI")
    shaped("inblock_pentablock_pro_200", 1, "ODO", "DMD", "ODO")
    shaped("ocs_obelisk_mp_266", 1, "OKO", "DMD", "OKO")
    shaped("kingstone_ecc_128", 1, "QEQ", "DRD", "OOO")
    shaped("western_diggital_quarry_500", 1, "III", "DLD", "III")
    shaped("pickaxe_350w", 1, "IOI", "MRM", "IOI")
    shaped("sunflower_380w", 1, "IOI", "MAM", "IOI")
    shaped("pickaxe_d5", 1, "OQO", "CYC", "RMR")
    shaped("sunflower_u2", 1, "OQO", "CAC", "RMR")
    shaped("minestone_disc", 1, " G ", "GYG", " G ")
    shaped("verbatlith_cdrw", 1, " G ", "GLG", " G ")
    shaped("sandstone_stick", 1, "VQN", "VER")
    shaped("netherelec_pebble", 1, "N1N", "VMN", "VER")
    shaped("hopperauge_pockettv", 1, "NGN", "VMN", "VER")
    shaped("maxshell_floppy", 1, "VNV", "VCV", "V4V")
    shaped("iomegalith_slab", 1, "INI", "RMR", "IEI")
    shaped("compick_prismario", 1, "IGI", "RMR", "ILI")
    shaped("compick_cell_60", 1, "ICI", "RUR", "III")
    shaped("toshibamboo_425", 1, "IGI", "RMR", "IBI")
    shaped("kingstone_slim_16", 1, "QE", "OO")
    shaped("minecron_slim_32", 1, "QU", "OO")
    shaped("seagravel_pebble_40", 1, "II", "XR", "II")
    shaped("western_diggital_burrow_120", 1, "II", "LR", "II")
    shaped("toshibamboo_pa24", 1, "ICI", "RRR", "III")
    write(RES / "data/minecraft/tags/block/mineable/pickaxe.json", {"values": ["atrf:desk", "atrf:toshibamboo_425", "atrf:compick_prismario", "atrf:serial_port", "atrf:shared", "atrf:cobble_hub", "atrf:phone_jack", *(f"atrf:{name}" for name in gear)]})


def font(bdf):
    out, code, rows = bytearray(), None, None
    for line in Path(bdf).read_text(encoding="utf-8").splitlines():
        if line.startswith("ENCODING"): code = int(line.split()[1])
        elif line == "BITMAP": rows = []
        elif line == "ENDCHAR":
            assert len(rows) == 16
            if 0 <= code < 65536: out += struct.pack(">H16B", code, *rows)
            rows = None
        elif rows is not None: rows.append(int(line, 16))
    path = ASSETS / "font/spleen.bin"
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(out)
    print("font:", len(out) // 18, "characters")


cases(); boards(); 
disc(label=(98, 160, 84), art=lambda g: (g.rect(0, 9, g.w, 15, (134, 98, 68)), g.rect(0, 9, g.w, 10, (74, 126, 62)), g.rect(2, 3, 7, 4, WHITE), g.rect(2, 5, 5, 6, (190, 224, 180)), g.rect(10, 11, 12, 13, (150, 154, 158))))
disc("verbatlith_cdrw", (54, 74, 146), (-26, -10, 14), lambda g: (g.rect(3, 3, 8, 4, WHITE), g.rect(0, 10, g.w, 15, (226, 224, 214)), g.rect(3, 12, 12, 13, (160, 164, 176))));  monitor(); monitors(); keyboard(); mouse()
laptop("toshibamboo_425", (84, 87, 94), (58, 60, 67), (208, 58, 46), (176, 180, 188), (92, 124, 172))
laptop("compick_prismario", (44, 48, 54), (74, 78, 84), (46, 160, 150), (188, 66, 56), (46, 140, 134), True)
desk(); parts(); drives(); port(); hub(); jack(); gear(); brands(); tab_logo(); flat(); data(); fit()
if len(sys.argv) > 1: font(sys.argv[1])
