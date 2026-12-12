"""Recorta uma caixa de um mundo (arquivos .mca) e grava como estrutura .nbt (formato do jogo)."""
import sys, struct, zlib, gzip, io, math
import nbtlib
from nbtlib import tag

def chunk(world, cx, cz):
    rx, rz = cx >> 5, cz >> 5
    with open(f"{world}/region/r.{rx}.{rz}.mca", 'rb') as f:
        data = f.read()
    i = 4 * ((cx & 31) + (cz & 31) * 32)
    off = int.from_bytes(data[i:i+3], 'big') * 4096
    if off == 0: return None
    length, comp = struct.unpack('>IB', data[off:off+5])
    raw = zlib.decompress(data[off+5:off+4+length])
    return nbtlib.File.parse(io.BytesIO(raw))

def main():
    world, x0, y0, z0, sx, sy, sz, out = sys.argv[1], *map(int, sys.argv[2:8]), sys.argv[8]
    palette, index, blocks = [], {}, []
    cache = {}
    for x in range(x0, x0 + sx):
        for z in range(z0, z0 + sz):
            cx, cz = x >> 4, z >> 4
            if (cx, cz) not in cache:
                c = chunk(world, cx, cz)
                secs = {}
                for s in c['sections']:
                    if 'block_states' in s: secs[int(s['Y'])] = s['block_states']
                cache[(cx, cz)] = secs
            secs = cache[(cx, cz)]
            for y in range(y0, y0 + sy):
                bs = secs.get(y >> 4)
                if bs is None: continue
                pal = bs['palette']
                if len(pal) == 1: st = pal[0]
                else:
                    bits = max(4, math.ceil(math.log2(len(pal))))
                    per = 64 // bits
                    n = ((y & 15) * 16 + (z & 15)) * 16 + (x & 15)
                    word = int(bs['data'][n // per]) & ((1 << 64) - 1)
                    st = pal[(word >> ((n % per) * bits)) & ((1 << bits) - 1)]
                key = (str(st['Name']), tuple(sorted((str(k), str(v)) for k, v in st.get('Properties', {}).items())))
                if key[0] == 'minecraft:air': continue
                if key not in index:
                    index[key] = len(palette)
                    e = tag.Compound({'Name': tag.String(key[0])})
                    if key[1]: e['Properties'] = tag.Compound({k: tag.String(v) for k, v in key[1]})
                    palette.append(e)
                blocks.append(tag.Compound({'pos': tag.List[tag.Int]([x - x0, y - y0, z - z0]), 'state': tag.Int(index[key])}))
    root = tag.Compound({'size': tag.List[tag.Int]([sx, sy, sz]), 'palette': tag.List[tag.Compound](palette),
                         'blocks': tag.List[tag.Compound](blocks), 'entities': tag.List[tag.Compound]([]), 'DataVersion': tag.Int(3955)})
    nbtlib.File(root).save(out, gzipped=True)
    print(len(blocks), 'blocos,', len(palette), 'tipos')
main()
