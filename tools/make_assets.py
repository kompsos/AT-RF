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
    """Packs one picture per cube face into one texture, one pixel per model unit."""

    def __init__(self, name, size):
        self.name, self.size = name, size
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
            w, h = (max(1, int(-(-(b[i] - a[i]) // 1))) for i in (u, v))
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
        path = ASSETS / f"textures/block/{self.name}.png"
        path.parent.mkdir(parents=True, exist_ok=True)
        self.img.save(path)
        tex = f"atrf:block/{self.name}"
        write(ASSETS / f"models/block/{self.name}.json",
              {"parent": "block/block", **extra, "textures": {"all": tex, "particle": tex}, "elements": self.elements})


def computer():
    a = Atlas("dellslate_433d", 64)

    def front(put, w, h):  # x runs from the badge on the left to the power button on the right
        for x in (0, 1): put(x, 1, BLUE)
        for x in range(0, 4): put(x, 3, SHADE)
        for x in range(5, 10): put(x, 0, SHADE); put(x, 1, BLACK)
        put(8, 2, SHADE)
        for x in range(6, 9): put(x, 2, DARK)
        for y in range(h): put(4, y, SHADE)

    def back(put, w, h):  # com1 on the left, seen from behind
        for i in range(4):
            for dx in (0, 1): put(2 + i * 3 + dx, 2, STEEL if dx else BLUE)
        for x in range(1, 5): put(x, 0, DARK)
        for x in range(9, 13): put(x, 0, SHADE)

    def side(put, w, h):
        for x in range(2, w - 2, 2): put(x, 2, SHADE)

    a.box([1, 0, 5], [15, 4, 16], paint={"north": front, "south": back, "east": side, "west": side})
    a.box([4, 4, 8], [12, 5, 14], SHADE)

    def glass(put, w, h):
        for y in range(2, 9):
            for x in range(1, 11): put(x, y, (34, 40, 40) if (x + y) % 7 else (46, 54, 54))

    a.box([2, 5, 6], [14, 16, 10], paint={"north": glass})
    a.box([2, 14, 5.4], [14, 16, 6], skip=("south",))

    def badge(put, w, h):
        put(1, 1, BLUE); put(2, 1, BLUE)

    a.box([2, 5, 5.4], [14, 7, 6], skip=("south",), paint={"north": badge})
    a.box([2, 7, 5.4], [3, 14, 6], skip=("south", "up", "down"))
    a.box([13, 7, 5.4], [14, 14, 6], skip=("south", "up", "down"))

    def vents(put, w, h):
        for y in (1, 3):
            for x in range(1, w - 1): put(x, y, DARK)

    a.box([3, 6, 10], [13, 15, 15], (190, 187, 171), paint={"up": vents, "south": vents}, skip=("north",))
    a.box([2, 0, 0], [14, 1, 4])

    def keys(put, w, h):
        for y in range(h):
            for x in range(w):
                put(x, y, (226, 223, 208) if (x + y) % 2 else (214, 211, 196))
        for x in range(3, 8): put(x, h - 1, (232, 229, 214))
        put(0, 0, (150, 148, 138)); put(w - 1, 1, (150, 148, 138)); put(w - 1, 2, (150, 148, 138))

    a.box([2.5, 1, 0.5], [13.5, 1.4, 3.5], (190, 187, 171), skip=("down",), paint={"up": keys})
    a.save(display={
        "gui": {"rotation": [30, 45, 0], "translation": [0, 0, 0], "scale": [0.625] * 3},
        "firstperson_righthand": {"rotation": [0, 225, 0], "scale": [0.4] * 3},
    })
    write(ASSETS / "blockstates/dellslate_433d.json", {"variants": {
        f"facing={f}": {"model": "atrf:block/dellslate_433d", **({"y": y} if y else {})}
        for f, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270))}})
    write(ASSETS / "models/item/dellslate_433d.json", {"parent": "atrf:block/dellslate_433d"})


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


def cable():
    rows = ["................",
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
    pal = {"s": STEEL, "b": BLUE, "d": (92, 94, 102), "k": (52, 53, 60)}
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, r in enumerate(rows):
        for x, c in enumerate(r):
            if c in pal: img.putpixel((x, y), pal[c] + (255,))
    path = ASSETS / "textures/item/serial_cable.png"
    path.parent.mkdir(parents=True, exist_ok=True)
    img.save(path)
    write(ASSETS / "models/item/serial_cable.json", {"parent": "item/generated", "textures": {"layer0": "atrf:item/serial_cable"}})
    Image.new("RGBA", (4, 4), (255, 255, 255, 255)).save(ASSETS / "textures/white.png")


def data():
    for name in ("dellslate_433d", "serial_port"):
        entry = {"type": "minecraft:item", "name": f"atrf:{name}"}
        if name == "dellslate_433d":  # the disk stays inside the computer
            entry["functions"] = [{"function": "minecraft:copy_components", "source": "block_entity", "include": ["atrf:disk"]}]
        write(DATA / f"loot_table/blocks/{name}.json", {"type": "minecraft:block", "pools": [{
            "rolls": 1, "entries": [entry], "conditions": [{"condition": "minecraft:survives_explosion"}]}]})

    def shaped(name, count, pattern, **key):
        write(DATA / f"recipe/{name}.json", {
            "type": "minecraft:crafting_shaped", "category": "redstone", "pattern": pattern,
            "key": {k: ({"tag": v[1:]} if v[0] == "#" else {"item": v}) for k, v in key.items()},
            "result": {"id": f"atrf:{name}", "count": count}})

    shaped("dellslate_433d", 1, ["IGI", "RCR", "IQI"], I="#c:ingots/iron", G="#c:glass_blocks", R="#c:dusts/redstone",
           C="minecraft:comparator", Q="#c:gems/quartz")
    shaped("serial_port", 2, [" N ", "NRN", "SSS"], N="#c:nuggets/iron", R="#c:dusts/redstone", S="minecraft:stone")
    shaped("serial_cable", 2, ["NSN", "CCC", "NSN"], N="#c:nuggets/iron", S="#c:strings", C="#c:ingots/copper")
    write(RES / "data/minecraft/tags/block/mineable/pickaxe.json", {"values": ["atrf:dellslate_433d", "atrf:serial_port"]})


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


computer(); port(); cable(); data()
if len(sys.argv) > 1: font(sys.argv[1])
