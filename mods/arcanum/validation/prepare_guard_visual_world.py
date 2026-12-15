"""Create a separate, named world from the development server's empty flat fixture."""
from pathlib import Path
import gzip
import shutil
import struct

project = Path(__file__).resolve().parents[1]
source = project / 'runs/armed-guard-0.4.14/guard-probe-only'
destination = Path(r'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0\saves\Arcanum-Guarda-Teste-0.4.14')
name = 'Arcanum-Guarda-Teste-0.4.14'
assert (source / 'level.dat').is_file()
if not destination.exists():
    shutil.copytree(source, destination, ignore=shutil.ignore_patterns('session.lock'))
    for filename in ('level.dat', 'level.dat_old'):
        path = destination / filename
        if not path.exists():
            continue
        data = gzip.decompress(path.read_bytes())
        marker = b'\x08\x00\x09LevelName'
        assert data.count(marker) == 1
        offset = data.index(marker) + len(marker)
        old_length = struct.unpack('>H', data[offset:offset+2])[0]
        old_name = data[offset+2:offset+2+old_length].decode('utf-8')
        assert old_name == 'guard-probe-only', old_name
        encoded = name.encode('utf-8')
        changed = data[:offset] + struct.pack('>H', len(encoded)) + encoded + data[offset+2+old_length:]
        path.write_bytes(gzip.compress(changed))
    print('Created separate flat test world:', destination)
else:
    print('Existing test world retained:', destination)
