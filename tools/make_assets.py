"""Draws the textures and writes the models, block states, recipes and loot tables of AT/RF.

Run from the project folder: python tools/make_assets.py [path to Spleen 8x16 bdf]
The font is only rebuilt when the path is given. Needs Pillow.
"""
import json, random, struct, sys
from pathlib import Path
from PIL import Image

RES = Path(__file__).resolve().parent.parent / "src/main/resources"
ASSETS, DATA = RES / "assets/atrf", RES / "data/atrf"

CASE, SHADE, DARK = (201, 198, 182), (170, 167, 152), (75, 75, 80)
WHITE, INK, SILVER, METAL = (238, 238, 234), (40, 40, 46), (206, 210, 216), (150, 154, 160)
BLACK, STEEL, BLUE = (26, 27, 31), (174, 178, 184), (47, 95, 168)
SIDES = {"north": (0, 1), "south": (0, 1), "east": (2, 1), "west": (2, 1), "up": (0, 2), "down": (0, 2)}


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8", newline="\n")


def tint(c, d):
    return tuple(max(0, min(255, v + d)) for v in c)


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
        if 0 <= x < self.w and 0 <= y < self.h: self.img.putpixel((self.x + int(x), self.y + int(y)), tuple(c) + (255,))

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


class Atlas:
    """Packs one picture per cube face into one texture.

    Pictures are drawn with fine dots per model unit. When it is saved, every two by two dots become one pixel, and the plain
    surfaces get bright and dark edges and a few specks. That keeps the pixels as large as they look good next to Minecraft's own.
    """

    def __init__(self, name, size, fine=1):
        self.name, self.size, self.fine = name, size, fine
        self.img = Image.new("RGBA", (size, size), CASE + (255,))
        self.x = self.y = self.row = 0
        self.rng = random.Random(433)
        self.elements, self.sides, self.coarse = [], [], None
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

    def box(self, a, b, color=CASE, paint=None, skip=(), glow=False, turn=None):
        """Every side gets a light upper edge and a dark lower one. Paint has a function for some sides, which gets a {@link Face}."""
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
                self.sides.append((face, tuple(color), glow))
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
        write(ASSETS / f"models/{name}.json", {"parent": "block/block", **extra, "textures": {"all": tex, "particle": tex}, "elements": [moved(e) for e in self.elements]})

    def pixels(self):
        out = Image.new("RGBA", (self.size // 2, self.size // 2), CASE + (255,))
        far = lambda a, b: sum(abs(p - q) for p, q in zip(a, b))
        for face, color, glow in self.sides:
            w, h = (face.w + 1) // 2, (face.h + 1) // 2
            grid = [[None] * w for _ in range(h)]
            for y in range(h):
                for x in range(w):
                    dots = [face.get(i, j) for j in range(y * 2, min(face.h, y * 2 + 2)) for i in range(x * 2, min(face.w, x * 2 + 2))]
                    # Small things win over the surface they are on.
                    grid[y][x] = max(set(dots), key=lambda c: (dots.count(c) + (0.9 if far(c, color) > 60 else 0), far(c, color), c))
            shade = [[0] * w for _ in range(h)]
            for _ in range(w * h // 18 if w > 3 and h > 3 and not glow else 0):
                x, y, d = self.rng.randrange(w), self.rng.randrange(h), self.rng.choice((-13, -9, 9))
                for i in range(self.rng.randint(1, 3)):
                    if x + i < w: shade[y][x + i] = d
            for y in range(h):
                for x in range(w):
                    c = grid[y][x]
                    if far(c, color) < 90 and not glow:  # The surface itself
                        base = sum(p - q for p, q in zip(c, color)) / 3 * 1.3
                        d = shade[y][x] if base == 0 else base
                        if h > 2: d += 22 if y == 0 else -26 if y == h - 1 else 0
                        if w > 2: d += 14 if x == 0 else -16 if x == w - 1 else 0
                        c = ramp(color, d) if far(c, tint(color, base / 1.3)) < 12 else ramp(c, d - base)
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


INSIDE = (154, 157, 163)
BEHIND = (0, 0, -1)  # Room for the cables behind a case, see Chassis.BEHIND
HELD = {"thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375] * 3},
        "firstperson_righthand": {"rotation": [0, 225, 0], "translation": [0, 3, 0], "scale": [0.4] * 3},
        "firstperson_lefthand": {"rotation": [0, 45, 0], "translation": [0, 3, 0], "scale": [0.4] * 3},
        "ground": {"translation": [0, 3, 0], "scale": [0.25] * 3}, "fixed": {"rotation": [0, 180, 0], "scale": [0.5] * 3}}


def live_item(name, texture, gui):
    """An item that the renderer of its block draws, so that it looks the way the block did."""
    write(ASSETS / f"models/item/{name}.json", {"parent": "builtin/entity", "gui_light": "side", "textures": {"particle": texture},
                                                "display": {**HELD, "gui": gui}})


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
    slits(f, 3, y + 2, 19, y + 8, color)
    for i in range(4): plug(f, 8 + i * 12, y + 8)
    for x, c in ((40, (79, 166, 106)), (48, (138, 95, 192))): round_socket(f, x, y + 2, c)
    for x in (1, f.w - 2): f.dot(x, y + 1, tint(color, -80)); f.dot(x, y + 12, tint(color, -80))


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


def flat_case(name="dellslate_433d", CASE=CASE, badge=None, lid_paint=None, plate=None):
    a = Atlas(name, 256, 4)
    plate = plate or CASE

    def front(f):
        if badge: badge(f)
        for x in (16, 40): f.rect(x, 2, x + 2, -2, tint(CASE, -34))
        if not badge: f.pixels(2, 2, ("bwbwwb", "dwdwdd"), {"b": BLUE, "d": tint(BLUE, -26), "w": (226, 232, 240)})
        # The USB socket is under the badge. See Chassis.usb.
        recess(f, 46, 2, 54, 10, CASE)

    side = lambda f: slits(f, 5, 4, f.w - 5, 11, CASE)
    a.box([1, 0, 5], [15, 3.5, 5.5], CASE, paint={"north": front, "south": hollow})
    drive(a.box, 2.02, plate)
    drive(a.box, 0.4, plate, False)
    a.box([1, 0, 15.5], [15, 3.5, 16], CASE, paint={"south": lambda f: rear(f, CASE), "north": hollow})
    a.box([1, 0, 5.5], [1.5, 3.5, 15.5], CASE, paint={"west": side, "east": hollow}, skip=("north", "south"))
    a.box([14.5, 0, 5.5], [15, 3.5, 15.5], CASE, paint={"east": side, "west": hollow}, skip=("north", "south"))
    a.box([1.5, 0, 5.5], [14.5, 0.5, 15.5], INSIDE, skip=("north", "south", "east", "west"))
    cables_inside(a.box)
    a.save_texture()
    a.model(f"block/{name}_case", BEHIND)
    lid(name, CASE, lid_paint or (lambda f: slits(f, 6, 30, 22, 38, CASE)))
    live_item(name, f"atrf:block/{name}", {"rotation": [30, 45, 0], "translation": [0, 3.5, 0], "scale": [0.68] * 3})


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


def tower_case(name, color, front, lid_paint=None, side_paint=None, plate=None):
    """The same case standing on its side. The front is painted 14 dots wide and 56 high."""
    a = Atlas(name, 256, 4)

    def box(p, q, *args, **kw):  # Given for a case that lies flat.
        a.box([p[1] + 1, 15 - q[0], p[2]], [q[1] + 1, 15 - p[0], q[2]], *args, **kw)

    def back(f):  # Seen from behind, x runs from the case on the left to the lid on the right. Matches the sockets.
        for x in (4, 8): f.rect(x, 2, x + 2, 8, tint(color, -84))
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
    a.box([1, 0, 15.5], [4.5, 14, 16], color, paint={"south": back, "north": hollow})
    a.box([1, 0, 5.5], [4.5, 0.5, 15.5], color, paint={"down": foot, "up": hollow}, skip=("north", "south"))
    a.box([1, 13.5, 5.5], [4.5, 14, 15.5], color, paint={"down": hollow}, skip=("north", "south"))
    a.box([1, 0.5, 5.5], [1.5, 13.5, 15.5], color, paint={"east": hollow, **({"west": side_paint} if side_paint else {})}, skip=("north", "south", "up", "down"))
    cables_inside(lambda p, q, c, skip, paint=None: box(p, q, c, skip=("west",), **({"paint": {"east": lambda f: [f.rect(x, 0, x + 1, f.h, (170, 172, 180)) for x in range(0, f.w, 2)]}} if paint else {})))
    a.save_texture()
    a.model(f"block/{name}_case", BEHIND)
    lid(name, color, lid_paint)
    live_item(name, f"atrf:block/{name}", {"rotation": [30, 45, 0], "translation": [3, 0.5, 0], "scale": [0.72] * 3})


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
        f.small(lambda g: [g.dot(x, y, grille) for y in range(1, g.h - 2) for x in range(2, g.w - 2) if (x + y) % 2])

    def back(f):
        rear(f, color)
        f.rect(1, 16, -1, 17, tint(color, -36))
        for cx in (15, 41): rotor(f, cx, 35, 10.5, (196, 200, 206), (84, 88, 96), METAL)
        f.rect(25, 47, 31, 51, INK); f.rect(26, 48, 30, 50, (12, 12, 14))

    def side(f):
        slits(f, 5, 24, f.w - 5, 44, color)
        f.rect(1, 16, -1, 17, tint(color, -36))
        for y in (4, 10): f.rect(4, y, f.w - 4, y + 1, tint(color, -20))

    a.box([1, 9.5, 5], [15, 13.5, 5.5], color, paint={"north": top, "south": hollow})
    drive(lambda p, q, *args, **kw: a.box([p[0], p[1] + 10, p[2]], [q[0], q[1] + 10, q[2]], *args, **kw), 2.02, color)
    a.box([1, 0, 5], [15, 5, 5.5], color, paint={"north": bottom})
    for x in (1, 14.3): a.box([x, 5, 5], [x + 0.7, 9.5, 5.5], color)
    a.box([0.9, 0, 4.85], [15.1, 0.5, 5], tint(color, -50), skip=("south",))
    a.box([1, 0, 15.5], [15, 13.5, 16], color, paint={"south": back, "north": hollow})
    a.box([1, 0, 5.5], [1.5, 13.5, 15.5], color, paint={"west": side, "east": hollow}, skip=("north", "south"))
    a.box([14.5, 0, 5.5], [15, 13.5, 15.5], color, paint={"east": side, "west": hollow}, skip=("north", "south"))
    a.box([1.5, 0, 5.5], [14.5, 0.5, 15.5], color, skip=("north", "south", "east", "west"))
    a.box([1.5, 9.5, 5.5], [14.5, 10.5, 15.5], INSIDE, skip=("north", "south", "east", "west"))
    a.box([1.5, 4.7, 5.5], [14.5, 5, 9.7], (70, 72, 78), skip=("north", "south", "east", "west"))
    sockets = lambda f: [f.rect(x, 5, x + 2, 13, (20, 22, 26)) for x in range(3, f.w - 2, 8)]
    a.box([1.5, 5, 9.6], [14.5, 9.5, 9.7], (46, 60, 52), skip=("south", "east", "west", "up", "down"), paint={"north": sockets})
    for i in range(1, 6): a.box([1.7 + i * 2.1, 5, 5.2], [1.8 + i * 2.1, 9.5, 9.6], (96, 98, 104), skip=("up", "down", "south"))
    fan = lambda f: rotor(f, f.w / 2, f.h / 2, 4.2, (74, 76, 84), (96, 100, 110), (150, 154, 160))
    for z in (5.8, 8.2): a.box([11, 10.5, z], [14, 12.8, z + 1], (58, 60, 66), paint={"north": fan, "south": fan}, skip=("down",))
    for i, c in enumerate(((240, 180, 41), (184, 58, 46), (36, 36, 40), (240, 180, 41))): a.box([10.1, 10.5, 11.3 + i * 0.35], [10.5, 11.3, 11.55 + i * 0.35], c, skip=("down",))
    a.save_texture()
    a.model(f"block/{name}_case", BEHIND)
    lid(name, color)
    live_item(name, f"atrf:block/{name}", {"rotation": [30, 45, 0], "translation": [0, 0.3, 0], "scale": [0.6] * 3})


def cases():
    flat_case()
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
        f.pixels(2, 42, ("ppppp", "pkpkp", "ddddd"), {"p": pink, "k": black, "d": tint(pink, -30)})  # The nose
        slits(f, 3, 50, 11, 54, white, 2)

    big_spots = spots(((6, 5, 5, 4), (20, 14, 6, 5), (24, 2, 3, 3), (9, 19, 4, 2)))
    tower_case("blockway_p5", white, blockway, big_spots, spots(((5, 6, 4, 4), (14, 18, 5, 6), (3, 24, 3, 2))))

    grey, wood, dark_wood, latch = (148, 151, 150), (166, 118, 58), (108, 72, 32), (214, 218, 222)

    def chestec(f):
        """A chest, with the drives in its lid."""
        for y in range(f.h):
            for x in range(f.w): f.dot(x, y, tint(wood, (y // 6 % 2) * -10 + (-14 if y % 6 == 5 else 6 if y % 6 == 0 else 0)))
        for y0, y1 in ((0, 2), (18, 20), (f.h - 2, f.h)): f.rect(0, y0, f.w, y1, dark_wood)
        f.rect(0, 0, 1, f.h, dark_wood); f.rect(-1, 0, f.w, f.h, dark_wood)
        recess(f, 2, 20, 11, 30, (120, 84, 44))
        f.pixels(4, 36, ("lll", "lkl", "ddd"), {"l": latch, "k": (84, 88, 96), "d": tint(latch, -50)})
        slits(f, 3, 46, 11, 52, wood)

    tower_case("chestec_pallet", grey, chestec, lambda f: slits(f, 34, 12, 50, 32, grey), plate=(74, 76, 80))

    def crate(f):
        """Planks with a frame around them."""
        for y in range(f.h):
            for x in range(f.w): f.dot(x, y, tint(wood, -14 if y % 5 == 4 else 6 if y % 5 == 0 else 0))
        for x0, x1 in ((0, 2), (f.w - 2, f.w)): f.rect(x0, 0, x1, f.h, dark_wood)
        f.rect(0, 0, f.w, 1, dark_wood); f.rect(0, f.h - 1, f.w, f.h, dark_wood)
    crate_lid = lambda f: (crate(f), [f.rect(x, 4, x + 2, f.h - 4, dark_wood) for x in (14, f.w - 16)])
    flat_case("chestec_crate", wood, crate, crate_lid, (74, 76, 80))

    purple, shell = (142, 100, 146), (108, 72, 112)

    def shulker(f):
        """Two shells, and somebody looks out between them."""
        f.rect(0, 0, f.w, 1, tint(purple, 24))
        for y in (18, 33): f.rect(0, y, f.w, y + 1, shell)
        f.rect(1, 1, 2, 18, tint(purple, 14)); f.rect(-2, 1, -1, 18, tint(purple, -20))
        recess(f, 2, 20, 11, 30, shell)
        f.rect(1, 35, f.w - 1, 43, (60, 40, 64))
        f.pixels(4, 36, ("yyy", "kyk", "yyy"), {"y": (226, 220, 150), "k": (40, 34, 30)})
        slits(f, 3, 47, 11, 53, purple, 2)
    ribs = lambda f: [f.rect(4, y, f.w - 4, y + 2, shell) for y in range(6, f.h - 6, 10)]
    tower_case("chestec_shulker", purple, shulker, ribs, ribs, plate=(96, 64, 100))
    latches = lambda f: f.pixels(4, 2, ("wwww", "wllw", "dlkd", "dddd"), {"w": wood, "l": latch, "k": (84, 88, 96), "d": dark_wood})
    server_case("chestec_stack", (70, 72, 78), (104, 106, 112), latches)


def boards():
    """Drawn as large as they are, with the sockets where the slots are."""
    def board(name, color, line, heatsink, badge, modern):
        a = Atlas(name, 128, 4)
        shift = (8 - 5.9, 8 - 0.9, 8 - 10.6)
        box = lambda p, q, *args, **kw: a.box([p[i] + shift[i] for i in range(3)], [q[i] + shift[i] for i in range(3)], *args, **kw)
        silk = tint(color, 90)

        def traces(f):
            for i in range(5): f.rect(15 + i % 2, 3 + i * 3, 18, 4 + i * 3, line)                   # From the processor to the memory
            for i in range(4): f.rect(20 + i * 3, 16, 21 + i * 3, 19 + i, line)
            for i in range(6): f.rect(3 + i * 4, 21 + i % 3, 4 + i * 4, f.h - 3 - i % 2 * 3, line)   # Down between the cards
            for y in (20, 38): f.rect(3, y, f.w - 6, y + 1, line)
            f.rect(17, 0, f.w - 1, 1, silk); f.rect(17, 0, 18, 3, silk)
            for x, y in ((1, 1), (f.w - 3, 1), (1, f.h - 3), (f.w - 3, f.h - 3)): f.rect(x, y, x + 2, y + 2, GOLD); f.dot(x, y, tint(color, -40))
            f.art(f.w - 2 - len(badge[0]), f.h - 9, badge, {"w": (236, 236, 236), "k": (24, 24, 26), "y": GOLD, "r": (204, 48, 42), "b": (90, 140, 226)})

        box([1.6, 0.5, 5.7], [10.2, 0.9, 15.5], color, paint={"up": traces})
        socket = (232, 226, 206) if not modern else (214, 220, 226)

        def holes(f):
            for x in range(1, f.w - 1):
                for y in range(1, f.h - 1):
                    if not (5 <= x < f.w - 5 and 5 <= y < f.h - 5) and (x + y) % 2: f.dot(x, y, tint(socket, -90))
            f.rect(5, 5, f.w - 5, f.h - 5, tint(socket, -26))
        box([6, 0.9, 5.95], [9.6, 1.1, 9.6], socket, skip=("down",), paint={"up": holes})
        groove = lambda f: f.rect(1, f.h // 2 if f.h > 2 else 1, f.w - 1, f.h // 2 + 1, (26, 26, 30))
        bank = (232, 226, 206) if not modern else (46, 46, 52)
        for z in (6, 7.3, 8.6, 9.9):
            box([1.7, 0.9, z - 0.12], [5.7, 1.2, z + 0.62], bank, skip=("down",), paint={"up": groove})
            for x in (1.62, 5.55): box([x, 0.9, z], [x + 0.2, 1.7, z + 0.5], (236, 236, 230) if modern else METAL, skip=("down",))
        deep = lambda f: f.rect(f.w // 2 if f.w > 2 else 1, 1, (f.w // 2 if f.w > 2 else 1) + 1, f.h - 1, (22, 22, 26))
        for x in (2.9, 5.4, 7.9): box([x - 0.17, 0.9, 11], [x + 0.57, 1.25, 14.6], (82, 52, 40) if not modern else (240, 238, 230), skip=("down",), paint={"up": deep})
        # The chip that ties it all together, some with a little heat sink
        chip(box, "up", 6.3, 0.9, 10, 0.9, 0.75)
        if heatsink != CHIP:
            for i in range(3): box([6.35 + i * 0.3, 1.04, 10.05], [6.5 + i * 0.3, 1.4, 10.7], heatsink, skip=("down",))
        chip(box, "up", 4.05, 0.9, 11.4, 0.6, 1.1, color=(44, 44, 50))
        chip(box, "up", 6.6, 0.9, 12.2, 0.55, 0.9)
        box([4.12, 1.04, 11.6], [4.58, 1.06, 12.3], WHITE, skip=("down",))                            # The BIOS has a paper on it
        for x, z in ((9.9, 6.3), (9.9, 7), (9.9, 7.7), (9.9, 8.4)): can(box, x, 0.9, z, 0.17, 0.5)
        for x, z in ((8.2, 10.3), (8.6, 10.3), (6.7, 14)): can(box, x, 0.9, z, 0.15, 0.4, (30, 32, 38))
        coin = lambda f: f.rect(1, 1, f.w - 1, f.h - 1, (222, 226, 232))
        box([8.85, 0.9, 13.1], [9.75, 1.05, 13.8], (196, 200, 206), skip=("down",), paint={"up": coin})  # The battery of the clock
        box([8.95, 0.9, 13], [9.65, 1.05, 13.9], (196, 200, 206), skip=("down",), paint={"up": coin})
        pins = lambda f: [f.dot(x, y, GOLD) for x in range(f.w) for y in range(1, f.h - 1) if y % 2]
        box([9.2, 0.9, 10.6], [9.65, 1.25, 12.8], (46, 78, 150) if modern else (40, 40, 46), skip=("down",), paint={"up": pins})
        box([9.8, 0.9, 11.2], [10.15, 1.5, 12.7], (240, 238, 230), skip=("down",))
        box([8.7, 0.9, 14.5], [10, 1.9, 15.5], SILVER, skip=("down",), paint={"south": lambda f: (f.rect(1, 1, 2, f.h - 1, (138, 95, 192)), f.rect(3, 1, 4, f.h - 1, (79, 166, 106)))})
        a.save_texture()
        a.model(f"item/{name}", display={**big(1.35), "gui": {"rotation": [45, 25, 0], "scale": [1.35] * 3}})

    board("dellslate_d433", (40, 118, 66), (70, 154, 94), CHIP, ["bbb", "b.b", "bbb"], False)
    board("blockway_b5", (198, 178, 124), (166, 144, 92), CHIP, ["wkw", "kkw", "wwk"], True)
    board("gigablock_ga486", (32, 80, 168), (72, 124, 208), (212, 140, 40), ["yyy", "y..", "y.y", "yyy"], False)
    board("pickaxe_d5", (28, 92, 70), (56, 140, 108), (190, 194, 200), ["bbb", ".b.", ".b."], True)
    board("sunflower_u2", (84, 70, 130), (124, 108, 176), (222, 178, 60), ["y.y", ".k.", "y.y"], True)
    board("asustone_pvi", (44, 62, 92), (84, 106, 146), CHIP, ["www", "w.w", "www"], False)
    board("asustone_p55", (38, 42, 60), (86, 94, 128), (90, 130, 200), ["ww.", "w.w", "ww."], True)
    board("gigablock_ga586", (36, 88, 184), (82, 134, 222), (212, 140, 40), ["yyy", "y..", "y.y", "yyy"], True)
    board("asustone_xg", (30, 32, 38), (90, 92, 100), GOLD, ["y.y", ".y.", "y.y"], True)
    board("minestar_ms5", (150, 34, 34), (194, 70, 62), (60, 60, 68), ["k..k", ".kk.", "kkkk", "k..k"], True)


def disc(name="minestone_disc", label=(104, 186, 78), tone=(0, 0, 0)):
    a = Atlas(name, 128, 8)
    rows = ((-1.8, 1.1), (-1.45, 1.45), (-0.9, 1.8), (0.9, 1.45), (1.45, 1.1), (1.8, 0))

    def shine(z0, half):
        """Light on the tracks: bands of color that turn around the middle."""
        import math

        def paint(f):
            for y in range(f.h):
                for x in range(f.w):
                    dx, dz = (x + 0.5) / 8 - half, (y + 0.5) / 8 + z0
                    r, t = (dx * dx + dz * dz) ** 0.5, math.atan2(dz, dx) * 2
                    glow = max(0, math.cos(t - 0.7)) ** 3
                    c = [198 + tone[k] + 34 * glow + 40 * glow * math.sin(r * 4 + k * 2.1) for k in range(3)]
                    if r > 1.68: c = [v - 34 for v in c]
                    f.dot(x, y, [int(max(0, min(255, v))) for v in c])
        return paint
    for (z0, half), (z1, _) in zip(rows, rows[1:]): a.box([8 - half, 7.92, 8 + z0], [8 + half, 8.08, 8 + z1], (206, 214, 226), paint={"up": shine(z0, half), "down": shine(z0, half)})

    def top(f):
        f = f.turned()
        f.rect(0, 0, f.w, f.h, label); f.rect(0, 0, f.w, 1, tint(label, 30)); f.rect(0, f.h - 1, f.w, f.h, tint(label, -30))
        f.pixels(2, 2, ("sr", "rs") if name == "minestone_disc" else ("yy", "yw"), {"s": (150, 154, 158), "r": (200, 60, 48), "y": (238, 206, 96), "w": WHITE})
        f.rect(8, 2, 14, 4, WHITE); f.rect(4, 12, 12, 14, tint(label, 50))
    a.box([7, 8.08, 7], [9, 8.1, 9], label, paint={"up": top}, skip=("down",))
    a.box([7.75, 8.1, 7.75], [8.25, 8.12, 8.25], (40, 42, 48), skip=("down",))
    a.save_texture()
    a.model(f"item/{name}", display={**big(3.4), "gui": {"rotation": [60, 20, 0], "scale": [3.7] * 3}})


def monitor():
    a = Atlas("viewsculk_14", 256, 4)
    back = (190, 187, 171)

    def glass(f):  # Dark, with the light of a window in one corner
        f.rect(4, 8, f.w - 4, f.h - 8, (30, 35, 36))
        for y in range(9, f.h - 9):
            for x in range(5, f.w - 5):
                d = (x - 5) + (y - 9)
                if d < 9: f.dot(x, y, (44, 51, 52))
                elif 11 < d < 14: f.dot(x, y, (38, 44, 45))

    def chin(f):
        f.rect(3, 2, 8, 6, (20, 120, 130)); f.rect(4, 3, 7, 5, (41, 223, 235))
        f.rect(10, 3, 22, 4, tint(CASE, -70)); f.rect(10, 5, 18, 6, tint(CASE, -44))
        for x in (28, 33): f.rect(x, 2, x + 3, 6, tint(CASE, -56)); f.rect(x, 2, x + 3, 3, tint(CASE, -86)); f.dot(x + 1, 4, tint(CASE, 20))  # Brightness and contrast

    def top(f): slits(f, 6, 3, f.w - 6, f.h - 3, back)
    def behind(f):
        slits(f, 5, 4, f.w - 5, 15, back)
        f.rect(4, 18, 16, 26, (226, 224, 214)); f.rect(5, 19, 13, 20, INK); f.rect(5, 21, 15, 22, (150, 150, 146)); f.rect(5, 23, 12, 24, (150, 150, 146))
        plug(f, 16, f.h - 6, (90, 92, 100))
    side = lambda f: slits(f, 3, 5, f.w - 3, 16, back)
    a.box([4, 0, 7.4], [12, 0.5, 14], tint(CASE, -22), skip=("down",))
    a.box([5.5, 0.5, 8.4], [10.5, 1, 13], SHADE, skip=("up", "down"))
    a.box([2, 1, 6], [14, 12, 9], paint={"north": glass})
    a.box([2, 10.2, 5.4], [14, 12, 6], skip=("south",))
    a.box([2, 1, 5.4], [14, 2.8, 6], skip=("south",), paint={"north": chin})
    for x in (2, 13.2): a.box([x, 2.8, 5.4], [x + 0.8, 10.2, 6], skip=("south", "up", "down"))
    # The bezel falls away towards the glass, all around the picture.
    a.box([2.8, 10, 5.65], [13.2, 10.2, 6], tint(CASE, -96), skip=("south", "up"))
    a.box([2.8, 2.8, 5.65], [13.2, 3, 6], tint(CASE, -40), skip=("south", "down"))
    for x in (2.8, 13): a.box([x, 3, 5.65], [x + 0.2, 10, 6], tint(CASE, -66), skip=("south", "up", "down"))
    a.box([2.5, 1.4, 9], [13.5, 11.6, 11.5], tint(back, 4), skip=("north",))
    a.box([3.3, 2, 11.5], [12.7, 11, 15], back, paint={"up": top, "south": behind, "east": side, "west": side}, skip=("north",))
    a.save()
    a.model("item/viewsculk_14", (0, 2, -2), display={
        "gui": {"rotation": [30, 45, 0], "scale": [0.68] * 3},
        "firstperson_righthand": {"rotation": [0, 225, 0], "scale": [0.4] * 3}})


KEY_ROWS = [0]


def keys(row, color, marks=None):
    """Paints one row of keys as somebody in front of them sees it. The row is a list of widths in dots, below zero for a gap."""
    KEY_ROWS[0] += 1
    odd = KEY_ROWS[0] % 2  # So that light and dark keys don't make stripes across the rows

    def paint(f):
        f = f.turned()

        def draw(g):
            x = 0
            for i, w in enumerate(row):
                c = marks.get(i, color) if marks else color
                end = g.w if i == len(row) - 1 else round((x * 2 + abs(w)) / 2)
                for k in range(x, end):
                    for y in range(g.h): g.dot(k, y, tint(c, (8 if y == 0 and g.h > 1 else 0) - (sum(c) // 20 if i % 2 == odd else 0)) if w > 0 else tint(color, -110))
                x = end
        f.small(draw)
    return paint


def keyboard():
    a = Atlas("dellslate_keyboard", 128, 4)
    light, dark = (228, 225, 210), (170, 168, 156)

    def top(f):
        f = f.turned()
        f.rect(1, 1, f.w - 1, 4, tint(CASE, -16))
        for x in (34, 36, 38): f.dot(x, 2, (110, 160, 80))  # Num, caps and scroll lock
        f.rect(3, 2, 9, 3, BLUE)
    a.box([4.5, 0, 0.2], [15, 0.9, 4], paint={"up": top})
    a.box([4.7, 0.9, 0.4], [14.8, 1, 3.1], tint(CASE, -70), skip=("down",))
    g = -1
    # Every row stands a little higher than the one before it.
    a.box([4.9, 1, 0.5], [14.7, 1.22, 1.1], light, skip=("down",), paint={"up": keys((4, 3, 3, 12, 3, 3, g, 3, 3), light, {0: dark, 1: dark, 2: dark, 4: dark, 5: dark})})
    a.box([4.9, 1, 1.1], [14.7, 1.27, 1.65], light, skip=("down",), paint={"up": keys((6, 3, 3, 3, 3, 3, 3, 4, g, 3, 3, 3), light, {0: dark, 7: dark})})
    a.box([4.9, 1, 1.65], [14.7, 1.32, 2.2], light, skip=("down",), paint={"up": keys((5, 3, 3, 3, 3, 3, 3, 5, g, 3, 3, 3), light, {0: dark, 7: dark})})
    a.box([4.9, 1, 2.2], [14.7, 1.4, 2.75], light, skip=("down",), paint={"up": keys((4, 3, 3, 3, 3, 3, 3, 3, 3, g, 3, 3, 3), light, {0: (200, 74, 58), 8: dark})})
    a.save()
    a.model("item/dellslate_keyboard", (-1.75, 7.3, 5.9), display={**big(1.05), "gui": {"rotation": [45, 205, 0], "scale": [1.15] * 3}})


def mouse():
    a = Atlas("dellslate_mouse", 128, 8)
    seam = tint(CASE, -70)

    def top(f):
        f = f.turned()
        f.rect(0, 9, f.w, 10, seam); f.rect(f.w // 2, 0, f.w // 2 + 1, 9, seam)
        f.rect(5, 13, 8, 15, BLUE)
    a.box([1.3, 0, 1.15], [3.1, 0.55, 3.65], tint(CASE, -10))
    a.box([1.45, 0, 1], [2.95, 0.5, 3.8], tint(CASE, -10))
    a.box([1.4, 0.55, 1.2], [3, 0.9, 3.6], tint(CASE, 6), skip=("down",), paint={"up": lambda f: (f.turned().rect(0, 9, f.w, 10, seam))})
    a.box([1.5, 0.9, 1.35], [2.9, 1.1, 3.4], tint(CASE, 14), skip=("down",), paint={"up": top})
    a.box([2.1, 0.15, 3.8], [2.3, 0.35, 4.1], SHADE)
    a.save()
    a.model("item/dellslate_mouse", (5.8, 7.4, 5.6), display={**big(3.6), "gui": {"rotation": [40, 205, 0], "scale": [4] * 3}})


def laptop(name, GREY, KEY, NUB, LOGO, ENTER):
    """Drawn shut and the right way up. The bottom is open where the parts go."""
    H = 2.8
    a = Atlas(f"{name}", 256, 4)
    line = tint(GREY, -34)

    def deck(f):  # Drawn as somebody in front of it sees it. The hinge is at the top.
        f = f.turned()
        f.sunk(2, 7, f.w - 2, 27, tint(GREY, -44))                       # The keys lie in here.
        f.rect(4, 3, 24, 4, line); f.rect(4, 5, 24, 6, line)             # Speaker
        f.rect(20, 32, 36, 40, tint(GREY, -26))                          # Where the thumbs rest
        f.pixels(20, 28, ("lllbllld",), {"l": tint(GREY, 46), "b": tint(GREY, -40), "d": tint(GREY, 30)}); f.pixels(20, 30, ("dddbdddd",), {"d": tint(GREY, 20), "b": tint(GREY, -40)})

    def back(f):  # com1 on the left, seen from behind
        for x, c, w in ((6, BLUE, 8), (16, BLUE, 8), (25, (90, 92, 100), 10)): plug(f, x, 1, c, w)
        for x, c in ((40, (138, 95, 192)), (48, (20, 22, 26))): f.rect(x, 1, x + 4, 5, STEEL); f.rect(x + 1, 2, x + 3, 4, c)

    front = lambda f: (f.rect(3, 2, 14, 3, line), f.rect(3, 4, 14, 5, line))
    side = lambda f: slits(f, 6, 1, 26, 5, GREY, 2)

    def drive(f):  # The slit for discs, in the right side
        f.rect(12, 0, 34, 6, tint(GREY, 10)); f.rect(13, 2, 33, 4, BLACK); f.rect(13, 3, 33, 4, DARK); f.rect(30, 5, 33, 6, line)

    a.box([1, 1.6, 2], [15, 1.8, 12.6], GREY, paint={"up": deck})
    # Five rows of keys, the space bar in front
    rows = ((4, 3, 3, 3, 18, 3, 3, 4, 3, 3), (6, *[3] * 11, 8), (5, *[3] * 12, 6), (4, *[3] * 13, 4), (*[3] * 14, 5))
    lit = {0: {i: tint(KEY, -12) for i in (0, 1, 2, 3, 5, 6, 7, 8, 9)}, 1: {0: tint(KEY, -12), 12: tint(KEY, -12)}, 2: {0: tint(KEY, -12), 13: ENTER}, 3: {0: tint(KEY, -12)}, 4: {0: ENTER}}
    for i, row in enumerate(rows): a.box([1.75, 1.8, 6.05 + i * 0.92], [14.25, 1.88, 6.97 + i * 0.92], KEY, paint={"up": keys(row, KEY, lit[i])}, skip=("down",))
    a.box([7.85, 1.88, 7.85], [8.15, 1.95, 8.15], NUB, skip=("down",))
    a.box([1, 0, 2], [15, 1.6, 2.6], GREY, paint={"north": front})
    a.box([1, 0, 12.2], [15, 1.6, 12.6], GREY, paint={"south": back})
    a.box([1, 0, 2.6], [2, 1.6, 12.2], GREY, paint={"west": drive}, skip=("north", "south"))
    a.box([14, 0, 2.6], [15, 1.6, 12.2], GREY, paint={"east": side}, skip=("north", "south"))

    def under(p, q, color, **kw):
        """A box given for the laptop upside down."""
        a.box([16 - q[0], round(H - q[1], 3), p[2]], [16 - p[0], round(H - p[1], 3), q[2]], color, **kw)

    def traces(f):
        for y in range(2, f.h - 1, 3): f.rect(2 + y % 4, y, f.w - 2 - y * 3 % 9, y + 1, (74, 158, 96))
        for x in range(4, f.w - 2, 9): f.rect(x, 2, x + 1, f.h - 2, (74, 158, 96))

    under([2, 1.2, 6], [14, 2.8, 6.6], GREY)
    under([2, 1.2, 2.6], [8.4, 2.8, 6], GREY, paint={"down": lambda f: (f.rect(4, 3, 20, 10, (226, 224, 214)), f.rect(6, 5, 14, 6, INK), f.rect(6, 7, 18, 8, (150, 150, 146)))})
    under([8.4, 1.2, 2.6], [14, 1.4, 6], (40, 42, 47))
    under([13.95, 1.2, 2.6], [14.2, 1.4, 6], (40, 42, 47))
    under([2, 1.2, 6.6], [14, 1.3, 12.2], GREEN, paint={"down": traces})
    groove = lambda f: f.rect(1, 1, 2, f.h - 1, (30, 30, 34)) if f.w > 2 else None
    for z in (7.3, 9.7):
        under([2.3, 1.3, z - 0.1], [2.8, 2, z + 1.7], CREAM, paint={"down": groove})
        for d in (-0.1, 1.5): under([2.8, 1.3, z + d], [4, 1.5, z + d + 0.1], STEEL)
    under([7.2, 1.3, 8], [9, 1.6, 9.8], (92, 86, 98), paint={"down": lambda f: (f.rect(1, 1, f.w - 1, f.h - 1, GOLD), f.rect(2, 3, f.w - 2, 4, tint(GOLD, -90)))})
    for z in (10.4, 11.3): under([7.2, 1.3, z], [8.6, 1.45, z + 0.7], CHIP, paint={"down": lambda f: f.dot(1, 1, (110, 112, 120))})
    under([9.4, 1.3, 7.2], [9.9, 1.9, 11.4], CHIP)
    for x, z in ((2, 3), (7.4, 3)): under([x + 0.2, 2.8, z - 0.2], [x + 1, 2.9, z + 0.6], CHIP)
    a.save_texture()
    a.model(f"block/{name}_base")

    s = Atlas(f"{name}_screen", 256, 4)

    def cover(f):  # Read from behind when it is open, so it is not turned.
        f.rect(2, 5, f.w - 2, 6, line); f.rect(2, 6, f.w - 2, 7, tint(GREY, 14))
        for x in (6, f.w - 7): f.rect(x, 8, x + 1, f.h - 2, tint(GREY, -14))
        f.raised(20, 18, 36, 24, LOGO); f.rect(22, 20, 34, 21, tint(LOGO, -70)); f.rect(22, 22, 30, 23, tint(LOGO, -40))

    s.box([1, 2, 2], [15, 2.7, 12.4], GREY, paint={"up": cover})
    s.box([1.3, 2.7, 2.3], [14.7, 2.8, 12.1], tint(GREY, 6), paint={"up": cover}, skip=("down",))
    s.box([2.2, 1.99, 3.2], [13.8, 2, 10.6], (30, 34, 38), skip=("up", "north", "south", "east", "west"), paint={"down": lambda f: [f.dot(x, y, (39, 44, 49)) for x in range(f.w) for y in range(f.h) if x - y in (8, 9, 10, 14)]})
    s.box([1, 1.8, 2], [15, 2, 3.2], GREY, skip=("up",))
    s.box([1, 1.8, 10.6], [15, 2, 12.4], GREY, skip=("up",), paint={"down": lambda f: (f.rect(22, 2, 34, 3, LOGO), f.rect(24, 4, 32, 5, line))})
    s.box([1, 1.8, 3.2], [2.2, 2, 10.6], GREY, skip=("up", "north", "south"))
    s.box([13.8, 1.8, 3.2], [15, 2, 10.6], GREY, skip=("up", "north", "south"))
    for x in (2.6, 11.4): s.box([x, 1.7, 12.15], [x + 2, 2.3, 12.65], tint(GREY, -30))      # Hinges
    s.box([7.4, 1.95, 1.9], [8.6, 2.35, 2], tint(GREY, 40), skip=("south",))                 # The catch
    s.save_texture()
    s.model(f"block/{name}_screen")

    c = Atlas(f"{name}_cover", 128, 4)

    def ribs(f):
        slits(f, 6, 8, f.w - 6, f.h - 3, GREY)
        f.rect(f.w // 2 - 5, 2, f.w // 2 + 5, 4, tint(GREY, 24))

    c.box([2.02, 2.5, 6.62], [13.98, 2.8, 12.18], tint(GREY, 8), paint={"up": ribs, "down": lambda f: f.rect(1, 1, f.w - 1, f.h - 1, (150, 154, 160))})
    c.save_texture()
    c.model(f"block/{name}_cover")

    live_item(name, f"atrf:block/{name}", {"rotation": [25, 35, 0], "translation": [0, 0.5, 0], "scale": [0.72] * 3})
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
    legs = lambda f: [f.dot(i, j, SILVER) for i in range(f.w) for j in range(f.h) if (i in (0, f.w - 1)) != (j in (0, f.h - 1)) and (i + j) % 2]

    top = lambda f: f.dot(1, 1, (110, 112, 120))
    if side == "east":
        box([x, y - 0.12, z - 0.12], [x + 0.03, y + h + 0.12, z + w + 0.12], tint(color, 14), paint={"east": legs}, skip=("west",))
        box([x + 0.03, y, z], [x + high, y + h, z + w], color, paint={"east": top}, skip=("west",))
    elif side == "up":
        box([x - 0.12, y, z - 0.12], [x + w + 0.12, y + 0.03, z + h + 0.12], tint(color, 14), paint={"up": legs}, skip=("down",))
        box([x, y + 0.03, z], [x + w, y + high, z + h], color, paint={"up": top}, skip=("down",))


def can(box, x, y, z, r, tall, color=(44, 74, 150)):
    """A capacitor that stands on a flat board."""
    lid = lambda f: (f.rect(0, 0, f.w, f.h, SILVER), f.rect(f.w // 2, 0, f.w, f.h, tint(SILVER, -20)))
    box([x - r, y, z - r * 0.6], [x + r, y + tall, z + r * 0.6], color, paint={"up": lid}, skip=("down",))
    box([x - r * 0.6, y, z - r], [x + r * 0.6, y + tall, z + r], color, paint={"up": lid}, skip=("down",))


def sticker(color, words, small="", ink=None):
    """The label on a disk or a power supply: a band with a name, and small print."""
    ink = ink or (WHITE if sum(color) < 420 else INK)

    def paint(f):
        f = f.turned()
        f.rect(4, 2, f.w - 4, f.h - 4, (236, 234, 226))
        f.rect(4, 2, f.w - 4, 16, color)
        f.middle(4, words, ink)
        for i, y in enumerate(range(18, f.h - 10, 4)): f.rect(6, y, f.w - 6 - i % 2 * 6, y + 2, (176, 176, 172))
        f.small(lambda g: [g.rect(x, g.h - 5, x + 1, g.h - 2, INK) for x in range(3, g.w - 3) if x * 5 % 7 < 4])
    return paint


def rotor(f, cx, cy, r, frame, blades, hub):
    """A fan: four blades that lean, in a dark hole."""
    import math

    def draw(g):
        n = max(3, round(r))
        x0, y0 = round(cx / 2 - n / 2), round(cy / 2 - n / 2)
        for y in range(n):
            for x in range(n):
                dx, dy = x + 0.5 - n / 2, y + 0.5 - n / 2
                d = (dx * dx + dy * dy) ** 0.5
                if d > n / 2 + 0.1: continue
                turn = (math.atan2(dy, dx) / math.pi * 2 + d / n * 0.9) % 1
                g.dot(x0 + x, y0 + y, hub if d < max(0.8, n * 0.16) else tint(blades, 12) if turn < 0.28 else blades if turn < 0.58 else (24, 24, 29))
    f.small(draw)


def parts():
    # -------------------------------------------------------------- processors
    def cpu(color, words, sink=None, fins=0, pins=0, fan=None, lid=GOLD):
        """Ceramic with pins below. On top a metal lid, or a heat sink of fins or of pins, some with a fan on it."""
        def draw(box):
            legs = lambda f: [f.dot(x, y, (0, 0, 0) if x % 2 else GOLD) for x in range(f.w) for y in range(f.h)]
            under = lambda f: [f.dot(x, y, GOLD) for x in range(2, f.w - 1, 2) for y in range(2, f.h - 1, 2) if not (7 < x < f.w - 8 and 7 < y < f.h - 8)]
            box([0.25, 0, 0.25], [2.95, 0.13, 2.95], tint(GOLD, -40), paint={k: legs for k in ("north", "south", "east", "west")}, skip=("up", "down"))

            def ceramic(f):
                for i in range(4): f.rect(0, i, 4 - i, i + 1, GOLD)  # Shows which way around it goes.
            box([0, 0.13, 0], [3.2, 0.5, 3.2], color, paint={"down": under, "up": ceramic})
            if not sink:
                def top(f):
                    f = f.turned()
                    f.pixels(4, 4, ("k.kkk", "k.k.k", "k.kkk", ".....", "ddddd"), {"k": tint(lid, -120), "d": tint(lid, -60)})
                box([0.5, 0.5, 0.5], [2.7, 0.62, 2.7], lid, skip=("down",), paint={"up": top})
                return
            high = 1.18 if fan else 1.6
            box([0.12, 0.5, 0.12], [3.08, 0.68, 3.08], sink, skip=("down",))
            if fins:
                step = 2.96 / fins
                for i in range(fins): box([0.12, 0.68, 0.12 + i * step], [3.08, high, 0.12 + i * step + min(0.22, step * 0.55)], tint(sink, 10 if i % 2 else 0), skip=("down",))
            if pins:
                step = 2.96 / pins
                for i in range(pins):
                    for k in range(pins): box([0.12 + i * step, 0.68, 0.12 + k * step], [0.12 + (i + 0.6) * step, high, 0.12 + (k + 0.6) * step], sink, skip=("down",))
            if fan:
                box([0.2, high, 0.2], [3, 1.6, 3], (44, 45, 51), paint={"up": lambda f: (rotor(f, f.w / 2, f.h / 2, f.w / 2 - 1.2, (74, 76, 84), (92, 95, 104), fan),
                    [f.dot(x, y, METAL) for x in (1, f.w - 2) for y in (1, f.h - 2)])})
            else:  # The clip that holds it down
                box([-0.04, 0.3, 1.46], [3.24, 0.36, 1.74], SILVER)
                for x in (-0.04, 3.14): box([x, 0.36, 1.46], [x + 0.1, high - 0.1, 1.74], SILVER, skip=("down",))
                box([0.06, high - 0.14, 1.46], [3.14, high - 0.04, 1.74], SILVER)
        return draw

    silver, dark = (178, 182, 190), (62, 64, 74)
    for name, draw in {"inblock_i486dx_33": cpu((104, 96, 112), "486"), "inblock_i486dx2_66": cpu((104, 96, 112), "", (66, 124, 206), fins=4),
                       "ocs_shard_dx4_100": cpu((59, 42, 84), "", (112, 76, 168), pins=3),
                       "inblock_pentablock_75": cpu((160, 142, 102), "", silver, fins=4), "inblock_pentablock_133": cpu((160, 142, 102), "", (66, 124, 206), fins=4, fan=(66, 124, 206)),
                       "ocs_obelisk_100": cpu((38, 28, 60), "", dark, pins=4), "inblock_pentablock_pro_200": cpu((196, 170, 96), "", (214, 178, 84), fins=5, fan=GOLD),
                       "inblock_i486sx_25": cpu((120, 114, 124), "", lid=(170, 172, 178)), "inblock_i486dx4_100": cpu((104, 96, 112), "", (48, 98, 184), fins=5),
                       "ocs_shard_5x_133": cpu((59, 42, 84), "", (150, 84, 230), pins=3, fan=(190, 140, 255)), "inblock_pentablock_100": cpu((160, 142, 102), "", (196, 178, 120), fins=4),
                       "cyrock_6b86_166": cpu((146, 110, 92), "", (196, 92, 54), pins=4), "inblock_pentablock_mmx_233": cpu((36, 60, 52), "", (200, 204, 212), fins=5, fan=(226, 178, 48)),
                       "ocs_obelisk_k6_300": cpu((38, 28, 60), "", (150, 84, 230), fins=5, fan=(230, 120, 60)), "inblock_pentablock_zeon_400": cpu((28, 34, 44), "", GOLD, fins=6, fan=(90, 170, 240)),
                       "ocs_obelisk_mp_266": cpu((24, 20, 36), "", dark, fins=5, fan=(150, 84, 230))}.items():
        part(name, (3.2, 1.6, 3.2), 3.6, draw)

    # -------------------------------------------------------------- memory
    fingers = lambda f: [f.rect(x, 0, x + 1, f.h, tint(GOLD, -74)) for x in range(2, f.w, 3)]

    def ram(color, chips, tag, words, spread=None):
        def draw(box):
            box([0, 0.24, 0.17], [3.8, 0.75, 0.33], color)
            box([0.13, 0.75, 0.17], [3.67, 1, 0.33], color, skip=("up", "down"))  # Notches for the clips
            box([0, 1, 0.17], [3.8, 1.8, 0.33], color)
            for x0, x1 in ((0.15, 1.7), (1.85, 3.65)): box([x0, 0, 0.18], [x1, 0.24, 0.32], GOLD, paint={"north": fingers, "south": fingers})
            step = 3.5 / chips
            for i in range(chips):
                x = 0.15 + i * step + step * 0.1
                for z0, z1, side in ((0.04, 0.17, "north"), (0.33, 0.46, "south")):
                    def face(f):
                        for y in range(1, f.h - 1, 2): f.dot(0, y, METAL); f.dot(f.w - 1, y, METAL)
                        f.dot(2, 1, (110, 112, 120))
                    box([x, 0.72, z0], [x + step * 0.8, 1.6, z1], CHIP, paint={side: face}, skip=("south" if side == "north" else "north",))
            if tag:
                def paper(f): f.rect(0, 0, f.w, 2, tag); f.pixels(2, 4, ("kk.k",), {"k": INK})
                box([1.1, 0.8, 0], [2.7, 1.65, 0.04], WHITE, paint={"north": paper}, skip=("south",))
                box([1.1, 0.8, 0.46], [2.7, 1.65, 0.5], WHITE, paint={"south": paper}, skip=("north",))
        return draw

    red, blue = (182, 50, 40), (48, 98, 184)
    part("kingstone_16", (3.8, 1.8, 0.5), 3.4, ram(red, 4, (212, 60, 48), "16"))
    part("kingstone_32", (3.8, 1.8, 0.5), 3.4, ram(red, 6, (212, 60, 48), "32"))
    part("minecron_64", (3.8, 1.8, 0.5), 3.4, ram(blue, 8, (60, 130, 220), "64"))
    part("kingstone_ecc_128", (3.8, 1.8, 0.5), 3.4, ram((128, 28, 62), 9, GOLD, "128"))

    part("kingstone_64", (3.8, 1.8, 0.5), 3.4, ram(red, 8, (212, 60, 48), "64"))
    part("corsalt_128", (3.8, 1.8, 0.5), 3.4, ram((40, 44, 52), 8, (242, 211, 74), "128"))
    part("minecron_ecc_256", (3.8, 1.8, 0.5), 3.4, ram((30, 62, 120), 9, GOLD, "256"))

    def slim(color, chips):
        def draw(box):
            box([0, 0.1, 0], [3.6, 0.22, 1.36], color)
            box([0.1, 0.11, 1.36], [1.2, 0.21, 1.6], GOLD, paint={"up": fingers, "down": fingers})
            box([1.35, 0.11, 1.36], [3.5, 0.21, 1.6], GOLD, paint={"up": fingers, "down": fingers})
            step = 3.4 / chips
            for i in range(chips): chip(box, "up", 0.2 + i * step, 0.22, 0.32, step * 0.72, 0.78, high=0.18)
        return draw

    part("kingstone_slim_16", (3.6, 0.4, 1.6), 3.6, slim(red, 3))
    part("minecron_slim_32", (3.6, 0.4, 1.6), 3.6, slim(blue, 4))
    part("minecron_slim_64", (3.6, 0.4, 1.6), 3.6, slim((30, 62, 120), 5))

    # -------------------------------------------------------------- hard disks
    def disk(color, words, small, wide=3.4, tall=1.4):
        def draw(box):
            mid = (wide - 3.4) / 2
            sides = lambda f: [f.disk(x, f.h / 2, 1.1, (84, 88, 94)) for x in (5.5, f.w - 5.5)]
            box([0.12, 0, 0.25], [wide - 0.12, 0.22, 4.15], (38, 104, 62))
            box([0, 0.22, 0], [wide, tall - 0.16, 4.4], (142, 146, 154), paint={"east": sides, "west": sides})

            def cover(f):
                sticker(color, words, small)(f)
                for x in (1, f.w - 2):
                    for y in (1, f.h // 2, f.h - 2): f.dot(x, y, (92, 96, 102))
            box([0.1, tall - 0.16, 0.1], [wide - 0.1, tall - 0.04, 4.3], (188, 192, 199), paint={"up": cover}, skip=("down",))
            pins = lambda f: [f.dot(x, y, GOLD) for x in range(1, f.w - 1, 2) for y in range(1, f.h - 1, 2)]
            box([0.4 + mid, 0.05, 4.4], [2.1 + mid, 0.45, 4.52], CHIP, paint={"south": pins}, skip=("north",))
            box([2.3 + mid, 0.05, 4.4], [3 + mid, 0.45, 4.52], WHITE, paint={"south": pins}, skip=("north",))
        return draw

    sand, sky, amber, navy = (110, 118, 112), (74, 150, 208), (214, 150, 60), (52, 88, 178)
    for name, color, words, small in (("seagravel_rock_40", sand, "40", "SG"), ("western_diggital_cavern_80", sky, "80", "WD"), ("seagravel_boulder_170", amber, "170", "SG"), ("western_diggital_quarry_500", navy, "500", "WD")):
        part(name, (3.4, 1.4, 4.4), 3, disk(color, words, small))
    flame, violet = (226, 122, 40), (108, 72, 168)
    for name, color, words, small in (("maxtorch_lantern_250", flame, "250", "MX"), ("maxtorch_beacon_800", (206, 74, 40), "800", "MX"), ("quantumine_bigboot_340", violet, "340", "QM")): part(name, (3.4, 1.4, 4.4), 3, disk(color, words, small))
    part("maxtorch_candle_200", (3.2, 0.9, 4.4), 3, disk(flame, "200", "MX", 3.2, 0.9))
    part("seagravel_pebble_40", (3.2, 0.9, 4.4), 3, disk(sand, "40", "SG", 3.2, 0.9))
    part("western_diggital_burrow_120", (3.2, 0.9, 4.4), 3, disk(sky, "120", "WD", 3.2, 0.9))

    # -------------------------------------------------------------- cards
    def card(color, chips, sockets, sink=None, extra=None):
        """Chips are places along the card, height, width and height. Sockets are what sticks out of the back."""
        def draw(box):
            def board(f):
                line = tint(color, 26)
                for y in range(3, f.h - 2, 4): f.rect(2 + y % 5, y, f.w - 4 - y * 3 % 7, y + 1, line)
                for x in range(5, f.w - 3, 9): f.rect(x, 4, x + 1, f.h - 3, line)
                f.rect(1, 1, 2, 2, GOLD); f.rect(-2, 1, f.w - 1, 2, GOLD)
            box([0.1, 0.3, 0], [0.24, 2.3, 3.6], color, paint={"east": board, "west": board})
            box([0.1, 0.6, 3.6], [0.24, 2.3, 4.2], color)
            for z0, z1 in ((0.4, 1.1), (1.25, 3)): box([0.11, 0, z0], [0.23, 0.3, z1], GOLD, paint={"east": fingers, "west": fingers})
            for z, y, w, h in chips: chip(box, "east", 0.24, y, z, w, h)
            if sink:
                z, y, s, metal, hub = sink
                box([0.38, y, z], [0.44, y + s, z + s], metal, skip=("west",))
                if hub: box([0.44, y, z], [0.6, y + s, z + s], (44, 45, 51), paint={"east": lambda f: rotor(f, f.w / 2, f.h / 2, f.w / 2 - 0.6, (74, 76, 84), (98, 100, 110), hub)}, skip=("west",))
                else:
                    for i in range(5): box([0.44, y, z + i * s / 5], [0.6, y + s, z + i * s / 5 + s / 10], metal, skip=("west",))
            if extra: extra(box)
            box([0, 0.2, 4.2], [0.4, 2.5, 4.28], SILVER, paint={"south": lambda f: f.rect(1, 1, 2, 2, (90, 94, 100))})
            box([0.05, 2.42, 4.0], [0.4, 2.5, 4.2], SILVER)
            for y0, y1, z, inner, shell in sockets:
                hole = lambda f: f.rect(1, 1, f.w - 1, f.h - 1, inner)
                box([0.02, y0, 4.28], [0.38, y1, z], shell, paint={"south": hole}, skip=("north",))
        return draw

    def caps(*places):
        def draw(box):
            for z, y in places:
                box([0.24, y, z], [0.5, y + 0.22, z + 0.22], (44, 74, 150), paint={"east": lambda f: f.rect(0, 0, f.w, f.h, SILVER)}, skip=("west",))
        return draw

    crystal = lambda z, y: lambda box: box([0.24, y, z], [0.36, y + 0.2, z + 0.5], SILVER, skip=("west",))
    both = lambda *draws: lambda box: [d(box) for d in draws]
    vga = lambda inner: [(1.6, 2.3, 5.1, inner, METAL)]
    slab = (0.4, 2.5, 4.5)
    memory = lambda z, rows=(1.5, 0.65): [(z + i * 0.62, y, 0.42, 0.55) for i in range(2) for y in rows]
    part("ocs_flint_mga", slab, 3, card((150, 118, 60), [(0.5, 1.4, 0.6, 0.6), (1.5, 1.4, 0.6, 0.6), (2.5, 1.4, 0.6, 0.6), (0.7, 0.55, 0.9, 0.5)], vga((66, 68, 76)), extra=both(crystal(2.3, 0.8), caps((3.2, 0.9)))))
    part("ocs_basalt_vga", slab, 3, card((82, 56, 130), [(0.5, 0.7, 1.2, 1.2), *memory(2.3)], vga(BLUE), extra=both(crystal(0.6, 2.02), caps((1.9, 1.7), (1.9, 0.6)))))
    part("mvidibloc_prism_2m", slab, 3, card((40, 124, 62), [(0.45, 0.65, 1.3, 1.3), *memory(2.3)], vga(BLUE), sink=(0.6, 0.8, 1, (176, 180, 188), None), extra=caps((1.95, 1.8), (1.95, 0.6))))
    part("ocs_obsidian_3d", slab, 3, card((40, 32, 58), [(0.45, 0.65, 1.4, 1.4), *memory(2.4)], vga(BLUE), sink=(0.5, 0.7, 1.3, (120, 74, 190), None), extra=caps((2.05, 1.8), (2.05, 0.6))))
    part("mvidibloc_rivet", slab, 3, card((30, 100, 54), [(0.4, 0.5, 1.6, 1.6), *memory(2.5)], vga(BLUE), sink=(0.35, 0.5, 1.6, (150, 220, 60), (150, 220, 60)), extra=caps((2.15, 1.95), (2.15, 1.6), (2.15, 0.5))))

    part("ocs_gravel_1m", slab, 3, card((96, 74, 140), [(0.5, 0.8, 1, 1), *memory(2.3, (0.65,))], vga(BLUE), extra=both(crystal(2.4, 1.8), caps((1.8, 1.7), (1.8, 0.6), (3.2, 1.8)))))
    part("tridentite_9000", slab, 3, card((34, 120, 128), [(0.45, 0.7, 1.3, 1), *memory(2.3)], vga(BLUE), extra=both(crystal(0.6, 1.95), caps((1.95, 0.6)))))
    part("matrocks_millstone", slab, 3, card((36, 62, 128), [(0.4, 0.6, 1.5, 1.5), *memory(2.4)], vga(BLUE), sink=(0.6, 0.8, 1.1, (206, 210, 218), None), extra=both(crystal(3.6, 1), caps((2.05, 1.9), (2.05, 1.55), (2.05, 0.5)))))
    part("blaze_voodrock", slab, 3, card((38, 32, 34), [(0.4, 0.6, 0.8, 0.8), (0.4, 1.5, 0.8, 0.6), *memory(1.5), (2.9, 0.65, 0.8, 0.8)], [(1.6, 2.3, 5.1, BLUE, METAL), (0.6, 1.3, 5.1, BLUE, METAL)],
                                          sink=(2.8, 1.5, 0.75, (236, 130, 30), None), extra=caps((2.7, 0.5), (3.7, 1.8))))
    part("mvidibloc_tnt", slab, 3, card((24, 78, 44), [(0.4, 0.5, 1.7, 1.7), *memory(2.6)], vga(BLUE), sink=(0.35, 0.45, 1.75, (190, 196, 204), (110, 200, 50)), extra=caps((2.25, 2), (2.25, 1.65), (2.25, 0.5), (2.25, 0.85), (3.8, 0.5))))

    lan = [(1.55, 2.3, 4.9, INK, SILVER)]
    phones = [(1.7, 2.3, 4.8, INK, CREAM), (0.9, 1.5, 4.8, INK, CREAM)]
    teal, copper = (48, 112, 122), (150, 100, 62)
    lamps = lambda box: [box([0.05, y, 4.28], [0.3, y + 0.16, 4.33], c, skip=("north",)) for y, c in ((1.2, (120, 220, 100)), (0.9, (250, 180, 60)))]
    part("cobble_etherstone", slab, 3, card(teal, [(0.6, 0.8, 1, 1), (2.1, 1.5, 0.5, 0.5), (2, 0.6, 0.9, 0.5)], lan, extra=both(crystal(2.8, 1.7), lamps)))
    part("golem_ironlink", slab, 3, card(copper, [(0.5, 0.6, 1.3, 1.3), (2.3, 1.5, 0.45, 0.55), (3, 1.5, 0.45, 0.55), (2.3, 0.65, 0.8, 0.5)], lan, sink=(0.65, 0.75, 1, (196, 200, 206), None), extra=both(crystal(3.4, 0.9), lamps)))

    part("realtuff_8029", slab, 3, card((60, 116, 84), [(0.9, 0.8, 0.9, 0.9)], lan, extra=both(crystal(2.3, 1.7), lamps)))
    part("cobble_etherstone_xl", slab, 3, card(teal, [(0.5, 0.6, 1.3, 1.3), (2.2, 0.65, 0.8, 0.6), (3.2, 0.65, 0.5, 0.6)], lan, sink=(0.65, 0.75, 1, (110, 184, 192), None), extra=both(crystal(2.3, 1.7), caps((3.4, 1.7)), lamps)))

    def speaker(color):
        """The little speaker that sings while it dials."""
        return lambda box: box([0.24, 0.65, 2.7], [0.52, 1.5, 3.55], color, paint={"east": lambda f: (f.disk(f.w / 2, f.h / 2, 2.6, tint(color, 40)), f.disk(f.w / 2, f.h / 2, 1.2, (20, 20, 24)))}, skip=("west",))
    part("cobble_dialstone", slab, 3, card(teal, [(0.5, 0.7, 0.9, 1.1), (1.7, 0.7, 0.7, 0.7)], phones, extra=both(speaker(CHIP), caps((1.7, 1.75), (2.1, 1.75)), crystal(2.7, 1.85))))
    part("golem_courier", slab, 3, card(copper, [(0.45, 0.6, 1.2, 1.2), (2, 0.65, 0.5, 0.7), (1.95, 1.65, 0.9, 0.4)], phones, extra=both(speaker((150, 44, 36)), caps((3.1, 1.8), (3.4, 1.8)))))
    part("cobble_dialstone_2400", slab, 3, card(teal, [(0.5, 0.6, 0.6, 1), (1.3, 0.6, 0.6, 1), (2.1, 0.6, 0.5, 1)], phones, extra=both(speaker(CHIP), crystal(0.6, 1.8), caps((1.7, 1.8), (2.1, 1.8), (2.5, 1.8)))))
    part("golem_courier_56k", slab, 3, card(copper, [(0.45, 0.6, 1.3, 1.3), (2, 0.65, 0.5, 0.7)], phones, sink=(0.6, 0.75, 1, (196, 200, 206), None), extra=both(speaker((60, 110, 170)), caps((2, 1.8), (2.4, 1.8), (3.1, 1.8), (3.4, 1.8)))))
    jacks = [(2.0, 2.28, 4.5, INK, (232, 120, 168)), (1.65, 1.93, 4.5, INK, (110, 200, 110)), (1.3, 1.58, 4.5, INK, (90, 150, 220)), (0.45, 1.15, 4.55, INK, GOLD)]
    notes = lambda box: box([0.24, 1.75, 0.45], [0.26, 2.15, 1.7], (58, 130, 62), paint={"east": lambda f: f.art(0, 0, ("..www", "..w.w", ".ww.w"), {"w": WHITE})}, skip=("west",))
    part("creeptive_noteblaster", slab, 3, card((58, 134, 64), [(0.45, 0.55, 1.1, 1.1), (1.9, 1.5, 0.6, 0.6), (1.9, 0.6, 0.6, 0.6)], jacks, extra=both(caps((2.8, 2), (3.15, 2), (3.5, 2), (2.8, 0.7), (3.15, 0.7)), notes)))

    part("adlith_music", slab, 3, card((70, 72, 150), [(0.6, 0.9, 0.5, 0.9), (1.5, 0.9, 0.7, 0.6)], [(1.5, 1.85, 4.6, INK, (206, 208, 214))], extra=both(caps((2.6, 0.7), (3, 0.7), (3.4, 0.7), (2.6, 1.6)), notes, crystal(1.4, 0.5))))
    part("creeptive_noteblaster_32", slab, 3, card((40, 104, 52), [(0.4, 0.5, 1, 1), (1.55, 0.5, 0.8, 0.8), (1.9, 1.5, 0.5, 0.6), (2.5, 0.5, 0.5, 0.8), (2.6, 1.5, 0.5, 0.6)], jacks, sink=(0.5, 0.6, 0.8, GOLD, None), extra=both(caps((3.2, 2), (3.5, 2), (3.2, 0.7), (3.5, 0.7)), notes)))

    purple = (112, 52, 116)
    part("quartztronics_skylink", slab, 3, card(purple, [(0.5, 0.6, 1.1, 1.1), (1.95, 0.65, 0.6, 0.6)], [(1.75, 2.15, 4.6, INK, (216, 96, 70)), (1.15, 1.55, 4.6, INK, (216, 96, 70))],
                                                extra=both(crystal(2.9, 0.8), lambda box: box([0.24, 1.55, 1.8], [0.62, 2.1, 3.1], (190, 194, 200), paint={"east": lambda f: f.slots(1, 1, f.w - 1, f.h - 1, (150, 154, 160), 2)}, skip=("west",)))))

    part("hopperauge_wintv", slab, 3, card((40, 96, 108), [(0.4, 0.6, 0.9, 0.9), (1.5, 0.55, 0.6, 0.6)], [(1.7, 2.1, 4.7, (190, 194, 200), GOLD), (0.9, 1.3, 4.6, INK, (232, 200, 50))],
                                          extra=both(caps((0.5, 2), (0.85, 2)), lambda box: box([0.24, 1.3, 2.2], [0.78, 2.2, 3.5], (190, 194, 200), paint={"east": lambda f: f.rect(2, 2, f.w - 2, f.h - 2, (226, 228, 230))}, skip=("west",)))))

    # -------------------------------------------------------------- power supplies
    def supply(body, color, words):
        def draw(box):
            def behind(f):
                rotor(f, 12.5, f.h / 2, 9.5, (196, 200, 206), (84, 88, 96), METAL)
                f.ring(12.5, f.h / 2, 6, (150, 154, 160))
                for x in (2, 22):
                    for y in (1, f.h - 3): f.rect(x, y, x + 2, y + 2, (90, 94, 100))
                f.rect(-7, 3, f.w - 2, 11, INK); f.rect(-5, 5, f.w - 4, 9, (12, 12, 14))
                f.rect(-6, 14, f.w - 3, 19, (196, 44, 36)); f.rect(-6, 14, f.w - 3, 16, (232, 84, 70))
            vents = lambda f: f.slots(5, 5, f.w - 5, f.h - 5, tint(body, -70), 3)
            box([0, 0, 0], [3.9, 2.9, 4.4], body, paint={"up": sticker(color, words, "AC"), "south": behind, "west": vents, "north": lambda f: rotor(f, f.w / 2, f.h / 2, 9.5, (196, 200, 206), (84, 88, 96), METAL)})
            for i, c in enumerate(((236, 180, 50), (196, 50, 40), (30, 30, 34), (236, 180, 50))): box([0.5 + i * 0.24, 0.5, -0.35], [0.7 + i * 0.24, 0.72, 0], c, skip=("south",))
        return draw

    for name, body, color, words in (("dellslate_145w", (168, 171, 177), (74, 84, 100), "145"), ("blockway_200w", (222, 220, 212), (40, 40, 44), "200"), ("redsonic_150w", (140, 34, 32), (226, 70, 44), "150"),
                                     ("enerminer_250w", (58, 60, 67), (226, 172, 48), "250"), ("pickaxe_350w", (152, 158, 168), (36, 108, 180), "350"), ("sunflower_380w", (100, 90, 142), (240, 186, 40), "380"),
                                     ("chestec_235w", (150, 118, 76), (108, 72, 32), "235"), ("redsonic_300w", (160, 36, 32), (250, 130, 50), "300"), ("corsalt_400w", (34, 37, 44), (242, 211, 74), "400")):
        part(name, (3.9, 2.9, 4.4), 2.6, supply(body, color, words))

    # -------------------------------------------------------------- batteries of laptops
    def battery(body, color, words):
        def draw(box):
            def top(f):
                f = f.turned()
                f.rect(3, 3, f.w - 3, f.h - 8, color); f.rect(3, f.h - 9, f.w - 3, f.h - 8, tint(color, -40))
                f.text(6, 6, words, WHITE)
                if len(words) < 4: f.pixels(f.w - 16, 6, ("wwwww.", "wccwww", "wwwww."), {"w": WHITE, "c": (110, 210, 90)})
                for x in range(6, f.w - 6, 2): f.dot(x, f.h - 5, tint(body, 30)); f.dot(x, f.h - 3, tint(body, 30))  # To push it with a thumb
            box([0, 0, 0], [5.8, 1.28, 3.4], body)
            box([0.1, 1.28, 0.1], [5.7, 1.4, 3.3], tint(body, 8), paint={"up": top}, skip=("down",))
            for i in range(5): box([1.4 + i * 0.6, 0.3, 3.4], [1.7 + i * 0.6, 0.85, 3.44], GOLD, skip=("north",))
        return draw

    part("toshibamboo_pa24", (5.8, 1.4, 3.4), 2.4, battery((58, 60, 67), (188, 58, 46), "PA24"))
    part("toshibamboo_pa30", (5.8, 1.4, 3.4), 2.4, battery((44, 46, 52), (214, 120, 40), "PA30"))
    part("compick_cell_60", (5.8, 1.4, 3.4), 2.4, battery((34, 42, 50), (38, 136, 130), "60"))


def port():
    for name, lamp in (("serial_port", (36, 64, 26)), ("serial_port_on", (157, 255, 90))):
        a = Atlas(name, 128, 4)
        body = (74, 78, 84)

        def top(f):
            for x, y in ((2, 2), (f.w - 5, 2), (2, f.h - 5), (f.w - 5, f.h - 5)): f.rect(x, y, x + 3, y + 3, STEEL); f.rect(x, y + 1, x + 3, y + 2, tint(STEEL, -70))
            f.rect(8, 4, f.w - 8, 5, tint(body, 26))

        a.box([4, 0, 4], [12, 1.7, 12], body)
        a.box([4.3, 1.7, 4.3], [11.7, 2, 11.7], tint(body, 10), paint={"up": top}, skip=("down",))

        def pins(f):
            f.rect(2, 2, f.w - 2, f.h - 2, BLUE)
            f.pixels(4, 2, ("w.w.w.", "......", ".w.w.w"), {"w": (226, 230, 236)})

        a.box([5.5, 2, 6.5], [10.5, 3, 9.5], STEEL, paint={"up": pins}, skip=("down",))
        for x in (4.9, 10.6): a.box([x, 2, 7.75], [x + 0.5, 2.6, 8.25], tint(STEEL, 14), skip=("down",))
        a.box([7.5, 2, 10.4], [8.5, 2.4, 11.4], lamp, skip=("down",), glow=name.endswith("on"))
        a.save()
    turn = {"up": {}, "down": {"x": 180}, "north": {"x": 90}, "south": {"x": 90, "y": 180},
            "east": {"x": 90, "y": 90}, "west": {"x": 90, "y": 270}}
    write(ASSETS / "blockstates/serial_port.json", {"variants": {
        f"facing={f},power={p}": {"model": "atrf:block/serial_port" + ("_on" if p else ""), **t}
        for f, t in turn.items() for p in range(16)}})
    write(ASSETS / "models/item/serial_port.json", {
        "parent": "atrf:block/serial_port",
        "display": {"gui": {"rotation": [30, 225, 0], "translation": [0, 5, 0], "scale": [1.1] * 3}}})


def hub():
    a = Atlas("cobble_hub", 256, 4)
    body = (92, 98, 104)

    def front(f):
        f.rect(1, f.h - 3, f.w - 1, f.h - 1, (56, 108, 116))
        f.rect(16, 2, 40, 7, (34, 36, 40))
        for i in range(8): f.dot(17 + i * 3, 3, (90, 150, 80)); f.dot(17 + i * 3, 5, (150, 110, 50))

    def behind(f):
        f.rect(4, 2, f.w - 4, 9, (34, 36, 40))

    a.box([1, 0.2, 5], [15, 2.8, 12], body, paint={"north": front, "south": behind, "east": lambda f: slits(f, 5, 3, f.w - 5, 9, body), "west": lambda f: slits(f, 5, 3, f.w - 5, 9, body)})
    a.box([1.2, 2.8, 5.2], [14.8, 3, 11.8], tint(body, 8), paint={"up": lambda f: f.sunk(4, 4, f.w - 4, f.h - 4, tint(body, 2))}, skip=("down",))
    for i in range(8): a.box([2.35 + i * 1.5, 0.9, 12.0], [3.15 + i * 1.5, 1.9, 12.3], (196, 200, 206), paint={"south": lambda f: f.rect(1, 1, f.w - 1, f.h, (22, 24, 28))}, skip=("north",))
    a.box([12.2, 1.2, 4.9], [13.6, 1.9, 5], CREAM, skip=("south",))
    for x in (2, 13):
        for z in (6, 10): a.box([x, 0, z], [x + 1, 0.2, z + 1], CHIP)
    a.save()
    write(ASSETS / "blockstates/cobble_hub.json", {"variants": {f"facing={f}": {"model": "atrf:block/cobble_hub", **({"y": y} if y else {})} for f, y in FACINGS}})
    write(ASSETS / "models/item/cobble_hub.json", {"parent": "atrf:block/cobble_hub", "display": {
        "gui": {"rotation": [30, 225, 0], "translation": [0, 3, 0], "scale": [0.75] * 3}}})


def jack():
    a = Atlas("phone_jack", 64, 4)

    def plate(f):
        for x in (1, f.w - 4): f.rect(x, f.h // 2 - 1, x + 3, f.h // 2 + 2, STEEL); f.rect(x, f.h // 2, x + 3, f.h // 2 + 1, tint(STEEL, -70))

    a.box([5.5, 0, 5.5], [10.5, 0.6, 10.5], CREAM)
    a.box([5.7, 0.6, 5.7], [10.3, 0.8, 10.3], tint(CREAM, 6), paint={"up": plate}, skip=("down",))
    a.box([6.8, 0.8, 6.8], [9.2, 1.5, 9.2], tint(CREAM, -14), skip=("down",))
    a.box([7.4, 1.5, 7.5], [8.6, 1.52, 8.5], CHIP, skip=("down",), paint={"up": lambda f: [f.dot(x, 1, GOLD) for x in range(1, f.w - 1)]})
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
    cable = ["................",
             "...ssss.........",
             "...sbbs.........",
             "...ssss.........",
             "....dd..........",
             "....dk.dddd.....",
             "....dkdkkkkd....",
             "....ddk....kd...",
             "....dk.dddd.kd..",
             "....dkd....dkd..",
             "....dkd....dkd..",
             ".....kkddddk.d..",
             "......kkkkk.dk..",
             "...........ssss.",
             "...........sbbs.",
             "...........ssss."]
    dark, light = {"d": (92, 94, 102), "k": (52, 53, 60)}, {"d": (206, 203, 188), "k": (160, 157, 144)}
    sprite("serial_cable", cable, {"s": STEEL, "b": BLUE, **dark})
    sprite("display_cable", cable, {"s": BLUE, "b": (220, 224, 230), **dark})
    sprite("peripheral_cable", cable, {"s": (138, 95, 192), "b": (220, 224, 230), **light})
    sprite("network_cable", cable, {"s": (215, 227, 238), "b": GOLD, "d": (110, 160, 220), "k": (66, 112, 176)})
    sprite("phone_cable", cable, {"s": (150, 200, 206), "b": GOLD, **light})
    sprite("antenna_cable", cable, {"s": (206, 176, 96), "b": (250, 236, 190), "d": (62, 63, 70), "k": (30, 31, 36)})
    sprite("usb_cable", cable, {"s": (185, 189, 198), "b": (240, 240, 236), **light})
    sprite("audio_cable", cable, {"s": (201, 85, 60), "b": (226, 228, 232), **dark})
    sprite("video_cable", cable, {"s": (232, 200, 50), "b": (226, 228, 232), **dark})
    sprite("screwdriver", ["................",
                           "...........hh...",
                           "..........hrrh..",
                           ".........hrlrrh.",
                           "........hrlrrrh.",
                           ".......hrlrrrh..",
                           ".......hrrrrh...",
                           "........hrrh....",
                           ".......ssh......",
                           "......sg........",
                           ".....sg.........",
                           "....sg..........",
                           "...sg...........",
                           "..sg............",
                           "..g.............",
                           "................"],
           {"h": (124, 36, 28), "r": (184, 58, 46), "l": (220, 100, 84), "s": (214, 218, 224), "g": (140, 144, 151)}, "item/handheld")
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
        a.box([6.2, 3, 15.2], [9.8, 13, 16], steel, skip=("south",), paint={"north": lambda f: [f.rect(x, y, x + 2, y + 2, (40, 42, 46)) for x in (2, f.w - 4) for y in (2, f.h - 4)]})
        a.box([6.6, 3.8, 13], [9.4, 7.2, 15.2], (76, 138, 70), skip=("south",))
        a.box([9.4, 5, 13.5], [9.85, 6, 14.5], (198, 170, 96), skip=("west",), paint={"east": lambda f: f.rect(1, 1, f.w - 1, f.h - 1, (18, 19, 22))})
        a.box([7.4, 9.4, z - 0.6], [8.6, 10.6, 15.2], ALU, skip=("south",))
        long = min(6, (14.6 - z) * 0.7)
        if long > 2: a.box([7.6, 9.7 - 0.4, 15 - long], [8.4, 9.7 + 0.4, 15 + long * 0.35], tint(ALU, -20), turn=("x", 45, (8, 9.7 - long * 0.5, 15 - long * 0.5)))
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
    save(f"item/{name}", ground + tops, display={"gui": {"rotation": [30, 225, 0], "translation": [0, up, 0], "scale": [scale] * 3}})
    wall_state(name)


def wall_state(name):
    write(ASSETS / f"blockstates/{name}.json", {"variants": {f"facing={f},wall={w}": {"model": f"atrf:block/{name}{'_wall' if w == 'true' else ''}", **({"y": y} if y else {})} for f, y in FACINGS for w in ("false", "true")}})


def antennas(foot):
    """What turns on top of the masts. The front is at the south."""
    green, dark = (76, 138, 70), (70, 74, 80)
    rod = lambda a, p, q, c=ALU, r=0.3, **kw: a.box([min(u, v) - (0 if u != v else r) for u, v in zip(p, q)], [max(u, v) + (0 if u != v else r) for u, v in zip(p, q)], c, **kw)

    def dipole(a):
        a.box([6.6, 14, 7], [9.4, 16, 9], green)
        for s in (-1, 1):
            rod(a, (8 + s * 1.4, 15, 8), (8 + s * 16, 15, 8), r=0.35); rod(a, (8 + s * 16, 15, 8), (8 + s * 17, 15, 8), RED, 0.45)
            a.box([8 + s * 8 - 0.6, 14.4, 7.4], [8 + s * 8 + 0.6, 15.6, 8.6], dark)

    def folded(a):
        a.box([6.6, 13.4, 7], [9.4, 15.2, 9], green)
        for s in (-1, 1):
            rod(a, (8 + s * 1.4, 14.4, 8), (8 + s * 13, 14.4, 8)); a.box([8 + s * 13.3 - 0.4, 14.1, 7.6], [8 + s * 13.3 + 0.4, 18.3, 8.4], COPPER)
        rod(a, (-5, 18, 8), (21, 18, 8)); a.box([7.6, 15.2, 7.6], [8.4, 18.4, 8.4], dark)

    def inverted(a):
        a.box([7.4, 14, 7.4], [8.6, 28, 8.6], ALU, skip=("down",)); a.box([6.8, 27, 6.8], [9.2, 29.4, 9.2], green)
        for s in (-1, 1):
            turn = ("z", -45 * s, (8, 28, 8))
            a.box([8, 27.8, 7.8] if s > 0 else [-9, 27.8, 7.8], [25, 28.2, 8.2] if s > 0 else [8, 28.2, 8.2], COPPER, turn=turn)
            a.box([24.6, 27.4, 7.4] if s > 0 else [-9.6, 27.4, 7.4], [25.6, 28.6, 8.6] if s > 0 else [-8.6, 28.6, 8.6], WHITE_PAINT, turn=turn)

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
        for y, half, c in ((24, 11, ALU), (16, 13, tint(ALU, -26))):
            for s in (-1, 1): rod(a, (8 + s * 0.7, y, 8), (8 + s * half, y, 8), c); rod(a, (8, y, 8 + s * 0.7), (8, y, 8 + s * half), c)
        for s in (-1, 1): rod(a, (8 + s * 11, 24, 8), (8 + s * 12, 24, 8), RED, 0.4); rod(a, (8, 24, 8 + s * 11), (8, 24, 8 + s * 12), RED, 0.4)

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
            for t in (-45, 45): a.box([8 - r * 1.41, y - 0.25, z - 0.25], [8 + r * 1.41, y + 0.25, z + 0.25], (214, 206, 178), turn=("z", t, (8, y, z)))

    def helix(a):
        y, r = 17, 3.4
        a.box([1.5, y - 6.5, 0], [14.5, y + 6.5, 0.7], ALU, paint={k: lambda f: [f.rect(x, 0, x + 1, f.h, tint(ALU, -46)) for x in range(3, f.w, 5)] + [f.rect(0, z, f.w, z + 1, tint(ALU, -46)) for z in range(3, f.h, 5)] for k in ("north", "south")})
        a.box([7.5, y - 0.5, 0.7], [8.5, y + 0.5, 25], WHITE_PAINT); a.box([7.2, 13, 7.2], [8.8, y - 0.5, 8.8], dark)
        ring, z = ((r, -r), (r, r), (-r, r), (-r, -r)), 2.0
        for i in range(24):
            (x0, y0), (x1, y1) = ring[i % 4], ring[(i + 1) % 4]
            a.box([8 + min(x0, x1) - 0.3, y + min(y0, y1) - 0.3, z - 0.3], [8 + max(x0, x1) + 0.3, y + max(y0, y1) + 0.3, z + 0.3], COPPER)
            a.box([8 + x1 - 0.3, y + y1 - 0.3, z + 0.3], [8 + x1 + 0.3, y + y1 + 0.3, z + 0.95], COPPER, skip=("north", "south"))
            if i % 4 == 0: a.box([8 - r if i % 8 else 8, y - 0.2, z - 0.2], [8 if i % 8 else 8 + r, y + 0.2, z + 0.2], WHITE_PAINT)
            z += 0.95

    def dish(a):
        y, n, cell = 17, 12, 2.0
        deep = lambda i, j: (((i - (n - 1) / 2) ** 2 + (j - (n - 1) / 2) ** 2) * cell * cell)
        level = lambda i, j: None if deep(i, j) > 134 else round((deep(i, j) / 134) ** 0.9 * 6) / 6 * 5
        for j in range(n):
            i = 0
            while i < n:
                k, z = i, level(i, j)
                while k < n and level(k, j) == z: k += 1
                if z is not None: a.box([8 + (i - n / 2) * cell, y + (j - n / 2) * cell, 4 + z], [8 + (k - n / 2) * cell, y + (j + 1 - n / 2) * cell, 5.4 + z], WHITE_PAINT if z < 5 else (176, 182, 190))
                i = k
        a.box([6.4, y - 1.6, 2.6], [9.6, y + 1.6, 4], dark); a.box([7.2, 13, 2.6], [8.8, y - 1.6, 5], dark); a.box([7.2, 13, 5], [8.8, 14.4, 8.8], dark)
        a.box([7.7, y - 0.3, 5.4], [8.3, y + 0.3, 16], ALU); a.box([6.9, y - 1.1, 15.4], [9.1, y + 1.1, 17.6], (56, 60, 68)); a.box([7.2, y - 0.8, 14.8], [8.8, y + 0.8, 15.4], GOLD)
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
    a.box([4, 0, 5], [12, 0.5, 9.7], black); a.box([4.4, 0.5, 5.4], [11.6, 2.6, 9.65], wood, skip=("down",), paint={"north": lambda f: (f.rect(3, 3, f.w - 3, f.h - 3, GOLD), f.disk(f.w / 2, f.h / 2, 1.6, black))})
    for x in (6.8, 9.2): a.box([x - 0.9, 2.6, 7.1], [x + 0.9, 4, 8.9], black, skip=("down",))
    a.box([7.6, 1.1, 9.65], [8.4, 1.9, 10], (198, 170, 96), skip=("north",), paint={"south": lambda f: f.rect(1, 1, f.w - 1, f.h - 1, (18, 19, 22))})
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
    a.box([9.4, 5, 13.5], [9.85, 6, 14.5], (198, 170, 96), skip=("west",), paint={"east": lambda f: f.rect(1, 1, f.w - 1, f.h - 1, (18, 19, 22))})
    a.box([4.4, 8.4, 6.4], [11.6, 10.4, 15.2], wood, skip=("south",), paint={"north": lambda f: (f.rect(3, 2, f.w - 3, f.h - 2, GOLD), f.disk(f.w / 2, f.h / 2, 1.6, black))})
    for x in (6.8, 9.2): a.box([x - 0.9, 10.4, 7.1], [x + 0.9, 11.8, 8.9], black, skip=("down",))
    a.model("block/redstone_shack_rabbit_ears_wall"); a.save_texture(); wall_state("redstone_shack_rabbit_ears")


def gear():
    """Everything for radio. The front is at the north, and a front seen by a player has its left at a high x."""
    at = lambda scale, up=0: {"gui": {"rotation": [30, 225, 0], "translation": [0, up, 0], "scale": [scale] * 3}}
    socket = lambda a, x, y, z, color, r=0.55: a.box([x - r, y - r, z], [x + r, y + r, z + 0.35], color, skip=("north",), paint={"south": lambda f: f.rect(1, 1, f.w - 1, f.h - 1, (18, 19, 22))})
    brass, jackred = (198, 170, 96), (170, 70, 52)

    def knob(a, v, y, r, z, color, cap=None, deep=0.7):
        """A round knob from crossed boxes. V counts from the left as a player sees it."""
        x = 16 - v
        for k in (1, 0.72):
            a.box([x - r * k, y - r * (1.72 - k), z - deep], [x + r * k, y + r * (1.72 - k), z], color, skip=("south",))
        if cap: a.box([x - r * 0.55, y - r * 0.55, z - deep - 0.08], [x + r * 0.55, y + r * 0.55, z - deep], cap, skip=("south",))

    # Hollowcrafters S-38: a tube receiver from the forties. The hand of the dial is drawn by GearRenderer.
    a = Atlas("hollowcrafters_s38", 256, 4)
    body, gold = (62, 62, 66), (222, 190, 120)

    def front(f):
        f.sunk(4, 2, f.w - 4, 16, (228, 206, 150))
        f.rect(6, 8, f.w - 6, 10, (96, 60, 36))
        f.pixels(6, 6, ("k..." * 5 + "k",), {"k": (96, 60, 36)}); f.pixels(8, 10, ("r." * 10,), {"r": (170, 70, 50)})
        f.rect(2, 16, f.w - 2, 18, gold)
        f.slots(18, 20, 32, 29, (30, 30, 33), 2)

    def tubes(f):  # Slits in the lid, and the warm light of the tubes below
        f.slots(6, 6, f.w - 6, f.h - 6, (24, 24, 26), 3)
        for x, y in ((14, 14), (26, 20), (40, 13)): f.disk(x, y, 2, (232, 130, 50))
    a.box([1, 0.4, 4], [15, 8, 13], body, paint={"north": front, "up": tubes, "south": lambda f: f.slots(6, 5, f.w - 6, 11, (24, 24, 26), 3), "east": lambda f: f.slots(8, 8, f.w - 8, 18, (34, 34, 37), 3), "west": lambda f: f.slots(8, 8, f.w - 8, 18, (34, 34, 37), 3)})
    knob(a, 3.4, 2.0, 0.95, 4, (30, 28, 28), gold)
    knob(a, 11.5, 2.05, 1.35, 4, (30, 28, 28), gold, 0.9)
    socket(a, 3.5, 5, 13, brass); socket(a, 9, 2, 13, jackred); socket(a, 12, 2, 13, jackred)
    for x in (2, 13):
        for z in (5, 11): a.box([x, 0, z], [x + 1, 0.4, z + 1], CHIP)
    a.save(); placed("hollowcrafters_s38", at(0.8, 2))

    # Kenwoodland TS-440: a transceiver from the eighties. The numbers and the meter are drawn by GearRenderer.
    a = Atlas("kenwoodland_ts440", 256, 4)
    body, face = (52, 55, 60), (38, 40, 45)

    def front(f):
        f.rect(1, 1, f.w - 1, f.h - 1, face)
        f.sunk(13, 1, 43, 9, (12, 20, 24))
        f.raised(3, 3, 9, 8, (86, 90, 98)); f.rect(4, 4, 8, 5, (214, 70, 46))
        for y in (2, 6): f.pixels(44, y, ("k.k.k",), {"k": (122, 126, 134)})
        f.pixels(4, 12, ("k.k.k.k",), {"k": (122, 126, 134)})
        f.ring(12, 19, 0.7, (150, 154, 160))
        for x in (39, 45, 51): f.dot(x, 11, (220, 220, 214)); f.dot(x, 18, (220, 220, 214))
    a.box([1, 0.4, 3.2], [15, 6.5, 14], body, paint={"north": front, "up": lambda f: (f.slots(6, 24, 34, f.h - 5, (26, 28, 31), 3), f.slots(38, 24, f.w - 6, f.h - 5, (26, 28, 31), 3)),
                                                   "south": lambda f: f.slots(24, 3, f.w - 4, 14, (26, 28, 31), 2, True)})
    knob(a, 8, 2.15, 1.55, 3.2, (28, 29, 33), (52, 54, 60), 0.75)
    for v, y in ((10.8, 1.3), (12.3, 1.3), (13.8, 1.3), (10.8, 3.0), (12.3, 3.0), (13.8, 3.0)): knob(a, v, y, 0.45, 3.2, (24, 25, 28), (96, 100, 108), 0.4)
    socket(a, 2.7, 1.4, 3.05, SILVER, 0.5)
    a.elements.pop()  # The microphone socket belongs on the front.
    a.box([12.6, 1.0, 3.0], [13.8, 2.2, 3.2], SILVER, skip=("south",), paint={"north": lambda f: (f.rect(1, 1, f.w - 1, f.h - 1, (30, 31, 35)), f.dot(2, 2, GOLD))})
    socket(a, 3.5, 4.5, 14, brass); socket(a, 6, 2, 14, jackred); socket(a, 9, 2, 14, jackred); socket(a, 12, 2, 14, jackred)
    for x in (2, 13):
        for z in (4, 12): a.box([x, 0, z], [x + 1, 0.4, z + 1], CHIP)
    a.save(); placed("kenwoodland_ts440", at(0.8, 2))

    # The small radios share a shape: numbers and a meter behind glass, a switch below them and one big knob. See GearRenderer.small.
    def small_radio(name, body, face, trim, grille, dial, extra):
        a = Atlas(name, 128, 4)

        def front(f):
            f.rect(1, 1, f.w - 1, f.h - 1, face)
            f.sunk(2, 1, 27, 9, (14, 16, 16))
            f.raised(2, 11, 10, 14, trim); f.rect(3, 12, 5, 13, (214, 70, 46))
            for x in range(12, 26, 4): f.raised(x, 11, x + 3, 13, tint(face, 26))
            extra(f)
        a.box([3, 0.3, 4], [13, 4, 12], body, paint={"north": front, "up": lambda f: f.slots(6, 6, f.w - 6, f.h - 6, grille, 3), "east": lambda f: f.slots(4, 4, f.w - 4, f.h - 4, grille, 3), "west": lambda f: f.slots(4, 4, f.w - 4, f.h - 4, grille, 3)})
        knob(a, 11.1, 2.1, 1.2, 4, dial, tint(dial, 24), 0.6)
        socket(a, 4.5, 2.2, 12, brass); socket(a, 8, 1.6, 12, jackred); socket(a, 11, 1.6, 12, jackred)
        for x in (3.5, 11.5):
            for z in (4.6, 10.6): a.box([x, 0, z], [x + 1, 0.3, z + 1], CHIP)
        a.save(); placed(name, at(1.05, 4))
    small_radio("midlantern_cb", (62, 58, 54), (40, 38, 36), (206, 208, 212), (36, 33, 30), (30, 30, 33), lambda f: (f.rect(0, 0, f.w, 1, (226, 150, 50)), f.rect(0, -1, f.w, f.h, (226, 150, 50))))
    small_radio("icoal_mobile", (38, 39, 44), (28, 29, 33), (90, 94, 102), (22, 23, 26), (52, 54, 60), lambda f: f.rect(29, 12, 31, 13, (230, 70, 50)))
    small_radio("redstone_shack_scanner", (196, 192, 180), (60, 62, 68), (120, 124, 132), (140, 136, 124), (34, 35, 40), lambda f: [f.dot(x, y, (230, 230, 226)) for x in (13, 17, 21, 25) for y in (11,)])

    # The Amethytron boxes between a radio and its antenna. Needles and lamps are drawn by GearRenderer.
    lilac, gem = (150, 138, 168), (154, 96, 206)

    def dial(f, x0, y0, x1, y1):
        f.sunk(x0, y0, x1, y1, (240, 232, 204))
        for i in range(x0 + 2, x1 - 2, 2): f.dot(i, y0 + 2, (196, 56, 40) if i > x1 - 5 else (90, 84, 76))
    a = Atlas("amethytron_amplifier", 256, 4)

    def front(f):
        f.rect(1, 1, f.w - 1, f.h - 1, (206, 202, 214))
        dial(f, 8, 4, 22, 15)
        f.sunk(34, 5, 50, 16, (34, 22, 18))
        for x in (36, 44): f.rect(x, 7, x + 5, 15, (96, 58, 40)); f.rect(x + 1, 8, x + 2, 14, (150, 110, 90))
        f.pixels(12, 9, (".g.", "ggg", ".g."), {"g": gem})
    vent = lambda f: f.slots(5, 5, f.w - 5, f.h - 5, (70, 62, 84), 3)
    a.box([1, 0.4, 3], [15, 7, 14], lilac, paint={"north": front, "up": vent, "east": vent, "west": vent, "south": lambda f: rotor(f, f.w / 2, f.h / 2, 8, (196, 200, 206), (84, 88, 96), METAL)})
    for v in (5.2, 8, 10.6): knob(a, v, 1.7, 0.85, 3, (34, 32, 40), gem, 0.6)
    socket(a, 4, 4, 14, brass, 0.7); socket(a, 12, 4, 14, brass, 0.7)
    for x in (2, 13):
        for z in (4, 12): a.box([x, 0, z], [x + 1, 0.4, z + 1], CHIP)
    a.save(); placed("amethytron_amplifier", at(0.8, 2))

    a = Atlas("amethytron_tuner", 128, 4)
    a.box([3, 0.3, 4], [13, 4, 12], lilac, paint={"north": lambda f: (f.rect(1, 1, f.w - 1, f.h - 1, (206, 202, 214)), dial(f, 4, 2, 16, 11)), "up": lambda f: f.slots(6, 6, f.w - 6, f.h - 6, (110, 100, 128), 3)})
    knob(a, 8.6, 2.6, 0.8, 4, (34, 32, 40), gem, 0.6); knob(a, 11, 2.6, 0.8, 4, (34, 32, 40), gem, 0.6)
    socket(a, 5, 2, 12, brass); socket(a, 11, 2, 12, brass)
    for x in (3.5, 11.5):
        for z in (4.6, 10.6): a.box([x, 0, z], [x + 1, 0.3, z + 1], CHIP)
    a.save(); placed("amethytron_tuner", at(1.05, 4))

    a = Atlas("amethytron_switch", 128, 4)
    a.box([4, 0, 6], [12, 3, 11], lilac, paint={"north": lambda f: (f.rect(1, 1, f.w - 1, f.h - 1, (206, 202, 214)), [f.rect(x, 1, x + 2, 3, (70, 64, 80)) for x in (6, 14, 22)]), "up": lambda f: f.rect(3, 3, f.w - 3, 4, gem)})
    knob(a, 8, 1.1, 0.7, 6, (34, 32, 40), gem, 0.6)
    for x in (5.2, 7.1, 8.9, 10.8): socket(a, x, 1.5, 11, brass, 0.5)
    a.save(); placed("amethytron_switch", at(1.2, 5))

    # Vibroblock paddle: brass on a heavy base, with two red finger pieces.
    a = Atlas("vibroblock_paddle", 128, 4)
    a.box([5.5, 0, 6.5], [10.5, 1.3, 11], (46, 47, 53), paint={"up": lambda f: f.rect(2, 2, f.w - 2, f.h - 2, (66, 68, 76))})
    a.box([6.6, 1.3, 8.6], [9.4, 2.6, 10], brass); a.box([7.6, 2.6, 8.9], [8.4, 3, 9.7], tint(brass, 30), skip=("down",))
    for x in (6.7, 8.8): a.box([x, 1.6, 5.8], [x + 0.5, 2.2, 8.6], tint(brass, -20), skip=("south",)); a.box([x - 0.1, 1.2, 4.5], [x + 0.6, 2.8, 6], (196, 52, 40))
    for x in (5.9, 9.4): a.box([x, 1.3, 7.2], [x + 0.7, 2.3, 7.9], tint(brass, 14), skip=("down",))
    socket(a, 8, 0.8, 11, jackred, 0.45)
    a.save(); placed("vibroblock_paddle", at(1.6, 7))

    # Redstone Shack speaker: walnut with a cloth front.
    a = Atlas("redstone_shack_speaker", 128, 4)
    walnut = (104, 68, 44)

    def cloth(f):
        f.rect(2, 2, f.w - 2, f.h - 2, (52, 48, 44))
        for y in range(3, f.h - 3, 2): f.rect(3, y, f.w - 3, y + 1, (70, 64, 58))
        f.disk(f.w / 2, f.h - 14, 8, (38, 36, 36)); f.disk(f.w / 2, f.h - 14, 3, (90, 88, 88)); f.disk(f.w / 2, 10, 4, (38, 36, 36)); f.disk(f.w / 2, 10, 1.4, (150, 148, 146))
        f.rect(f.w - 8, f.h - 5, f.w - 4, f.h - 3, (206, 60, 46))
    grain = lambda f: [f.rect(2 + x % 3, y, f.w - 2, y + 1, tint(walnut, -12)) for x, y in enumerate(range(3, f.h - 2, 4))]
    a.box([4.5, 0, 5], [11.5, 11, 11], walnut, paint={"north": cloth, "east": grain, "west": grain, "up": grain})
    socket(a, 8, 2, 11, jackred)
    a.save(); placed("redstone_shack_speaker", at(0.95, 1))

    # Antennas. The head of the beam turns, so in the world it is drawn by GearRenderer.
    alu, green = (196, 201, 208), (76, 138, 70)

    def foot(a, top):
        a.box([6, 0, 6], [10, 0.6, 10], (96, 100, 106), paint={"up": lambda f: [f.rect(x, y, x + 2, y + 2, (40, 42, 46)) for x in (2, f.w - 4) for y in (2, f.h - 4)]})
        a.box([7.1, 0.6, 7.1], [8.9, 2.6, 8.9], green, skip=("down",))
        a.box([7.4, 2.6, 7.4], [8.6, top, 8.6], alu, skip=("down",))
        a.box([7.6, 1.1, 8.9], [8.4, 1.9, 9.65], (96, 100, 106), skip=("north", "south"))
        socket(a, 8, 1.5, 9.65, brass, 0.4)
    whip = lambda a: [a.box([7, 9, 7], [9, 11.5, 9], green, paint={k: lambda f: f.slots(0, 0, f.w, f.h, (188, 120, 60), 2) for k in ("north", "south", "east", "west")}),
                      a.box([7.7, 11.5, 7.7], [8.3, 31, 8.3], alu, skip=("down",)), a.box([7.55, 31, 7.55], [8.45, 32, 8.45], (214, 60, 46)),
                      *(a.box(p, q, alu, turn=turn) for p, q, turn in (([8, 8.7, 7.8], [14, 9, 8.2], ("z", -22.5, (8, 9, 8))), ([2, 8.7, 7.8], [8, 9, 8.2], ("z", 22.5, (8, 9, 8))), ([7.8, 8.7, 8], [8.2, 9, 14], ("x", 22.5, (8, 9, 8))), ([7.8, 8.7, 2], [8.2, 9, 8], ("x", -22.5, (8, 9, 8)))))]

    def beam(a):
        a.box([7.6, 15.4, -9], [8.4, 16.2, 25], alu)
        for z, half, c in ((-7, 8.5, alu), (0, 9.5, alu), (8, 10.5, alu), (15, 11.5, (214, 60, 46)), (23, 13, alu)): a.box([8 - half, 16.2, z - 0.25], [8 + half, 16.7, z + 0.25], c)
    # The places on a wall are those in Aerial.java. The heads of these two don't turn with a model of their own.
    aerial("cactuscraft_whip", 9, 6, whip, 0.45, -3.6, fixed=True, foot=foot)
    aerial("cactuscraft_beam", 14, -4, beam, 0.46, -2, foot=foot, cap=(70, 74, 80), drawn=True)
    antennas(foot)

    # Tellystone 33: a teletype. The paper is drawn by GearRenderer.
    a = Atlas("tellystone_33", 256, 4)
    body, trim, key = (206, 198, 172), (128, 124, 112), (60, 62, 68)

    def board(f):
        f = f.turned()
        for row in range(4):
            for i in range(11): f.pixels(4 + i * 4 + row % 2 * 2, 2 + row * 4, ("k",), {"k": key if 0 < i < 10 else (170, 64, 48)})
    a.box([1, 0, 2], [15, 3.4, 7], body, paint={"north": lambda f: f.rect(3, 5, f.w - 3, 6, trim)})
    a.box([1.6, 3.4, 2.4], [14.4, 3.9, 6.8], trim, paint={"up": board}, skip=("down",))
    a.box([1, 0, 7], [15, 8.2, 14], body, paint={"north": lambda f: (f.sunk(6, 3, f.w - 6, 14, (44, 45, 50)), f.rect(8, 11, f.w - 8, 12, (150, 152, 158)), f.rect(4, 15, 16, 17, trim)),
                                                "south": lambda f: f.slots(8, 6, f.w - 8, 18, trim, 3), "up": lambda f: f.sunk(8, 5, f.w - 8, 14, (40, 41, 46))})
    a.box([2.6, 7.5, 9], [13.4, 9, 10.5], (28, 29, 33), paint={"up": lambda f: f.rect(2, 2, f.w - 2, 3, (56, 58, 64))})
    a.box([1.9, 7.9, 9.3], [2.6, 8.7, 10.1], CHIP); a.box([13.4, 7.9, 9.3], [14.1, 8.7, 10.1], CHIP)
    socket(a, 8, 2, 14, jackred)
    a.save(); placed("tellystone_33", at(0.75, 1.5))

    # Xerocks telecopier: a flat bed with glass. The photos are drawn by GearRenderer.
    a = Atlas("xerocks_telecopier", 256, 4)
    body, stripe = (216, 214, 206), (194, 59, 46)
    a.box([1.5, 0, 2], [14.5, 4.6, 14], body, paint={"north": lambda f: (f.rect(0, 13, f.w, 15, stripe), f.sunk(9, 5, f.w - 9, 9, (34, 35, 40))), "east": lambda f: f.rect(0, 13, f.w, 15, stripe), "west": lambda f: f.rect(0, 13, f.w, 15, stripe),
                                                    "up": lambda f: (f.sunk(4, 5, f.w - 4, 41, (120, 150, 156)), f.rect(6, 7, 14, 8, (176, 204, 208)), f.rect(6, 9, 10, 10, (160, 190, 196)))})
    a.box([2, 4.6, 12.6], [14, 6, 13.8], tint(body, -12))
    a.box([10.6, 4.6, 2.3], [13.8, 5, 3.0], (60, 62, 68), paint={"up": lambda f: (f.rect(1, 1, 3, 2, (100, 210, 100)), f.rect(5, 1, 7, 2, (226, 172, 48)))}, skip=("down",))
    socket(a, 8, 2, 14, jackred)
    a.save(); placed("xerocks_telecopier", at(0.8, 2.5))

    # Quartztronics TNC-1200: the box between a radio and a serial port. Its lights are drawn by GearRenderer.
    a = Atlas("quartztronics_tnc", 128, 4)
    body = (74, 70, 82)
    a.box([4, 0.2, 5], [12, 2.6, 12], body, paint={"north": lambda f: (f.rect(1, 1, f.w - 1, f.h - 1, (30, 28, 34)), f.rect(2, f.h - 3, f.w - 2, f.h - 2, (142, 59, 140))), "up": lambda f: (f.slots(5, 5, f.w - 5, 13, tint(body, -30), 3), f.rect(5, 18, 14, 21, (142, 59, 140)))})
    a.box([4.8, 0.8, 12], [7.2, 2.0, 12.35], STEEL, skip=("north",), paint={"south": lambda f: f.rect(1, 1, f.w - 1, f.h - 1, BLUE)})
    socket(a, 10, 1.4, 12, jackred)
    for x in (4.5, 10.5):
        for z in (5.5, 10.5): a.box([x, 0, z], [x + 1, 0.2, z + 1], CHIP)
    a.save(); placed("quartztronics_tnc", at(1.15, 5))

    # Netherelec SmartStone: a finned metal stick with an antenna socket and USB. Its light is drawn by GearRenderer.
    a = Atlas("netherelec_sdr", 128, 4)
    body = (122, 26, 40)
    a.box([6, 0.1, 5], [10, 1.7, 12], body, paint={"up": lambda f: (f.slots(1, 4, f.w - 1, 12, tint(body, -34), 2), f.rect(3, 16, f.w - 3, 21, (255, 179, 107)), f.rect(5, 18, f.w - 5, 19, body)),
                                                  "north": lambda f: f.rect(0, 0, f.w, 1, tint(body, 30)), "east": lambda f: f.slots(1, 1, f.w - 1, f.h - 1, tint(body, -30), 3), "west": lambda f: f.slots(1, 1, f.w - 1, f.h - 1, tint(body, -30), 3)})
    a.box([6.5, 0.6, 12], [7.7, 1.2, 12.3], STEEL, skip=("north",), paint={"south": lambda f: f.rect(1, 1, f.w - 1, f.h - 1, (30, 30, 34))})
    socket(a, 9, 0.9, 12, brass)
    a.save(); placed("netherelec_sdr", at(1.6, 6))

    # Stony studio camera: a tripod. In the world GearRenderer draws the head, because it turns.
    a = Atlas("stony_studiocam", 256, 4)
    tube, dark = (150, 154, 162), (44, 46, 52)

    def tripod(a):
        for p, q, turn in (([7.6, 0, 9.4], [8.4, 9.6, 10.2], ("x", -22.5, (8, 10, 8))), ([10.2, 0, 7.4], [11, 9.6, 8.2], ("z", 22.5, (8, 10, 8))), ([5, 0, 7.4], [5.8, 9.6, 8.2], ("z", -22.5, (8, 10, 8)))):
            a.box([p[0] - (2 if turn[0] == "z" and turn[1] > 0 else -2 if turn[0] == "z" else 0), p[1], p[2] - (2 if turn[0] == "x" else 0)],
                  [q[0] - (2 if turn[0] == "z" and turn[1] > 0 else -2 if turn[0] == "z" else 0), q[1], q[2] - (2 if turn[0] == "x" else 0)], tube, turn=turn)
        a.box([7.2, 3, 7.2], [8.8, 9.4, 8.8], dark); a.box([6.4, 9.2, 6.4], [9.6, 10.6, 9.6], dark, paint={"up": lambda f: f.rect(1, 1, f.w - 1, f.h - 1, (70, 72, 80))})
        a.box([7.2, 0.3, 7.2], [8.8, 3, 10], dark)
        socket(a, 8, 1.4, 10, (232, 200, 50), 0.5)
    tripod(a)
    a.save(); placed("stony_studiocam", None)

    def side(f): f.rect(0, 8, f.w, 10, (36, 84, 156)); f.slots(6, 12, 18, f.h - 2, (120, 118, 112))
    a.box([6.1, 10.6, 3], [9.9, 14.6, 10], (212, 210, 200), paint={"east": side, "west": side})
    a.box([6.7, 11.2, 1], [9.3, 13.8, 3], dark); a.box([6.4, 10.9, 0.2], [9.6, 14.1, 1.2], (60, 62, 70), paint={"north": lambda f: f.rect(1, 1, f.w - 1, f.h - 1, (26, 42, 80))})
    a.box([6.2, 14.6, 6], [7.4, 15.9, 10.4], dark); a.box([8.6, 14.6, 3.4], [9.6, 15.3, 4.4], (214, 56, 40))
    a.save_texture()
    a.model("item/stony_studiocam", display={"gui": {"rotation": [20, 215, 0], "translation": [0, -0.6, 0], "scale": [0.72] * 3}})

    # Stony Trinibrick: a television. The picture is drawn by GearRenderer.
    a = Atlas("stony_trinibrick", 256, 4)
    body = (44, 45, 51)

    def front(f):
        f.sunk(3, 4, 47, 38, (16, 18, 22))
        f.rect(5, 6, 45, 36, (36, 42, 44)); f.rect(7, 8, 15, 9, (70, 80, 82)); f.rect(7, 9, 9, 14, (70, 80, 82))
        f.rect(4, 42, 46, 43, (90, 92, 100))
        for i in range(5): f.rect(4 + i * 3, 45, 6 + i * 3, 47, (196, 198, 204))
        for y, s in ((9, "+"), (17, "-"), (26, "+"), (35, "-")):
            f.pixels(48, y // 2 * 2, ("lll", "lwl", "ddd") if s == "+" else ("lll", "www", "ddd"), {"l": (96, 98, 106), "d": (70, 72, 80), "w": (226, 228, 232)})
    a.box([1, 0.4, 2], [15, 12.5, 6], body, paint={"north": front, "up": lambda f: f.slots(6, 7, f.w - 6, f.h - 2, (28, 29, 33), 3)})
    vents = lambda f: f.slots(4, 5, f.w - 4, f.h - 8, (24, 25, 29), 3)
    a.box([2.2, 0.8, 6], [13.8, 11.4, 11], tint(body, -6), paint={"east": vents, "west": vents, "up": vents})
    a.box([4, 1.4, 11], [12, 9, 14], tint(body, -12), paint={"south": lambda f: f.slots(4, 3, f.w - 4, 14, (24, 25, 29), 3)})
    a.box([3, 1.4, 11], [12.4, 4.6, 14.1], tint(body, -4))
    socket(a, 4, 3, 14.1, brass); socket(a, 8, 3, 14.1, (232, 200, 50)); socket(a, 11, 3, 14.1, (232, 200, 50))
    for x in (2, 13): a.box([x, 0, 3], [x + 1, 0.4, 4], CHIP); a.box([x, 0, 9], [x + 1, 0.8, 10], CHIP)
    a.save(); placed("stony_trinibrick", at(0.74, 0))

    # Harrisite transmitter: gray steel with two meters. Needles, lamps and the number are drawn by GearRenderer.
    a = Atlas("harrisite_transmitter", 256, 4)
    body, face = (120, 128, 132), (166, 172, 174)

    def front(f):
        f.rect(1, 1, f.w - 1, f.h - 1, face)
        for x in (2, f.w - 3):
            for y in (2, f.h - 3): f.dot(x, y, (70, 74, 78))
        for x in (6, 20):
            f.pixels(x, 14, ("dddddd", "wkkkrr", "wwwwww", "wwwwww", "wwwwww"), {"d": (70, 74, 78), "w": (240, 232, 204), "k": (60, 60, 60), "r": (196, 56, 40)})
        f.rect(36, 4, 52, 12, (34, 14, 12))
        f.pixels(38, 18, ("ggg.ggg", "gwg.www", "ggg.gwg"), {"g": (70, 74, 80), "w": (230, 230, 226)})
        f.rect(16, 4, 32, 6, (180, 84, 40))
    fins = lambda f: f.slots(4, 4, f.w - 4, f.h - 4, (62, 68, 72), 3)
    a.box([1, 0.3, 3], [15, 8, 13], body, paint={"north": front, "up": fins, "east": fins, "west": fins})
    a.box([1.4, 0.8, 13], [14.6, 7.4, 13.6], tint(body, -30), paint={"south": lambda f: (f.disk(39, 12, 8, (40, 42, 46)), f.disk(39, 12, 2, (120, 124, 130)))})
    socket(a, 3.5, 5, 13.6, brass, 0.7); socket(a, 8, 2, 13.6, (232, 200, 50)); socket(a, 12, 2, 13.6, jackred)
    for x in (1.5, 13.5):
        for z in (4, 11): a.box([x, 0, z], [x + 1, 0.3, z + 1], CHIP)
    for x in (0.8, 14.4): a.box([x, 2, 2.2], [x + 0.8, 6, 3], (196, 200, 204))
    a.save(); placed("harrisite_transmitter", at(0.8, 2))

    # Stony Handycart: a camcorder that a player holds
    def camcorder(box):
        silver, black = (176, 180, 188), (40, 41, 47)
        box([0.4, 0, 1.6], [2.4, 2.8, 7], silver, paint={k: lambda f: (f.rect(0, 4, f.w, 5, (36, 84, 156)), f.sunk(f.w // 2 - 9, 8, f.w // 2 + 9, 18, (60, 62, 70))) for k in ("east", "west")})
        box([0.6, 0.6, 0.6], [2.2, 2.4, 1.6], black); box([0.4, 0.4, 0], [2.4, 2.6, 0.6], (62, 64, 72), paint={"north": lambda f: (f.disk(f.w / 2, f.h / 2, 7, (24, 26, 30)), f.disk(f.w / 2, f.h / 2, 5, (30, 48, 96)), f.disk(f.w / 2 - 2, f.h / 2 - 2, 1.4, (160, 196, 236)))})
        box([0.8, 2.8, 2.4], [2.0, 3.6, 6.6], black); box([0.9, 3.0, 6.6], [1.9, 3.6, 7.6], (26, 27, 31))
        box([0.8, 2.8, 1.6], [1.3, 3.2, 2.1], (220, 50, 40))
        box([2.0, 2.8, 5.8], [2.15, 6.2, 5.95], (190, 194, 200))
    part("stony_handycart", (2.8, 5, 7.6), 1.55, camcorder, 256)

    # Shurestone 55: the ribbed microphone of the fifties, on a table stand. Its lamp is drawn by GearRenderer.
    a = Atlas("shurestone_55", 128, 4)
    chrome, gap = (190, 194, 202), (40, 42, 48)
    a.box([5.5, 0, 5.5], [10.5, 1.5, 10.5], (58, 60, 68), paint={"up": lambda f: f.rect(2, 2, f.w - 2, f.h - 2, (72, 75, 84))})
    a.box([7.5, 1.5, 7.5], [8.5, 4.6, 8.5], chrome); a.box([7, 4.2, 7], [9, 5.2, 9], (110, 114, 124))
    grille = lambda f: f.slots(2, 4, f.w - 2, f.h - 4, gap, 2, True)
    a.box([6, 5.2, 6.4], [10, 11, 9.8], chrome, paint={"north": lambda f: (grille(f), f.rect(0, f.h // 2 - 1, f.w, f.h // 2 + 1, chrome)), "south": grille, "east": grille, "west": grille,
                                                         "up": lambda f: f.slots(2, 2, f.w - 2, f.h - 2, gap, 3)})
    a.box([6.6, 11, 6.9], [9.4, 11.5, 9.3], chrome, skip=("down",)); a.box([7.6, 5, 6.1], [8.4, 11.2, 6.4], (222, 225, 232), skip=("south",))
    socket(a, 8, 0.8, 10.5, jackred)
    a.save(); placed("shurestone_55", at(1.05, 1))

    # Iomegalith Slab: a flat drive for floppy discs. Its lamp and the disc in it are drawn by GearRenderer.
    a = Atlas("iomegalith_slab", 128, 4)
    shell = (44, 92, 120)

    def face(f):
        f.rect(4, 2, f.w - 4, 4, (14, 16, 20)); f.rect(f.w // 2 - 4, 1, f.w // 2 + 4, 2, tint(shell, -26))
        f.rect(4, f.h - 2, 8, f.h - 1, (206, 208, 212))
    a.box([4.5, 0.2, 3], [11.5, 1.8, 12], shell, paint={"north": face, "up": lambda f: (f.sunk(3, 5, f.w - 3, f.h - 4, tint(shell, 14)), f.rect(6, 8, 14, 9, WHITE), f.rect(6, 10, 11, 11, (120, 196, 226))),
                                                      "east": lambda f: f.slots(4, 2, f.w - 4, f.h - 2, tint(shell, -30), 3), "west": lambda f: f.slots(4, 2, f.w - 4, f.h - 2, tint(shell, -30), 3)})
    a.box([7.4, 0.6, 12], [8.6, 1.2, 12.3], STEEL, skip=("north",), paint={"south": lambda f: f.rect(1, 1, f.w - 1, f.h - 1, (30, 30, 34))})
    for x in (5, 10.2):
        for z in (3.6, 10.6): a.box([x, 0, z], [x + 0.8, 0.2, z + 0.8], CHIP, skip=("up",))
    a.save(); placed("iomegalith_slab", at(1.3, 4))

    # Hewlett-Pickaxe 8591: a spectrum analyzer. The trace, its lamp and the mark on the knob are drawn by GearRenderer.
    a = Atlas("pickaxe_8591", 256, 4)
    body, panel, key = (206, 200, 182), (178, 172, 154), (232, 228, 214)

    def front(f):
        f.sunk(2, 2, 38, 30, (58, 60, 62)); f.rect(4, 4, 36, 28, (10, 22, 20))
        for x in (42, 48): f.raised(x, 18, x + 4, 22, key)
        f.pixels(42, 18, ("..", "ww"), {"w": (60, 62, 66)}); f.pixels(48, 18, (".w", "ww"), {"w": (60, 62, 66)})
        f.raised(42, 26, 48, 30, (112, 160, 206)); f.rect(4, 32, 20, 34, (28, 116, 184))
    a.box([1, 0.3, 2], [15, 9, 14], body, paint={"north": front, "south": lambda f: f.slots(28, 6, f.w - 6, f.h - 8, panel, 3),
                                                 "east": lambda f: f.slots(8, 8, f.w - 8, 20, panel, 3), "west": lambda f: f.slots(8, 8, f.w - 8, 20, panel, 3), "up": lambda f: f.sunk(6, 6, f.w - 6, f.h - 6, tint(body, -8))})
    knob(a, 12.5, 6.6, 1.1, 2, (70, 72, 78), (120, 122, 128), 0.42)
    for x in (0.6, 14.6): a.box([x, 1.5, 2.6], [x + 0.8, 7.8, 3.6], (70, 72, 78))
    socket(a, 4, 3, 14, brass)
    for x in (1.6, 12.8):
        for z in (2.8, 11.6): a.box([x, 0, z], [x + 1.6, 0.3, z + 1.6], CHIP, skip=("up",))
    a.save(); placed("pickaxe_8591", at(0.8, 1.5))

    # Epstone LX-300: a dot matrix printer. The head, the paper and the lamps are drawn by GearRenderer.
    a = Atlas("epstone_lx300", 256, 4)
    body, dark = (222, 218, 202), (38, 39, 44)

    def panel_(f):
        f.sunk(38, 2, 50, 8, (92, 96, 104)); f.raised(6, 10, 12, 14, (150, 154, 162)); f.raised(14, 10, 20, 14, (150, 154, 162)); f.rect(4, 20, 16, 22, (29, 63, 140))
    a.box([1, 0.2, 3], [15, 5.6, 13], body, paint={"north": panel_, "east": lambda f: f.slots(8, 8, f.w - 8, 16, tint(body, -34), 3), "west": lambda f: f.slots(8, 8, f.w - 8, 16, tint(body, -34), 3),
                                                   "up": lambda f: f.rect(6, 8, f.w - 6, f.h - 8, dark)}, skip=())
    a.box([1, 5.6, 3], [15, 7, 5.6], body, skip=("down",)); a.box([1, 5.6, 11.4], [15, 7, 13], body, skip=("down",))
    a.box([1, 5.6, 5.6], [2.6, 7, 11.4], body, skip=("down", "north", "south")); a.box([13.4, 5.6, 5.6], [15, 7, 11.4], body, skip=("down", "north", "south"))
    a.box([2.6, 6.1, 6.5], [13.4, 6.4, 6.8], STEEL); a.box([2.6, 5.7, 7.5], [13.4, 6.8, 8.1], (30, 31, 35))
    a.box([15, 5.6, 7.3], [15.6, 6.9, 8.6], (70, 72, 78), skip=("west",))
    a.box([3.8, 1.4, 13], [6.2, 2.6, 13.35], STEEL, skip=("north",), paint={"south": lambda f: f.rect(1, 1, f.w - 1, f.h - 1, BLUE)})
    for x in (1.6, 12.8):
        for z in (3.8, 10.8): a.box([x, 0, z], [x + 1.6, 0.2, z + 1.4], CHIP, skip=("up",))
    a.save(); placed("epstone_lx300", at(0.8, 2))

    # The instant camera and what comes out of it
    def camera(box):
        white, black = (232, 230, 222), (38, 39, 44)
        rainbow = ((226, 60, 48), (240, 150, 40), (246, 212, 60), (90, 180, 80), (60, 130, 210))
        box([0, 0, 0.6], [4.6, 1.5, 4], white, paint={"north": lambda f: (f.sunk(3, 5, f.w - 3, 8, black), [f.rect(0, 1 + i // 2, f.w, 2 + i // 2, c) for i, c in enumerate(rainbow[::2])])})
        box([0.2, 1.5, 1], [4.4, 3.4, 3.6], black)
        box([0.35, 1.7, 0.8], [4.25, 3.3, 1], white, skip=("south",), paint={"north": lambda f: [f.rect(f.w // 2 - 2 + i, f.h - 4, f.w // 2 - 1 + i, f.h, c) for i, c in enumerate(rainbow)]})
        box([1.5, 1.75, 0.3], [3.1, 3.2, 0.8], black, skip=("south",), paint={"north": lambda f: (f.disk(f.w / 2, f.h / 2, 5, (84, 88, 98)), f.disk(f.w / 2, f.h / 2, 3.5, (24, 34, 60)), f.disk(f.w / 2 - 1, f.h / 2 - 1, 1.2, (150, 190, 230)))})
        box([0.5, 2.6, 0.65], [1.3, 3.2, 0.8], (190, 214, 226), skip=("south",)); box([3.4, 2.6, 0.65], [4.1, 3.2, 0.8], (60, 66, 80), skip=("south",))
        box([3.6, 1.8, 0.6], [4.0, 2.2, 0.8], (214, 60, 46), skip=("south",))
    part("polarock_600", (4.6, 3.4, 4), 2.1, camera)
    write(ASSETS / "models/item/photo.json", {"parent": "builtin/entity", "gui_light": "front", "display": {
        "ground": {"translation": [0, 2, 0], "scale": [0.5] * 3}, "head": {"rotation": [0, 180, 0], "translation": [0, 13, 7]}, "fixed": {"rotation": [0, 180, 0]},
        "thirdperson_righthand": {"translation": [0, 3, 1], "scale": [0.55] * 3}, "firstperson_righthand": {"rotation": [0, -8, 4], "translation": [-1.5, 3.5, 0], "scale": [0.75] * 3}}})


def drives():
    """What files go on, apart from CDs. The end that goes in first is at the south."""
    def stick(box):
        red, black = (196, 48, 40), (34, 35, 40)
        box([0, 0, 0], [1.1, 0.42, 2.2], black, paint={"up": lambda f: (f.rect(1, 2, f.w - 1, 7, red), f.rect(2, 3, f.w - 2, 4, (240, 220, 180)), f.rect(2, 10, f.w - 2, 14, (201, 168, 92))), "north": lambda f: f.rect(1, 1, f.w - 1, f.h - 1, red)})
        box([0.17, 0.06, 2.2], [0.93, 0.36, 3.1], (196, 200, 208), skip=("north",), paint={"up": lambda f: (f.rect(1, 3, 2, 5, (60, 62, 70)), f.rect(f.w - 2, 3, f.w - 1, 5, (60, 62, 70))), "south": lambda f: f.rect(1, 1, f.w - 1, f.h - 1, (236, 236, 232))})
    part("sandstone_stick", (1.1, 0.42, 3.1), 4.4, stick)

    def plug(box):
        box([0.17, 0.06, 2.2], [0.93, 0.36, 3.1], (196, 200, 208), skip=("north",), paint={"up": lambda f: (f.rect(1, 3, 2, 5, (60, 62, 70)), f.rect(f.w - 2, 3, f.w - 1, 5, (60, 62, 70))), "south": lambda f: f.rect(1, 1, f.w - 1, f.h - 1, (236, 236, 232))})

    def pebble(box):
        """A round red stone with a stub antenna that stands up."""
        red, gold = (122, 28, 44), (255, 179, 107)
        box([-0.1, -0.02, 0.3], [1.2, 0.5, 1.9], red, paint={"up": lambda f: (f.rect(2, 2, f.w - 2, 4, gold), f.rect(2, f.h - 4, 4, f.h - 2, (102, 184, 255)))})
        box([0.05, 0, 0.1], [1.05, 0.46, 0.3], tint(red, -14)); box([0.05, 0, 1.9], [1.05, 0.44, 2.2], tint(red, -14))
        box([0.3, 0.5, 0.45], [0.8, 0.8, 0.95], (206, 170, 90), skip=("down",)); box([0.4, 0.8, 0.55], [0.7, 2.9, 0.85], (34, 35, 40), skip=("down",)); box([0.35, 2.9, 0.5], [0.75, 3.1, 0.9], gold)
        plug(box)
    part("netherelec_pebble", (1.1, 0.42, 3.1), 3.6, pebble)

    def pocket(box):
        """A flat teal stick with two thin rods, like rabbit ears."""
        teal, yellow = (40, 96, 108), (255, 226, 122)
        box([-0.15, -0.04, 0], [1.25, 0.52, 2.2], teal, paint={"up": lambda f: (f.rect(2, 2, f.w - 2, 7, (18, 24, 30)), f.rect(3, 3, 5, 6, (90, 190, 220)), f.rect(5, 3, 7, 6, yellow), f.rect(2, 10, f.w - 2, 11, yellow)), "north": lambda f: f.slots(1, 1, f.w - 1, f.h - 1, tint(teal, -30), 2)})
        box([0.3, 0.52, 1.5], [0.8, 0.75, 2.0], (34, 35, 40), skip=("down",))
        for x, lean in ((0.36, 22.5), (0.6, -22.5)):
            box([x, 0.7, 1.68], [x + 0.14, 3.6, 1.82], (206, 210, 216), turn=("z", lean, (x + 0.07, 0.7, 1.75)), skip=("down",))
        plug(box)
    part("hopperauge_pockettv", (1.1, 0.42, 3.1), 3.4, pocket)

    def floppy(box):
        shell, label = (38, 40, 48), (238, 234, 220)
        box([0, 0, 0], [3.5, 0.18, 3.6], shell, paint={
            "up": lambda f: (f.rect(3, 0, f.w - 3, 15, label), f.rect(3, 0, f.w - 3, 3, (232, 178, 58)), [f.rect(6, y, f.w - 6, y + 2, (170, 176, 190)) for y in (6, 10)], f.rect(f.w - 3, f.h - 4, f.w - 1, f.h - 2, tint(shell, -20))),
            "down": lambda f: (f.disk(f.w / 2, f.h / 2, 5, (176, 180, 188)), f.rect(f.w // 2 - 1, f.h // 2 - 1, f.w // 2 + 1, f.h // 2 + 1, (60, 62, 70)))})
        box([0.85, -0.03, 2.4], [2.65, 0.21, 3.63], (188, 192, 200), paint={k: lambda f: f.rect(f.w - 5, 2, f.w - 3, f.h - 1, (40, 42, 50)) for k in ("up", "down")})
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
    d = logo()                                                                  # MineStar
    d.polygon([(32 + (29 if i % 2 == 0 else 12) * math.sin(i * math.pi / 5), 34 - (29 if i % 2 == 0 else 12) * math.cos(i * math.pi / 5)) for i in range(10)], W)
    d.rectangle(R(6.4, 7, 7.4, 8.2), K); d.rectangle(R(8.8, 7, 9.8, 8.2), K); d.rectangle(R(7.4, 8.6, 8.8, 10.4), K)
    d = logo((27, 63, 122))   # Asustone: a stone with wings
    d.polygon(P((8, 4), (11, 8), (8, 13), (5, 8)), W); d.polygon(P((4.4, 7), (1.8, 4), (2.6, 9.6), (5, 11)), (150, 190, 240)); d.polygon(P((11.6, 7), (14.2, 4), (13.4, 9.6), (11, 11)), (150, 190, 240))
    d = logo()                                                                  # Inblock: a block in a ring
    d.ellipse((3, 12, 61, 52), outline=W, width=5); d.polygon(P((8, 4), (11.5, 5.8), (8, 7.6), (4.5, 5.8)), (190, 226, 255)); d.polygon(P((4.5, 5.8), (8, 7.6), (8, 12), (4.5, 10.2)), W); d.polygon(P((11.5, 5.8), (8, 7.6), (8, 12), (11.5, 10.2)), (140, 192, 236))
    d = logo((20, 14, 32))                                                      # OCS: a crying obsidian shard
    d.polygon(P((8, 2), (12.5, 7), (8, 14), (3.5, 7)), (122, 62, 220)); d.polygon(P((8, 2), (12.5, 7), (8, 8.5)), (190, 140, 255)); d.polygon(P((8, 2), (3.5, 7), (8, 8.5)), (154, 94, 244)); d.polygon(P((8, 14), (12.5, 7), (8, 8.5)), (92, 40, 180))
    d = logo((184, 71, 42), "round")   # Cyrock: a C cut in rock
    d.arc(R(3.4, 3.4, 12.6, 12.6), 45, 315, W, 10); d.polygon(P((9, 6.4), (11.6, 8), (9, 9.6)), (255, 206, 150))
    d = logo((22, 40, 12))                                                      # Mvidibloc: an eye
    d.polygon(P((2, 8), (6, 4), (14, 4), (14, 12), (6, 12)), (150, 220, 60)); d.ellipse((22, 20, 46, 44), (22, 40, 12)); d.ellipse((29, 27, 39, 37), W)
    d = logo((35, 53, 107))   # Matrocks: rows of stones
    for y in range(3):
        for x in range(3): d.rounded_rectangle(R(3 + x * 3.6, 3 + y * 3.6, 5.8 + x * 3.6, 5.8 + y * 3.6), 3, W if x == y or x + y == 2 else (120, 150, 220))
    d = logo((30, 111, 120), "round")   # Tridentite: a trident
    d.line(P((8, 3), (8, 13.6)), W, 6); d.line(P((4.4, 4), (4.4, 7.4), (11.6, 7.4), (11.6, 4)), (150, 236, 230), 6, joint="curve")
    d = logo((32, 18, 10))   # 3Dblaze: a cube on fire
    d.polygon(P((8, 1.6), (11.6, 6.4), (8, 8), (4.4, 6.4)), (255, 176, 46)); d.polygon(P((3.6, 7), (7.7, 9), (7.7, 14), (3.6, 12)), (226, 96, 30)); d.polygon(P((12.4, 7), (8.3, 9), (8.3, 14), (12.4, 12)), (180, 58, 24))
    d = logo()                                                                  # Kingstone: a crown of stone
    d.polygon(P((2, 5), (5, 8.5), (8, 3), (11, 8.5), (14, 5), (13, 13), (3, 13)), (212, 214, 218)); d.rectangle(R(3, 11.4, 13, 13), (150, 152, 158))
    for x, y in ((2, 4.4), (8, 2.6), (14, 4.4)): d.ellipse((x * 4 - 5, y * 4 - 5, x * 4 + 5, y * 4 + 5), (255, 210, 80))
    d = logo((8, 40, 84), "round")                                              # Minecron: M in orbit
    d.line(P((4.5, 11.5), (5.5, 5), (8, 9.5), (10.5, 5), (11.5, 11.5)), (217, 240, 255), 7, joint="curve"); d.arc((6, 20, 58, 44), 150, 40, (90, 190, 255), 4)
    d = logo((32, 36, 44), "round")   # Corsalt: a heap of salt
    d.polygon(P((8, 4.4), (13, 12), (3, 12)), W); d.polygon(P((8, 4.4), (13, 12), (8, 12)), (206, 210, 218))
    for x, y in ((4, 5), (11.4, 4.4), (12.6, 7)): d.rectangle(R(x, y, x + 1.1, y + 1.1), (242, 211, 74))
    d = logo((12, 78, 60), "round")                                             # Seagravel: waves over gravel
    for i, c in ((0, (150, 230, 200)), (1, (90, 190, 160))):
        for k in range(3): d.arc((8 + k * 16, 14 + i * 11, 24 + k * 16, 30 + i * 11), 180, 360, c, 5)
    for x, y, s in ((5, 11, 2.2), (7.6, 11.6, 2.6), (10.4, 11, 2)): d.ellipse(R(x, y, x + s, y + s * 0.8), (196, 196, 190))
    d = logo((245, 197, 66), "round")                                           # Western Diggital: a shovel like a sheriff
    d.line(P((8, 2.5), (8, 8.5)), (92, 60, 28), 7); d.polygon(P((5.4, 8), (10.6, 8), (10.2, 12), (8, 14), (5.8, 12)), (32, 56, 110)); d.rectangle(R(6.2, 2, 9.8, 3.2), (92, 60, 28))
    d = logo((199, 100, 26))   # Maxtorch: a torch
    d.rectangle(R(7, 7, 9, 14), (110, 72, 36)); d.rectangle(R(6.6, 4.6, 9.4, 7.4), (255, 226, 120)); d.polygon(P((8, 1.6), (10, 4.8), (6, 4.8)), W)
    d = logo((75, 46, 131), "round")   # Quantumine: a shell with a gem in it
    d.ellipse(R(2.6, 5.4, 13.4, 10.6), outline=(206, 180, 255), width=4); d.ellipse(R(5.4, 2.6, 10.6, 13.4), outline=(206, 180, 255), width=4); d.polygon(P((8, 6), (10, 8), (8, 10), (6, 8)), W)
    d = logo((40, 6, 6), "round")                                               # Redsonic: a spark
    d.polygon(P((9.5, 2), (4, 9), (7.4, 9), (6.2, 14), (12, 6.6), (8.6, 6.6)), (255, 96, 56))
    d = logo()                                                                  # Enerminer: a gold nugget with plus and minus
    d.polygon(P((4, 3), (11, 2), (15, 7), (12, 13), (5, 14), (1, 8)), (240, 180, 41)); d.polygon(P((4, 3), (11, 2), (9, 6), (4.5, 7)), (255, 222, 120)); d.rectangle(R(7, 7.6, 11, 9), K); d.rectangle(R(8.3, 6.3, 9.7, 10.3), K)
    d = logo((190, 196, 200))                                                   # 3Cobble
    for box in ((2, 2, 7, 6), (8, 2, 14, 5), (2, 7, 5, 13), (11, 9, 14, 14), (6, 12, 10, 14)): d.rounded_rectangle(R(*box), 5, (128, 134, 140))
    d.line(P((6, 5), (10.5, 5), (8.4, 8), (10.8, 9.6), (9.6, 11.8), (6, 11.8)), (24, 70, 78), 7, joint="curve")
    d = logo((92, 102, 96))   # Realtuff: a rough block with a socket
    d.rounded_rectangle(R(3, 3, 13, 13), 5, (150, 160, 152)); d.rectangle(R(5, 6, 11, 10.5), K); d.rectangle(R(6.6, 4.8, 9.4, 6), K)
    for x in (5.8, 7.2, 8.6, 10): d.rectangle(R(x, 8.6, x + 0.6, 10.5), (240, 190, 80))
    d = logo((228, 214, 196))                                                   # Golem Robotics
    d.rectangle(R(3, 5.5, 13, 7), (110, 74, 42)); d.rectangle(R(4, 7.2, 6.4, 8.8), (190, 40, 30)); d.rectangle(R(9.6, 7.2, 12, 8.8), (190, 40, 30)); d.rectangle(R(6.8, 7.4, 9.2, 12.4), (186, 150, 116))
    d = logo((61, 63, 143), "round")   # Adlith: a note of stone
    d.rectangle(R(6, 3.6, 7.4, 11.4), W); d.rectangle(R(11, 3, 12.4, 10.4), W); d.polygon(P((6, 3.6), (12.4, 2.6), (12.4, 5), (6, 6)), W); d.ellipse(R(3.6, 9.8, 7.4, 12.8), (255, 233, 168)); d.ellipse(R(8.6, 8.8, 12.4, 11.8), (255, 233, 168))
    d = logo((16, 60, 22))                                                      # Creeptive: a creeper that plays
    for box in ((3.5, 4, 6.5, 7), (9.5, 4, 12.5, 7), (6.5, 7, 9.5, 11), (5, 9, 7, 13), (9, 9, 11, 13)): d.rectangle(R(*box), (126, 230, 120))
    d = logo((4, 22, 28))                                                       # ViewSculk: a shrieking eye
    d.ellipse((8, 16, 56, 48), outline=(56, 224, 216), width=5); d.ellipse((24, 24, 40, 40), (56, 224, 216)); d.ellipse((29, 29, 35, 35), W)
    d = logo((243, 217, 164))                                                   # Hollowcrafters: a tube that glows
    d.rounded_rectangle(R(5, 2.5, 11, 11), 11, (91, 42, 30)); d.rounded_rectangle(R(6, 3.5, 10, 10), 7, (255, 196, 110)); d.rectangle(R(7.2, 5, 8.8, 9), (200, 70, 30)); d.rectangle(R(5, 11, 11, 12.6), (60, 28, 20))
    for x in (5.8, 7.6, 9.4): d.rectangle(R(x, 12.6, x + 0.8, 14.4), (60, 28, 20))
    d = logo((255, 122, 42))                                                    # Kenwoodland: a dark oak that sends
    d.polygon(P((8, 5), (12, 11), (4, 11)), (35, 38, 44)); d.rectangle(R(7.3, 11, 8.7, 14), (35, 38, 44)); d.arc(R(4.4, 2, 11.6, 9), 215, 325, W, 5); d.arc(R(2, -0.4, 14, 11.6), 222, 318, W, 5)
    d = logo((31, 31, 34))   # Icoal: a coal that glows
    d.polygon(P((4, 6), (8, 3.4), (12.4, 5.6), (13, 10.4), (8.6, 13), (3.6, 11)), (64, 64, 72)); d.line(P((5, 9.6), (7.6, 7.4), (9, 10), (12, 7.4)), (255, 92, 50), 5, joint="curve")
    d = logo((140, 74, 18), "round")   # Midlantern: a lantern
    d.rectangle(R(5, 5.4, 11, 13), (70, 74, 84)); d.rectangle(R(6, 6.6, 10, 11.8), (255, 206, 100)); d.arc(R(6, 2, 10, 7), 180, 360, W, 4)
    d = logo((106, 63, 160))   # Amethytron: a cluster of crystals
    for p, c in ((((8, 2), (10, 5), (9.4, 13), (6.6, 13), (6, 5)), (226, 196, 255)), (((3.4, 6), (5.4, 7.4), (6.4, 13), (4.4, 13)), (182, 136, 236)), (((12.6, 6), (10.6, 7.4), (9.6, 13), (11.6, 13)), (182, 136, 236))): d.polygon(P(*p), c)
    d = logo((176, 138, 46))   # Vibroblock: a dot and a dash
    d.ellipse(R(3, 6.4, 6.2, 9.6), K); d.rounded_rectangle(R(7.6, 6.4, 13.4, 9.6), 6, K)
    d = logo(W, "round")                                                        # Cactuscraft: a cactus as an antenna
    d.rounded_rectangle(R(6.8, 2.5, 9.2, 13.6), 5, (60, 122, 58)); d.line(P((4, 5), (4, 8.6), (7, 8.6)), (60, 122, 58), 7, joint="curve"); d.line(P((12, 4), (12, 7), (9, 7)), (60, 122, 58), 7, joint="curve")
    d = logo((22, 62, 108))                                                     # Skyhopper: a dish that catches a star
    d.pieslice(R(2, 3.5, 12, 13.5), 45, 225, W); d.line(P((7, 8.5), (10.5, 5)), W, 4); d.polygon(P((12, 1.6), (12.7, 3.3), (14.4, 4), (12.7, 4.7), (12, 6.4), (11.3, 4.7), (9.6, 4), (11.3, 3.3)), (255, 206, 48)); d.rectangle(R(5, 12.4, 9, 13.6), W)
    d = logo(W, "round")                                                        # Redstone Shack: a red ring with an R
    d.ellipse((7, 7, 56, 56), outline=(179, 38, 30), width=6); d.rectangle(R(5.6, 4.6, 7.4, 11.6), (179, 38, 30)); d.arc(R(5, 4.6, 10.8, 9), 270, 90, (179, 38, 30), 7); d.line(P((7.6, 8.4), (10.4, 11.4)), (179, 38, 30), 7)
    d = logo((206, 198, 172))                                                   # Tellystone: a sheet with holes and letters
    d.rectangle(R(3.5, 2.5, 12.5, 13.5), W)
    for y in (3.4, 5.8, 8.2, 10.6): d.ellipse(R(4.2, y, 5.6, y + 1.4), (142, 138, 124))
    for y, x in ((3.8, 11), (6.2, 9.6), (8.6, 11.4), (11, 8.4)): d.rectangle(R(6.6, y, x, y + 0.9), K)
    d = logo()                                                                  # Xerocks: a rock and its copy
    d.polygon(P((2, 9), (4.5, 3), (9, 3.5), (10.5, 9)), W); d.polygon(P((6, 14), (8.5, 7.6), (13, 8), (14.6, 14)), (255, 190, 180))
    d = logo()                                                                  # Quartztronics: a crystal between two waves
    d.polygon(P((8, 1.5), (10.6, 5), (10.6, 11), (8, 14.5), (5.4, 11), (5.4, 5)), W); d.polygon(P((8, 1.5), (10.6, 5), (8, 6.4), (5.4, 5)), (236, 200, 236)); d.polygon(P((8, 6.4), (10.6, 5), (10.6, 11), (8, 14.5)), (214, 168, 214))
    d.arc(R(0.5, 4, 5, 12), 100, 260, (244, 190, 90), 6); d.arc(R(11, 4, 15.5, 12), 280, 80, (244, 190, 90), 6)
    d = logo((110, 20, 35))                                                     # Netherelec: a flame that hears
    d.polygon(P((8, 2), (11.5, 7.5), (10.6, 12), (8, 14), (5.4, 12), (4.5, 7.5)), (255, 140, 60)); d.polygon(P((8, 6.5), (10, 10), (8, 13), (6, 10)), (255, 226, 140))
    d.arc(R(0.5, 3.5, 6, 12.5), 110, 250, W, 5); d.arc(R(10, 3.5, 15.5, 12.5), 290, 70, W, 5)
    d = logo((30, 30, 34))                                                      # Polarock: a photo with stripes
    d.rectangle(R(3, 2, 13, 14), W); d.rectangle(R(4.2, 3.2, 11.8, 10.4), (90, 160, 210)); d.polygon(P((4.2, 10.4), (7.4, 6), (9.4, 8.4), (10.4, 7.2), (11.8, 9), (11.8, 10.4)), (90, 100, 96))
    for i, c in enumerate(((226, 60, 48), (246, 200, 60), (90, 180, 80), (60, 130, 210))): d.rectangle(R(4.2 + i * 1.9, 11.6, 6.1 + i * 1.9, 12.8), c)
    d = logo((22, 26, 34))                                                      # Stony: a stone with a lens
    d.polygon(P((3, 6), (6, 2.5), (11, 2.5), (14, 6.5), (13, 12), (8, 14), (3.5, 12)), (150, 154, 162)); d.polygon(P((3, 6), (6, 2.5), (11, 2.5), (8, 6)), (196, 200, 208)); d.ellipse(R(5.4, 5.4, 11, 11), (30, 48, 96)); d.ellipse(R(6.6, 6.4, 8.2, 8), (190, 214, 240))
    d = logo((180, 84, 40), "round")                                            # Harrisite: a mast that sends
    d.polygon(P((8, 4), (11, 14), (5, 14)), W); d.polygon(P((8, 8), (9.3, 13), (6.7, 13)), (180, 84, 40)); d.arc(R(4, 1, 12, 8), 200, 340, W, 5)
    d = logo((40, 96, 108))                                                     # Hopperauge: an eye in a hopper
    d.polygon(P((2, 3), (14, 3), (12.5, 8), (10, 10.5), (10, 14), (6, 14), (6, 10.5), (3.5, 8)), (70, 74, 82)); d.ellipse(R(4.5, 3.6, 11.5, 9.4), W); d.ellipse(R(6.4, 4.6, 9.6, 8.4), (40, 150, 170)); d.ellipse(R(7.2, 5.6, 8.8, 7.4), K)
    d = logo((74, 78, 87), "round")                                             # Shurestone: a ribbed microphone
    d.rounded_rectangle(R(5, 2.5, 11, 10.5), 12, (222, 225, 232)); d.rectangle(R(7.6, 10.5, 8.4, 13), W); d.rectangle(R(5.5, 12.6, 10.5, 13.6), W)
    for x in (6, 7.4, 8.8, 10): d.line(P((x, 4), (x, 9)), (50, 53, 60), 2)
    d = logo((42, 63, 143), "round")                                            # Verbatlith: a disc in a stone
    d.ellipse(R(3, 3, 13, 13), (206, 214, 226)); d.pieslice(R(3, 3, 13, 13), 200, 250, (250, 220, 130)); d.pieslice(R(3, 3, 13, 13), 20, 70, (150, 190, 250)); d.ellipse(R(6.4, 6.4, 9.6, 9.6), (42, 63, 143)); d.ellipse(R(7.3, 7.3, 8.7, 8.7), W)
    d = logo((201, 168, 92))                                                    # Sandstone: layers with a face
    for y, c in ((3, (232, 206, 140)), (6.4, (176, 140, 70)), (9.8, (232, 206, 140))): d.rectangle(R(3, y, 13, y + 2.6), c)
    d.rectangle(R(5, 7, 6.6, 8.4), (90, 62, 24)); d.rectangle(R(9.4, 7, 11, 8.4), (90, 62, 24))
    d = logo((22, 24, 28))                                                      # Maxshell: a shell that bursts
    for x, y in ((8, 2), (13, 4.5), (14, 9), (11, 13.4), (5, 13.4), (2, 9), (3, 4.5)): d.line(P((8, 8.4), (x, y)), (232, 178, 58), 5)
    d.ellipse(R(5, 5.4, 11, 11.4), (240, 214, 140)); d.ellipse(R(6.6, 7, 9.4, 9.8), (22, 24, 28))
    d = logo((44, 110, 142))                                                    # Iomegalith: a standing stone on a slab
    d.polygon(P((6, 2.5), (10, 3.2), (10.6, 11), (5.4, 11)), (222, 230, 236)); d.polygon(P((8.4, 2.9), (10, 3.2), (10.6, 11), (8.6, 11)), (164, 180, 192)); d.rectangle(R(2.6, 11, 13.4, 13.6), W)
    d = logo((29, 63, 140))                                                     # Epstone: a sheet of dots out of a stone
    d.rectangle(R(4.6, 2, 11.4, 10), W); d.rectangle(R(2.4, 9.4, 13.6, 13.6), (150, 158, 172)); d.rectangle(R(2.4, 9.4, 13.6, 10.6), (196, 202, 212))
    for y in (3.4, 5.2, 7):
        for x in (5.8, 7.4, 9): d.ellipse(R(x, y, x + 1.1, y + 1.1), (29, 63, 140))
    d = logo()                                                                  # Microbloc: four blocks
    for x, y, c in ((2, 2, (126, 190, 80)), (8.5, 2, (150, 110, 72)), (2, 8.5, (142, 146, 152)), (8.5, 8.5, (92, 206, 220))): d.rectangle(R(x, y, x + 5.5, y + 5.5), c)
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
            *(f"skyhopper_{n}" for n in ("log_periodic", "quad", "helix", "dish")), "redstone_shack_telescope", "redstone_shack_rabbit_ears", "tellystone_33", "xerocks_telecopier", "quartztronics_tnc", "netherelec_sdr", "stony_studiocam", "stony_trinibrick", "harrisite_transmitter", "shurestone_55", "iomegalith_slab", "pickaxe_8591", "epstone_lx300")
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
    shaped("harrisite_transmitter", 1, "I3I", "QDR", "IAI")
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
    write(RES / "data/minecraft/tags/block/mineable/pickaxe.json", {"values": ["atrf:desk", "atrf:toshibamboo_425", "atrf:compick_prismario", "atrf:serial_port", "atrf:cobble_hub", "atrf:phone_jack", *(f"atrf:{name}" for name in gear)]})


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


cases(); boards(); disc(); disc("verbatlith_cdrw", (42, 63, 143), (-26, -10, 14)); monitor(); keyboard(); mouse()
laptop("toshibamboo_425", (84, 87, 94), (58, 60, 67), (208, 58, 46), (176, 180, 188), (92, 124, 172))
laptop("compick_prismario", (44, 48, 54), (74, 78, 84), (46, 160, 150), (214, 60, 50), (46, 140, 134))
desk(); parts(); drives(); port(); hub(); jack(); gear(); brands(); tab_logo(); flat(); data()
if len(sys.argv) > 1: font(sys.argv[1])
