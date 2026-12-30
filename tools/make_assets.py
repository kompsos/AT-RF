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
BLACK, STEEL, BLUE = (26, 27, 31), (174, 178, 184), (47, 95, 168)
SIDES = {"north": (0, 1), "south": (0, 1), "east": (2, 1), "west": (2, 1), "up": (0, 2), "down": (0, 2)}


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8", newline="\n")


def tint(c, d):
    return tuple(max(0, min(255, v + d)) for v in c)


class Atlas:
    """Packs one picture per cube face into one texture. Fine is the number of pixels per model unit."""

    def __init__(self, name, size, fine=1):
        self.name, self.size, self.fine = name, size, fine
        self.img = Image.new("RGBA", (size, size), CASE + (255,))
        self.x = self.y = self.row = 0
        self.rng = random.Random(433)
        self.elements = []

    def region(self, w, h):
        if self.x + w > self.size:
            self.x, self.y, self.row = 0, self.y + self.row, 0
        assert self.y + h <= self.size, "texture is full"
        at = (self.x, self.y)
        self.x += w
        self.row = max(self.row, h)
        return at

    def box(self, a, b, color=CASE, paint=None, skip=(), glow=False):
        faces = {}
        for side, (u, v) in SIDES.items():
            if side in skip:
                continue
            w, h = (max(1, int(-(-(b[i] - a[i]) * self.fine // 1))) for i in (u, v))
            x0, y0 = self.region(w, h)
            for y in range(h):
                for x in range(w):
                    d = self.rng.randint(-3, 3)
                    if h > 2 and not glow:
                        d += 10 if y == 0 else -12 if y == h - 1 else 0
                    self.img.putpixel((x0 + x, y0 + y), tint(color, d) + (255,))
            if paint and side in paint:
                put = lambda x, y, c: self.img.putpixel((x0 + x, y0 + y), c + (255,))
                paint[side](put, w, h)
            k = 16 / self.size
            faces[side] = {"uv": [x0 * k, y0 * k, (x0 + w) * k, (y0 + h) * k], "texture": "#all"}
        e = {"from": a, "to": b, "faces": faces}
        if glow:
            e["neoforge_data"] = {"block_light": 15, "sky_light": 15}
            e["shade"] = False
        self.elements.append(e)

    def save(self, **extra):
        self.save_texture()
        self.model(f"block/{self.name}", **extra)

    def model(self, name, shift=(0, 0, 0), **extra):
        tex = f"atrf:block/{self.name}"
        moved = [{**e, "from": [round(v + d, 3) for v, d in zip(e["from"], shift)],
                  "to": [round(v + d, 3) for v, d in zip(e["to"], shift)]} for e in self.elements]
        write(ASSETS / f"models/{name}.json", {"parent": "block/block", **extra, "textures": {"all": tex, "particle": tex}, "elements": moved})

    def save_texture(self):
        path = ASSETS / f"textures/block/{self.name}.png"
        path.parent.mkdir(parents=True, exist_ok=True)
        self.img.save(path)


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
    box([10.2, 0.5, 10.3], [13.6, 0.6, 10.9], (196, 198, 204), skip=("down",))
    box([10.1, 0.5, 11.4], [10.5, 1.3, 11.8], (240, 180, 41), skip=("down",))
    box([10.1, 0.5, 12.1], [10.5, 1.3, 12.5], (184, 58, 46), skip=("down",))


def flat_case():
    a = Atlas("dellslate_433d", 128, 2)

    def front(put, w, h):  # x runs from the badge on the left to the power button on the right
        for x in range(1, 5):
            for y in (2, 3): put(x, y, BLUE)
        put(2, 2, (120, 160, 220)); put(3, 3, (120, 160, 220))
        for x in range(1, 8): put(x, 6, SHADE)
        for x in range(10, 19): put(x, 0, SHADE); put(x, 3, SHADE)
        for x in range(11, 18): put(x, 1, BLACK); put(x, 2, DARK)
        put(17, 4, SHADE)
        for y in range(h): put(8, y, SHADE); put(20, y, SHADE)

    def back(put, w, h):  # com1 on the left, seen from behind
        for i in range(4):
            for dx in range(4): put(4 + i * 6 + dx, 4, STEEL if dx in (0, 3) else BLUE); put(4 + i * 6 + dx, 5, STEEL)
        for x in range(1, 9, 2): put(x, 1, DARK)
        for dx in (0, 1): put(20 + dx, 1, (79, 166, 106)); put(24 + dx, 1, (138, 95, 192))

    def side(put, w, h):
        for x in range(4, w - 4, 2):
            for y in (3, 5): put(x, y, SHADE)

    a.box([1, 0, 5], [15, 3.5, 5.5], paint={"north": front})
    a.box([1, 0, 15.5], [15, 3.5, 16], paint={"south": back})
    a.box([1, 0, 5.5], [1.5, 3.5, 15.5], paint={"west": side}, skip=("north", "south"))
    a.box([14.5, 0, 5.5], [15, 3.5, 15.5], paint={"east": side}, skip=("north", "south"))
    a.box([1.5, 0, 5.5], [14.5, 0.5, 15.5], INSIDE, skip=("north", "south", "east", "west"))
    cables_inside(a.box)
    a.save_texture()
    a.model("block/dellslate_433d_case")
    lid("dellslate_433d", CASE)
    live_item("dellslate_433d", "atrf:block/dellslate_433d", {"rotation": [30, 45, 0], "translation": [0, 3.5, 0], "scale": [0.68] * 3})


def lid(name, color, paint=None):
    """In a case that lies flat, also for towers."""
    b = Atlas(f"{name}_lid", 128, 2)

    def seams(put, w, h):
        if paint: paint(put, w, h)
        for x in range(4, w - 4): put(x, h - 3, tint(color, -31))

    b.box([1, 3.5, 5], [15, 4, 16], color, paint={"up": seams, "down": lambda put, w, h: [put(x, y, INSIDE) for x in range(2, w - 2) for y in range(2, h - 2)]})
    b.save()


def tower_case(name, color, front, lid_paint=None, side_paint=None):
    """The same case standing on its side. The front is painted eight pixels wide and twenty-eight high."""
    a = Atlas(name, 128, 2)

    def box(p, q, *args, **kw):  # Given for a case that lies flat.
        a.box([p[1] + 1, 15 - q[0], p[2]], [q[1] + 1, 15 - p[0], q[2]], *args, **kw)

    def back(put, w, h):  # Seen from behind, x runs from the lid on the right to the left. Matches the sockets.
        for y in (1, 3):
            for x in range(1, w - 1): put(x, y, DARK)
        for i in range(4):
            for y in range(4): put(2, 5 + i * 6 + y, STEEL); put(3, 5 + i * 6 + y, STEEL if y in (0, 3) else BLUE)
        for y in (0, 1): put(6, 24 + y, (79, 166, 106)); put(6, 20 + y, (138, 95, 192))

    shade = tint(color, -31)
    bottom = lambda put, w, h: [put(x, y, shade) for x in range(1, w - 1) for y in range(2, h - 2, 3)]
    a.box([1, 0, 5], [4.5, 14, 5.5], color, paint={"north": front})
    a.box([1, 0, 15.5], [4.5, 14, 16], color, paint={"south": back})
    a.box([1, 0, 5.5], [4.5, 0.5, 15.5], color, paint={"down": bottom}, skip=("north", "south"))
    a.box([1, 13.5, 5.5], [4.5, 14, 15.5], color, skip=("north", "south"))
    a.box([1, 0.5, 5.5], [1.5, 13.5, 15.5], color, paint={"east": lambda put, w, h: [put(x, y, INSIDE) for x in range(w) for y in range(h)], **({"west": side_paint} if side_paint else {})}, skip=("north", "south", "up", "down"))
    cables_inside(lambda p, q, *args, **kw: box(p, q, *args, skip=("west",)))
    a.save_texture()
    a.model(f"block/{name}_case")
    lid(name, color, lid_paint)
    live_item(name, f"atrf:block/{name}", {"rotation": [30, 45, 0], "translation": [3, 0.5, 0], "scale": [0.72] * 3})


def server_case(name, color, grille, badge):
    """A flat case on top of six drive bays, with fans below them. It is lifted ten units, see Chassis.LIFT."""
    a = Atlas(name, 256, 2)
    shade = tint(color, -31)

    def top(put, w, h):  # As on the flat case: badge on the left, drive in the middle, button on the right
        badge(put)
        for x in range(10, 19): put(x, 0, shade); put(x, 3, shade)
        for x in range(11, 18): put(x, 1, BLACK); put(x, 2, DARK)
        put(17, 4, shade)
        for x in range(w): put(x, h - 1, shade)

    def bottom(put, w, h):
        for y in range(1, h - 1):
            for x in range(2, w - 2):
                if (x + y) % 2: put(x, y, grille)
        for cx in (7, 20):
            for y in range(h):
                for x in range(w):
                    d = (x - cx) ** 2 + (y - 4.5) ** 2
                    if 10 < d < 18: put(x, y, shade)

    def back(put, w, h):
        for i in range(4):
            for dx in range(4): put(4 + i * 6 + dx, 4, STEEL if dx in (0, 3) else BLUE); put(4 + i * 6 + dx, 5, STEEL)
        for x in range(1, 9, 2): put(x, 1, DARK)
        for dx in (0, 1): put(20 + dx, 1, (79, 166, 106)); put(24 + dx, 1, (138, 95, 192))
        for x in range(w): put(x, 8, shade)
        for cx in (7, 20):
            for y in range(11, 25):
                for x in range(w):
                    d = (x - cx) ** 2 + (y - 17.5) ** 2
                    if d < 34: put(x, y, DARK if (x + y) % 2 or d > 26 else CHIP)

    def side(put, w, h):
        for x in range(3, w - 3, 2):
            for y in range(12, 20, 2): put(x, y, shade)
        for x in range(w): put(x, 8, shade)

    a.box([1, 9.5, 5], [15, 13.5, 5.5], color, paint={"north": top})
    a.box([1, 0, 5], [15, 5, 5.5], color, paint={"north": bottom})
    for x in (1, 14.3): a.box([x, 5, 5], [x + 0.7, 9.5, 5.5], color)
    a.box([1, 0, 15.5], [15, 13.5, 16], color, paint={"south": back})
    a.box([1, 0, 5.5], [1.5, 13.5, 15.5], color, paint={"west": side}, skip=("north", "south"))
    a.box([14.5, 0, 5.5], [15, 13.5, 15.5], color, paint={"east": side}, skip=("north", "south"))
    a.box([1.5, 0, 5.5], [14.5, 0.5, 15.5], color, skip=("north", "south", "east", "west"))
    a.box([1.5, 9.5, 5.5], [14.5, 10.5, 15.5], INSIDE, skip=("north", "south", "east", "west"))
    a.box([1.5, 4.7, 5.5], [14.5, 5, 9.7], (70, 72, 78), skip=("north", "south", "east", "west"))
    a.box([1.5, 5, 9.6], [14.5, 9.5, 9.7], (46, 60, 52), skip=("south", "east", "west", "up", "down"))
    for i in range(1, 6): a.box([1.7 + i * 2.1, 5, 5.2], [1.8 + i * 2.1, 9.5, 9.6], (96, 98, 104), skip=("up", "down", "south"))

    def fan(put, w, h):
        for y in range(h):
            for x in range(w):
                d = (x - w / 2 + 0.5) ** 2 + (y - h / 2 + 0.5) ** 2
                if d < 9: put(x, y, DARK if (x + y) % 2 else CHIP)
    for z in (5.8, 8.2): a.box([11, 10.5, z], [14, 12.8, z + 1], (58, 60, 66), paint={"north": fan, "south": fan, "up": lambda put, w, h: [put(x, 0, (90, 92, 98)) for x in range(w)]}, skip=("down",))
    a.box([10.1, 10.5, 11.4], [10.5, 11.3, 11.8], (240, 180, 41), skip=("down",))
    a.box([10.1, 10.5, 12.1], [10.5, 11.3, 12.5], (184, 58, 46), skip=("down",))
    a.save_texture()
    a.model(f"block/{name}_case")
    lid(name, color)
    live_item(name, f"atrf:block/{name}", {"rotation": [30, 45, 0], "translation": [0, 0.3, 0], "scale": [0.6] * 3})


def cases():
    flat_case()

    def pickaxe(put):
        for x, y in ((1, 3), (2, 2), (3, 2), (4, 3), (3, 3)): put(x, y, (40, 90, 180))
        for i in range(3): put(3 - i, 3 + i, (120, 84, 48))

    def flower(put):
        for x, y in ((2, 1), (4, 1), (1, 3), (5, 3), (2, 5), (4, 5), (3, 1), (3, 5), (1, 2), (5, 4), (1, 4), (5, 2)): put(x, y, (240, 186, 40))
        for x in (2, 3, 4):
            for y in (2, 3, 4): put(x, y, (96, 60, 30))

    server_case("netherserver_lc", (206, 204, 196), (120, 120, 118), pickaxe)
    server_case("ultra_petal", (112, 104, 150), (62, 56, 92), flower)
    white, black, pink = (232, 230, 222), (38, 37, 40), (222, 150, 160)

    def bay(put, x0, x1, y):  # Where the disc goes in
        for x in range(x0, x1): put(x, y, tint(white, -45)); put(x, y + 1, BLACK); put(x, y + 2, DARK); put(x, y + 3, tint(white, -45))

    def spots(places):
        def paint(put, w, h):
            for cx, cy, rx, ry in places:
                for y in range(h):
                    for x in range(w):
                        if ((x - cx) / rx) ** 2 + ((y - cy) / ry) ** 2 + ((x * 5 + y * 3) % 7) / 40 < 1: put(x, y, black)
        return paint

    def blockway(put, w, h):
        spots(((0, 9, 3, 3), (7, 20, 3, 4), (1, 27, 4, 2)))(put, w, h)
        bay(put, 0, 7, 3)
        for x in range(1, 6): put(x, 8, tint(white, -31))
        for x in (2, 3, 4): put(x, 23, pink)
        put(2, 22, black); put(4, 22, black)

    big_spots = spots(((6, 5, 5, 4), (20, 14, 6, 5), (24, 2, 3, 3), (9, 19, 4, 2)))
    tower_case("blockway_p5", white, blockway, big_spots, spots(((5, 6, 4, 4), (14, 18, 5, 6), (3, 24, 3, 2))))

    grey, wood, dark_wood, latch = (148, 151, 150), (158, 112, 54), (112, 76, 34), (214, 218, 222)

    def chestec(put, w, h):
        for y in range(h):
            for x in range(w):
                if y < 1 or y > h - 2 or 9 <= y <= 10: put(x, y, dark_wood)
                elif y > 10: put(x, y, wood if (y // 4) % 2 else tint(wood, -8))
        bay(put, 0, 7, 3)
        for x in (3, 4):
            for y in (9, 10, 11): put(x, y, latch)

    tower_case("chestec_pallet", grey, chestec, lambda put, w, h: [put(x, y, tint(grey, -22)) for x in range(5, w - 5) for y in (4, h - 7)])


def boards():
    """Drawn as large as they are, with the sockets where the slots are."""
    def board(name, color, line, heatsink, badge, tall_socket):
        a = Atlas(name, 128, 3)
        shift = (8 - 5.9, 8 - 0.9, 8 - 10.6)
        box = lambda p, q, *args, **kw: a.box([p[i] + shift[i] for i in range(3)], [q[i] + shift[i] for i in range(3)], *args, **kw)

        def traces(put, w, h):
            for y in range(h):
                for x in range(w):
                    if (x + y) % 9 == 0 and (x // 5 + y // 6) % 3 or x % 8 == 3 and (y // 7) % 2: put(x, y, line)
            for x, y in ((1, 1), (w - 2, 1), (1, h - 2), (w - 2, h - 2)): put(x, y, GOLD)
            for y, row in enumerate(badge):
                for x, c in enumerate(row):
                    if c != ".": put(w - 2 - len(row) + x, h - 13 + y, {"w": (236, 236, 236), "k": (24, 24, 26), "y": GOLD, "r": (204, 48, 42), "b": (60, 110, 200)}[c])

        box([1.6, 0.5, 5.7], [10.2, 0.9, 15.5], color, paint={"up": traces})
        socket = CREAM if not tall_socket else (206, 214, 222)
        box([6, 0.9, 6], [9.6, 1.1, 9.6], socket, skip=("down",), paint={"up": lambda put, w, h: [put(x, y, tint(socket, -60)) for x in range(1, w - 1) for y in range(1, h - 1) if x % 2 and y % 2]})
        for z in (6, 7.3, 8.6, 9.9): box([1.7, 0.9, z - 0.15], [5.7, 1.3, z + 0.65], CREAM if not tall_socket else (48, 48, 54), skip=("down",))
        for x in (2.9, 5.4, 7.9): box([x - 0.15, 0.9, 11], [x + 0.55, 1.3, 14.6], BROWN if not tall_socket else (238, 236, 228), skip=("down",))
        box([6.4, 0.9, 10.1], [7.9, 1.25, 10.8], heatsink, skip=("down",))
        box([8.6, 0.9, 10.1], [9.6, 1.2, 10.8], CHIP, skip=("down",))
        box([8.9, 0.9, 13.8], [9.9, 1.3, 14.8], STEEL, skip=("down",))
        for z in (11.4, 12.2, 13): box([9.3, 0.9, z], [9.7, 1.3, z + 0.4], (52, 70, 130), skip=("down",))
        a.save_texture()
        a.model(f"item/{name}", display={**big(1.35), "gui": {"rotation": [45, 25, 0], "scale": [1.35] * 3}})

    board("dellslate_d433", GREEN, (74, 158, 96), CHIP, ["bbb", "b.b", "bbb"], False)
    board("blockway_b5", (196, 178, 128), (170, 150, 100), CHIP, ["wkw", "kkw", "wwk"], True)
    board("gigablock_ga486", (34, 84, 170), (72, 124, 208), (212, 140, 40), ["yyy", "y..", "y.y", "yyy"], False)
    board("pickaxe_d5", (28, 92, 70), (56, 140, 108), (190, 194, 200), ["bbb", ".b.", ".b."], True)
    board("sunflower_u2", (84, 70, 130), (124, 108, 176), (222, 178, 60), ["y.y", ".k.", "y.y"], True)
    board("minestar_ms5", (150, 34, 34), (190, 66, 58), (30, 30, 34), ["k..k", ".kk.", "kkkk", "k..k"], True)


def disc():
    a = Atlas("minestone_disc", 64, 4)

    def top(put, w, h):
        for y in range(h):
            for x in range(w): put(x, y, (120, 200, 90) if (x * 3 + y) % 11 else (150, 220, 120))

    rows = ((-1.8, 1.1), (-1.45, 1.45), (-0.9, 1.8), (0.9, 1.45), (1.45, 1.1), (1.8, 0))
    shine = (206, 214, 226)

    def rim(put, w, h):
        for x in range(w):
            for y in range(h): put(x, y, ((226, 214, 236), (206, 226, 236), (214, 236, 216))[(x + y) // 3 % 3])

    for (z0, half), (z1, _) in zip(rows, rows[1:]):
        a.box([8 - half, 7.92, 8 + z0], [8 + half, 8.08, 8 + z1], shine, paint={"up": rim, "down": rim})
    a.box([7.1, 8.08, 7.1], [8.9, 8.1, 8.9], (120, 200, 90), paint={"up": top}, skip=("down",))
    a.box([7.8, 8.1, 7.8], [8.2, 8.12, 8.2], (40, 42, 48), skip=("down",))
    a.save_texture()
    a.model("item/minestone_disc", display={**big(3.4), "gui": {"rotation": [60, 20, 0], "scale": [3.7] * 3}})


def monitor():
    a = Atlas("viewsculk_14", 64)

    def glass(put, w, h):
        for y in range(2, 9):
            for x in range(1, 11): put(x, y, (34, 40, 40) if (x + y) % 7 else (46, 54, 54))

    def badge(put, w, h):
        put(1, 1, (20, 120, 130)); put(2, 1, (41, 223, 235))

    def vents(put, w, h):
        for y in (1, 3):
            for x in range(1, w - 1): put(x, y, DARK)

    a.box([4, 0, 8], [12, 1, 14], SHADE)
    a.box([2, 1, 6], [14, 12, 10], paint={"north": glass})
    a.box([2, 10, 5.4], [14, 12, 6], skip=("south",))
    a.box([2, 1, 5.4], [14, 3, 6], skip=("south",), paint={"north": badge})
    a.box([2, 3, 5.4], [3, 10, 6], skip=("south", "up", "down"))
    a.box([13, 3, 5.4], [14, 10, 6], skip=("south", "up", "down"))
    a.box([3, 2, 10], [13, 11, 15], (190, 187, 171), paint={"up": vents, "south": vents}, skip=("north",))
    a.save()
    a.model("item/viewsculk_14", (0, 2, -2), display={
        "gui": {"rotation": [30, 45, 0], "scale": [0.68] * 3},
        "firstperson_righthand": {"rotation": [0, 225, 0], "scale": [0.4] * 3}})


def keyboard():
    a = Atlas("dellslate_keyboard", 32)

    def keys(put, w, h):
        for y in range(h):
            for x in range(w): put(x, y, (226, 223, 208) if (x + y) % 2 else (214, 211, 196))
        for x in range(3, 7): put(x, h - 1, (232, 229, 214))
        put(0, 0, (150, 148, 138)); put(w - 1, 1, (150, 148, 138)); put(w - 1, 2, (150, 148, 138))

    a.box([4.5, 0, 0.2], [15, 1, 4])
    a.box([5, 1, 0.6], [14.5, 1.4, 3.6], (190, 187, 171), skip=("down",), paint={"up": keys})
    a.save()
    a.model("item/dellslate_keyboard", (-1.75, 7.3, 5.9), display={**big(1.05), "gui": {"rotation": [45, 25, 0], "scale": [1.15] * 3}})


def mouse():
    a = Atlas("dellslate_mouse", 32, 2)

    def buttons(put, w, h):
        for y in range(h // 2, h):
            put(w // 2 - 1, y, SHADE)
        for x in range(w): put(x, h // 2 - 1, SHADE)

    a.box([1.3, 0, 1], [3.1, 0.8, 3.8])
    a.box([1.4, 0.8, 1.2], [3, 1.1, 3.5], (214, 211, 196), skip=("down",), paint={"up": buttons})
    a.save()
    a.model("item/dellslate_mouse", (5.8, 7.4, 5.6), display={**big(3.6), "gui": {"rotation": [40, 25, 0], "scale": [4] * 3}})


def laptop(name, GREY, GREY_SHADE, KEY, NUB, LOGO):
    """Drawn shut and the right way up. The bottom is open where the parts go."""
    H = 2.8
    a = Atlas(f"{name}", 128, 2)

    def deck(put, w, h):  # Seen from the front, x runs right to left. Rows count from the front edge.
        for x in range(w):
            for y in range(8, 17):
                if 1 < x < w - 2: put(x, y, (40, 42, 47))
        for y in range(8, 17):
            for x in range(2, w - 2):
                if y % 2 == 0 or y == 8: put(x, y, KEY if (x + y // 2) % 2 else tint(KEY, 14))
        for x in range(9, 19): put(x, 8, (74, 76, 84))
        put(w // 2, 12, NUB)
        for x in range(10, 14): put(x, 5, (112, 116, 124)); put(x + 4, 5, (98, 102, 110))
        for x in range(9, 25, 1): put(x, 19, GREY_SHADE if x % 2 else GREY)

    def back(put, w, h):  # com1 on the left, seen from behind
        for x0, n, c in ((3, 3, BLUE), (8, 3, BLUE), (13, 4, (47, 95, 168)), (20, 2, (138, 95, 192))):
            for x in range(n): put(x0 + 1 + x, 1, c if x % 2 else STEEL)

    def front(put, w, h):
        for x in range(2, 9): put(x, 1, GREY_SHADE)

    def side(put, w, h):
        for x in range(5, 13, 2): put(x, 1, GREY_SHADE)

    def drive(put, w, h):  # The slit for discs, in the right side
        for x in range(7, 16): put(x, 0, GREY_SHADE); put(x, 1, BLACK); put(x, 2, GREY_SHADE)

    a.box([1, 1.6, 2], [15, 1.8, 12.6], GREY, paint={"up": deck})
    a.box([1, 0, 2], [15, 1.6, 2.6], GREY, paint={"north": front})
    a.box([1, 0, 12.2], [15, 1.6, 12.6], GREY, paint={"south": back})
    a.box([1, 0, 2.6], [2, 1.6, 12.2], GREY, paint={"west": drive}, skip=("north", "south"))
    a.box([14, 0, 2.6], [15, 1.6, 12.2], GREY, paint={"east": side}, skip=("north", "south"))

    def under(p, q, color, **kw):
        """A box given for the laptop upside down."""
        a.box([16 - q[0], round(H - q[1], 3), p[2]], [16 - p[0], round(H - p[1], 3), q[2]], color, **kw)

    def traces(put, w, h):
        for y in range(h):
            for x in range(w):
                if (x * 3 + y * 5) % 7 == 0: put(x, y, (74, 158, 96))

    under([2, 1.2, 6], [14, 2.8, 6.6], GREY)
    under([2, 1.2, 2.6], [8.4, 2.8, 6], GREY)
    under([8.4, 1.2, 2.6], [14, 1.4, 6], (40, 42, 47))
    under([13.95, 1.2, 2.6], [14.2, 1.4, 6], (40, 42, 47))
    under([2, 1.2, 6.6], [14, 1.3, 12.2], GREEN, paint={"down": traces})
    for z in (7.3, 9.7):
        under([2.3, 1.3, z - 0.1], [2.8, 2, z + 1.7], CREAM)
    under([7.2, 1.3, 8], [9, 1.6, 9.8], (92, 86, 98), paint={"down": label((150, 152, 158), (92, 86, 98))})
    under([7.3, 1.3, 10.5], [8.7, 1.5, 11.7], CHIP)
    under([9.4, 1.3, 7.2], [9.9, 1.9, 11.4], CHIP)
    for x, z in ((2, 3), (7.4, 3)): under([x + 0.2, 2.8, z - 0.2], [x + 1, 2.9, z + 0.6], CHIP)
    a.save_texture()
    a.model(f"block/{name}_base")

    s = Atlas(f"{name}_screen", 128, 2)

    def cover(put, w, h):
        for x in range(w):
            put(x, 2, GREY_SHADE)
        for i, x in enumerate(range(10, 18)): put(x, 9, LOGO if i % 2 else tint(LOGO, -36))

    def glass(put, w, h):
        for y in range(h):
            for x in range(w): put(x, y, (30, 34, 38) if (x + y) % 9 else (40, 45, 50))

    s.box([1, 2, 2], [15, 2.8, 12.4], GREY, paint={"up": cover})
    s.box([2.2, 1.99, 3.2], [13.8, 2, 10.6], (30, 34, 38), skip=("up", "north", "south", "east", "west"), paint={"down": glass})
    s.box([1, 1.8, 2], [15, 2, 3.2], GREY, skip=("up",))
    s.box([1, 1.8, 10.6], [15, 2, 12.4], GREY, skip=("up",))
    s.box([1, 1.8, 3.2], [2.2, 2, 10.6], GREY, skip=("up", "north", "south"))
    s.box([13.8, 1.8, 3.2], [15, 2, 10.6], GREY, skip=("up", "north", "south"))
    s.save_texture()
    s.model(f"block/{name}_screen")

    c = Atlas(f"{name}_cover", 64, 2)

    def ribs(put, w, h):
        for y in range(4, h - 1, 2):
            for x in range(4, w - 4): put(x, y, GREY_SHADE)

    c.box([2.02, 2.5, 6.62], [13.98, 2.8, 12.18], tint(GREY, 8), paint={"up": ribs, "down": lambda put, w, h: [put(x, y, (150, 154, 160)) for x in range(1, w - 1) for y in range(1, h - 1)]})
    c.save_texture()
    c.model(f"block/{name}_cover")

    live_item(name, f"atrf:block/{name}", {"rotation": [25, 35, 0], "translation": [0, 0.5, 0], "scale": [0.72] * 3})
    write(ASSETS / f"models/block/{name}.json", {"textures": {"particle": f"atrf:block/{name}"}})
    write(ASSETS / f"blockstates/{name}.json", {"variants": {"": {"model": f"atrf:block/{name}"}}})


def desk():
    parts = []
    for model, when in (*((f"{c}_case", {"case": "true", "chassis": c}) for c in ("dellslate_433d", "blockway_p5", "chestec_pallet", "netherserver_lc", "ultra_petal")),
                        ("dellslate_keyboard", {"keyboard": "true"}), ("dellslate_mouse", {"mouse": "true"})):
        for f, y in FACINGS:
            parts.append({"when": {"facing": f, **when}, "apply": {"model": f"atrf:block/{model}", **({"y": y} if y else {})}})
    write(ASSETS / "blockstates/desk.json", {"multipart": parts})


def part(name, size, scale, draw):
    """A part in the middle of its space. Draw gets a function that adds boxes measured from the corner of the part."""
    a = Atlas(name, 64, 4)
    o = [8 - v / 2 for v in size]
    draw(lambda p, q, *args, **kw: a.box([o[i] + p[i] for i in range(3)], [o[i] + q[i] for i in range(3)], *args, **kw))
    a.save_texture()
    a.model(f"item/{name}", display=big(scale))


def label(color, text=(60, 60, 66)):
    def paint(put, w, h):
        for y in range(h // 5, h - h // 5):
            for x in range(w // 6, w - w // 6): put(x, y, color)
        for y in range(h // 5 + 2, h - h // 5 - 1, 2):
            for x in range(w // 6 + 1, w - w // 4 - (y % 3)): put(x, y, text)
    return paint


def parts():
    def cpu(color, fins):
        def draw(box):
            def pins(put, w, h):
                for x in range(1, w, 2):
                    for y in range(1, h, 2): put(x, y, GOLD)
            box([0, 0, 0], [3.2, 0.5, 3.2], color, paint={"down": pins})
            if not fins:
                box([0.5, 0.5, 0.5], [2.7, 0.65, 2.7], (150, 152, 158), skip=("down",), paint={"up": label((200, 202, 206), color)})
            for i in range(fins): box([0.2, 0.5, 0.15 + i * 2.9 / fins], [3, 1.6, 0.15 + i * 2.9 / fins + 0.3], (176, 180, 188), skip=("down",))
        return draw

    part("inblock_i486dx_33", (3.2, 1.6, 3.2), 3.6, cpu((92, 86, 98), 0))
    part("inblock_i486dx2_66", (3.2, 1.6, 3.2), 3.6, cpu((60, 120, 200), 4))
    part("ocs_shard_dx4_100", (3.2, 1.6, 3.2), 3.6, cpu((59, 42, 84), 6))

    part("inblock_pentablock_75", (3.2, 1.6, 3.2), 3.6, cpu((150, 134, 96), 5))
    part("inblock_pentablock_133", (3.2, 1.6, 3.2), 3.6, cpu((60, 120, 200), 7))
    part("ocs_obelisk_100", (3.2, 1.6, 3.2), 3.6, cpu((38, 28, 60), 5))

    part("inblock_pentablock_pro_200", (3.2, 1.6, 3.2), 3.6, cpu((196, 170, 96), 8))
    part("ocs_obelisk_mp_266", (3.2, 1.6, 3.2), 3.6, cpu((24, 20, 36), 9))

    def ram(color, chips):
        def draw(box):
            box([0, 0.2, 0.12], [3.8, 1.8, 0.32], color)
            box([0.15, 0, 0.14], [3.65, 0.2, 0.3], GOLD)
            for side in ((0, 0.12), (0.32, 0.44)):
                for i in range(chips): box([0.25 + i * 3.4 / chips, 0.6, side[0]], [0.25 + (i + 0.75) * 3.4 / chips, 1.5, side[1]], CHIP)
        return draw

    part("kingstone_16", (3.8, 1.8, 0.5), 3.4, ram((176, 52, 40), 3))
    part("kingstone_32", (3.8, 1.8, 0.5), 3.4, ram((176, 52, 40), 5))
    part("minecron_64", (3.8, 1.8, 0.5), 3.4, ram((52, 104, 186), 6))

    part("kingstone_ecc_128", (3.8, 1.8, 0.5), 3.4, ram((150, 30, 60), 9))

    def disk(color):
        def draw(box):
            box([0, 0.25, 0], [3.4, 1.4, 4.4], (150, 154, 160), paint={"up": label(color)})
            box([0.2, 0, 0.3], [3.2, 0.25, 4.1], GREEN)
            box([0.6, 0.1, 4.2], [2.6, 0.5, 4.4], CHIP)
        return draw

    part("seagravel_rock_40", (3.4, 1.4, 4.4), 3, disk((206, 204, 196)))
    part("western_diggital_cavern_80", (3.4, 1.4, 4.4), 3, disk((90, 160, 210)))
    part("seagravel_boulder_170", (3.4, 1.4, 4.4), 3, disk((214, 170, 90)))

    part("western_diggital_quarry_500", (3.4, 1.4, 4.4), 3, disk((60, 100, 190)))

    def card(color, chips, socket):
        def draw(box):
            box([0.12, 0.3, 0], [0.28, 2.3, 4.2], color)
            box([0.14, 0, 0.4], [0.26, 0.3, 3], GOLD)
            for i, (z, y, s) in enumerate(chips): box([0.28, y, z], [0.4, y + s, z + s], CHIP)
            box([0, 0.2, 4.2], [0.4, 2.5, 4.3], STEEL)
            box([0, 1.6, 4.3], [0.4, 2.3, 5.1], socket)
        return draw

    part("ocs_flint_mga", (0.4, 2.5, 4.5), 3, card((150, 118, 60), [(0.5, 1.4, 0.6), (1.4, 1.4, 0.6), (2.3, 1.4, 0.6), (0.9, 0.5, 0.6)], (90, 92, 100)))
    part("ocs_basalt_vga", (0.4, 2.5, 4.5), 3, card((78, 54, 120), [(0.6, 0.7, 1.2), (2.3, 1.5, 0.5), (3.1, 1.5, 0.5), (2.3, 0.7, 0.5), (3.1, 0.7, 0.5)], BLUE))

    part("mvidibloc_prism_2m", (0.4, 2.5, 4.5), 3, card((40, 120, 60), [(0.5, 0.6, 1.4), (2.2, 1.5, 0.6), (3, 1.5, 0.6), (2.2, 0.6, 0.6), (3, 0.6, 0.6)], (90, 92, 100)))

    part("ocs_obsidian_3d", (0.4, 2.5, 4.5), 3, card((34, 28, 48), [(0.5, 0.6, 1.5), (2.3, 1.5, 0.6), (3.1, 1.5, 0.6), (2.3, 0.6, 0.6), (3.1, 0.6, 0.6)], (90, 92, 100)))
    part("mvidibloc_rivet", (0.4, 2.5, 4.5), 3, card((30, 96, 52), [(0.4, 0.5, 1.7), (2.3, 1.7, 0.45), (2.9, 1.7, 0.45), (3.5, 1.7, 0.45), (2.3, 0.5, 0.45), (2.9, 0.5, 0.45), (3.5, 0.5, 0.45)], GOLD))

    def supply(box, body=(164, 167, 173), sticker=(240, 226, 150)):
        def fan(put, w, h):
            for y in range(1, h - 1):
                for x in range(3, w - 3):
                    if (x - w / 2) ** 2 + (y - h / 2) ** 2 < 22: put(x, y, DARK if (x + y) % 2 else CHIP)
        box([0, 0, 0], [3.9, 2.9, 4.4], body, paint={"up": label(sticker), "north": fan, "south": fan})

    part("dellslate_145w", (3.9, 2.9, 4.4), 2.6, supply)
    part("blockway_200w", (3.9, 2.9, 4.4), 2.6, lambda box: supply(box, (222, 220, 212), (60, 60, 64)))
    part("redsonic_150w", (3.9, 2.9, 4.4), 2.6, lambda box: supply(box, (122, 30, 30), (232, 226, 214)))
    part("enerminer_250w", (3.9, 2.9, 4.4), 2.6, lambda box: supply(box, (56, 58, 64), (226, 178, 56)))

    part("pickaxe_350w", (3.9, 2.9, 4.4), 2.6, lambda box: supply(box, (150, 156, 166), (70, 120, 200)))
    part("sunflower_380w", (3.9, 2.9, 4.4), 2.6, lambda box: supply(box, (96, 88, 134), (240, 186, 40)))

    # The small parts of laptops
    def slim(color, chips):
        def draw(box):
            box([0, 0.1, 0], [3.6, 0.25, 1.4], color)
            box([0.1, 0.12, 1.4], [3.5, 0.23, 1.6], GOLD)
            for i in range(chips): box([0.2 + i * 3.3 / chips, 0.25, 0.3], [0.2 + (i + 0.75) * 3.3 / chips, 0.4, 1.1], CHIP)
        return draw

    part("kingstone_slim_16", (3.6, 0.4, 1.6), 3.6, slim((176, 52, 40), 3))
    part("minecron_slim_32", (3.6, 0.4, 1.6), 3.6, slim((52, 104, 186), 4))

    def small_disk(color):
        def draw(box):
            box([0, 0.2, 0], [3.2, 0.9, 4.4], (150, 154, 160), paint={"up": label(color)})
            box([0.15, 0, 0.2], [3.05, 0.2, 4.2], GREEN)
            box([0.6, 0.1, 4.2], [2.6, 0.5, 4.4], CHIP)
        return draw

    part("seagravel_pebble_40", (3.2, 0.9, 4.4), 3, small_disk((206, 204, 196)))
    part("western_diggital_burrow_120", (3.2, 0.9, 4.4), 3, small_disk((90, 160, 210)))

    def battery(box, body=(58, 60, 67), sticker=(188, 62, 48)):
        box([0, 0, 0], [5.8, 1.4, 3.4], body, paint={"up": label(sticker, (236, 226, 206))})
        for i in range(3): box([1.6 + i, 0.3, 3.4], [2.1 + i, 0.8, 3.42], GOLD)

    part("toshibamboo_pa24", (5.8, 1.4, 3.4), 2.4, battery)
    part("compick_cell_60", (5.8, 1.4, 3.4), 2.4, lambda box: battery(box, (32, 40, 48), (46, 140, 134)))


def port():
    for name, lamp in (("serial_port", (36, 64, 26)), ("serial_port_on", (157, 255, 90))):
        a = Atlas(name, 32)

        def top(put, w, h):
            for x, y in ((0, 0), (7, 0), (0, 7), (7, 7)): put(x, y, STEEL)

        a.box([4, 0, 4], [12, 2, 12], (74, 78, 84), paint={"up": top})

        def pins(put, w, h):
            for x in range(1, w - 1): put(x, 1, BLUE if x % 2 else (220, 224, 230))

        a.box([5.5, 2, 6.5], [10.5, 3, 9.5], STEEL, paint={"up": pins}, skip=("down",))
        a.box([7.5, 2, 10.4], [8.5, 2.4, 11.4], lamp, skip=("down",), glow=name.endswith("on"))
        a.save()
    turn = {"up": {}, "down": {"x": 180}, "north": {"x": 90}, "south": {"x": 90, "y": 180},
            "east": {"x": 90, "y": 90}, "west": {"x": 90, "y": 270}}
    write(ASSETS / "blockstates/serial_port.json", {"variants": {
        f"facing={f},power={p}": {"model": "atrf:block/serial_port" + ("_on" if p else ""), **t}
        for f, t in turn.items() for p in range(16)}})
    write(ASSETS / "models/item/serial_port.json", {
        "parent": "atrf:block/serial_port",
        "display": {"gui": {"rotation": [30, 225, 0], "translation": [0, 4, 0], "scale": [1, 1, 1]}}})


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
    Image.new("RGBA", (4, 4), (255, 255, 255, 255)).save(ASSETS / "textures/white.png")


def data():
    # The desk block drops its pieces by itself, see DeskBlock.getDrops.
    write(DATA / "loot_table/blocks/serial_port.json", {"type": "minecraft:block", "pools": [{
        "rolls": 1, "entries": [{"type": "minecraft:item", "name": "atrf:serial_port"}], "conditions": [{"condition": "minecraft:survives_explosion"}]}]})

    known = {"I": "#c:ingots/iron", "G": "#c:glass_blocks", "R": "#c:dusts/redstone", "Q": "#c:gems/quartz", "N": "#c:nuggets/iron",
             "O": "#c:ingots/gold", "C": "#c:ingots/copper", "S": "#c:strings", "P": "#minecraft:planks", "B": "minecraft:stone_button",
             "T": "minecraft:stone", "D": "#c:gems/diamond", "L": "#c:gems/lapis", "M": "minecraft:comparator", "Y": "#c:dyes/green",
             "K": "minecraft:obsidian", "E": "#c:dyes/red", "U": "#c:dyes/blue", "W": "#c:dyes/white", "V": "minecraft:basalt",
             "F": "minecraft:flint", "A": "minecraft:amethyst_shard", "X": "minecraft:gravel", "H": "#c:rods/wooden", "Z": "minecraft:redstone_torch", "J": "#c:chests/wooden"}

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
    shaped("compick_prismario", 1, "IGI", "RMR", "ILI")
    shaped("compick_cell_60", 1, "ICI", "RUR", "III")
    shaped("toshibamboo_425", 1, "IGI", "RMR", "IBI")
    shaped("kingstone_slim_16", 1, "QE", "OO")
    shaped("minecron_slim_32", 1, "QU", "OO")
    shaped("seagravel_pebble_40", 1, "II", "XR", "II")
    shaped("western_diggital_burrow_120", 1, "II", "LR", "II")
    shaped("toshibamboo_pa24", 1, "ICI", "RRR", "III")
    write(RES / "data/minecraft/tags/block/mineable/pickaxe.json", {"values": ["atrf:desk", "atrf:toshibamboo_425", "atrf:compick_prismario", "atrf:serial_port"]})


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


cases(); boards(); disc(); monitor(); keyboard(); mouse()
laptop("toshibamboo_425", (84, 87, 94), (62, 64, 71), (52, 54, 60), (208, 58, 46), (176, 180, 188))
laptop("compick_prismario", (44, 48, 54), (30, 33, 38), (70, 74, 80), (46, 160, 150), (214, 60, 50))
desk(); parts(); port(); flat(); data()
if len(sys.argv) > 1: font(sys.argv[1])
