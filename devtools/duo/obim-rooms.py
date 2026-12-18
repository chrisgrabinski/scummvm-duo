#!/usr/bin/env python3
"""List which room of a SCUMM v5/v6 game holds the image (OBIM) of each object.

Usage: obim-rooms.py <game.001 | tentacle.001 ...> [object ...]

The dual-screen inventory draws item icons as object images of one room (see
SplitInventory::iconRoom in engines/scumm/dualscreen/). This shows where an icon
really lives, e.g. why Fate of Atlantis named 1260, which room 96 lacks.
Data files of these versions are XORed with 0x69; plain files work too.
"""
import struct
import sys


def load(path):
    data = open(path, 'rb').read()
    if data[:4] != b'LECF':
        data = bytes(b ^ 0x69 for b in data)
    if data[:4] != b'LECF':
        sys.exit(f'{path}: not a SCUMM v5/v6 data file (no LECF block)')
    return data


def blocks(data, start, end):
    pos = start
    while pos + 8 <= end:
        tag = data[pos:pos + 4]
        size = struct.unpack('>I', data[pos + 4:pos + 8])[0]
        if size < 8 or pos + size > end:
            break
        yield tag, pos, size
        pos += size


def main():
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    data = load(sys.argv[1])
    wanted = {int(a) for a in sys.argv[2:]}
    end = struct.unpack('>I', data[4:8])[0]
    rooms = {}
    # LOFF: the room numbers, in the order of the LFLF blocks' ROOM blocks
    offsets = {}
    for tag, pos, size in blocks(data, 8, end):
        if tag == b'LOFF':
            n = data[pos + 8]
            for i in range(n):
                room, off = struct.unpack('<BI', data[pos + 9 + 5 * i:pos + 14 + 5 * i])
                offsets[off] = room
        elif tag == b'LFLF':
            for t2, p2, s2 in blocks(data, pos + 8, pos + size):
                if t2 != b'ROOM':
                    continue
                room = offsets.get(p2 + 8, offsets.get(p2, -1))
                ids = []
                for t3, p3, s3 in blocks(data, p2 + 8, p2 + s2):
                    if t3 != b'OBIM':
                        continue
                    for t4, p4, s4 in blocks(data, p3 + 8, p3 + s3):
                        if t4 == b'IMHD':
                            ids.append(struct.unpack('<H', data[p4 + 8:p4 + 10])[0])
                            break
                rooms[room] = ids
    for room in sorted(rooms):
        ids = rooms[room]
        if wanted:
            hits = sorted(wanted & set(ids))
            if hits:
                print(f'room {room}: {" ".join(map(str, hits))}')
        else:
            print(f'room {room} ({len(ids)} images): {" ".join(map(str, sorted(ids)))}')
    if wanted:
        found = {i for ids in rooms.values() for i in ids}
        for obj in sorted(wanted - found):
            print(f'object {obj}: no image in any room')


if __name__ == '__main__':
    main()
