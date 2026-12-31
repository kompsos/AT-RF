"""Writes the floor that all Ponder scenes stand on. Everything else in a scene is placed by the code in client/ponder."""
import gzip
import struct
from pathlib import Path

SIZE = 9
OUT = Path(__file__).parent.parent / 'src/main/resources/assets/atrf/ponder/floor.nbt'


def text(s):
    return struct.pack('>H', len(s)) + s.encode()


def tag(kind, name, body):
    return bytes([kind]) + text(name) + body


def ints(values):
    return bytes([3]) + struct.pack('>i', len(values)) + b''.join(struct.pack('>i', v) for v in values)


def compounds(items):
    return bytes([10]) + struct.pack('>i', len(items)) + b''.join(i + b'\0' for i in items)


palette = [tag(8, 'Name', text(name)) for name in ('minecraft:white_concrete', 'minecraft:light_gray_concrete')]
blocks = [tag(9, 'pos', ints([x, 0, z])) + tag(3, 'state', struct.pack('>i', (x + z) % 2)) for x in range(SIZE) for z in range(SIZE)]
root = (tag(3, 'DataVersion', struct.pack('>i', 3955)) + tag(9, 'size', ints([SIZE, 1, SIZE])) + tag(9, 'palette', compounds(palette))
        + tag(9, 'blocks', compounds(blocks)) + tag(9, 'entities', compounds([])))
OUT.parent.mkdir(parents=True, exist_ok=True)
OUT.write_bytes(gzip.compress(tag(10, '', root + b'\0'), mtime=0))
