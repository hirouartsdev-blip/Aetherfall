"""Export literal Java geometry for a matching offline preview; no image edits."""
from pathlib import Path
import hashlib
import json
import re

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / 'src/main/java/dev/aetherfall/fairy/client/FairyGeometry.java'
DEST = ROOT / 'model/pixie-remaster.geometry.json'


def values(text):
    def value(token):
        token = token.strip()
        if token in ('true', 'false'):
            return token == 'true'
        return float(token.removesuffix('F'))
    return [value(token) for token in text.split(',')]


def main():
    raw = SOURCE.read_text(encoding='utf-8')
    parts = {}
    for name, arguments in re.findall(r'AdvancedModelBox (\w+) = part\(model, ([^;]+)\);', raw):
        # Skip the reusable helper's variable-based expression.
        try:
            u, v, x, y, z = values(arguments)
        except ValueError:
            continue
        parts[name] = {'name': name, 'parent': None if name == 'body' else 'body',
                       'position': [x, y, z], 'rotationRadians': [0, 0, 0],
                       'scale': [1, 1, 1], 'mirror': False, 'cubes': [], 'uv': [u, v]}
    for name, arguments in re.findall(r'(\w+)\.addBox\(([^;]+)\);', raw):
        if name not in parts:
            continue
        data = values(arguments)
        parts[name]['cubes'].append({'origin': data[:3], 'size': data[3:6],
                                     'inflate': data[6], 'uv': parts[name]['uv']})
    for name, arguments in re.findall(r'AdvancedModelBox (\w+) = wing\(model, ([^;]+)\);', raw):
        u, v, x, y, z, width, height, mirror, angle = values(arguments)
        parts[name] = {'name': name, 'parent': 'body', 'position': [x, y, z],
                       'rotationRadians': [0, -0.4 if mirror else 0.4, angle],
                       'scale': [1, 1, 1], 'mirror': mirror,
                       'cubes': [{'origin': [-4.5 if mirror else -13.5, -12.32, 0], 'size': [width, height, 0],
                                  'inflate': 0, 'uv': [u, v]}], 'uv': [u, v]}
    for name, axis, value in re.findall(r'(\w+)\.rotateAngle([XYZ]) = ([-\d.F]+);', raw):
        if name in parts:
            parts[name]['rotationRadians']['XYZ'.index(axis)] = values(value)[0]
    for name in re.findall(r'(\w+)\.mirror = true;', raw):
        if name in parts:
            parts[name]['mirror'] = True
    for name, arguments in re.findall(r'(\w+)\.setScale\(([^;]+)\);', raw):
        parts[name]['scale'] = values(arguments)
    for name, child in re.findall(r'(\w+)\.addChild\((\w+)\);', raw):
        if child in parts:
            parts[child]['parent'] = name
    assert len(parts) >= 13, parts.keys()
    assert len([p for p in parts.values() if p['parent'] is None]) == 1
    assert parts['body']['scale'] == [.5, .5, .5]
    for name, part in parts.items():
        if name.startswith(('hair', 'fringe')):
            assert part['parent'] == 'head'
    assert parts['robeLeft']['parent'] == 'leftLeg'
    assert parts['robeRight']['parent'] == 'rightLeg'
    for part in parts.values():
        for cube in part['cubes']:
            w, h, d = cube['size']
            u, v = cube['uv']
            assert 0 <= u and 0 <= v and u + 2 * (w + d) <= 128 and v + h + d <= 64
    output = {'format': 'uranus-box-parts-v1', 'textureSize': [128, 64],
              'coordinateConvention': 'Java model units: local translation, y down; Euler Z then Y then X; scaleChildren=true on body.',
              'source': str(SOURCE), 'sourceSha256': hashlib.sha256(SOURCE.read_bytes()).hexdigest(),
              'parts': list(parts.values()), 'nativeFields': ['body','head','neck','leftArm','rightArm','leftLeg','rightLeg','dress','leftWing','rightWing','leftWing2','rightWing2'],
              'nativeEntityRenderScale': .55, 'runtimeTest': False}
    face_uv = ROOT / 'src/main/resources/assets/aetherfall_fairy_remaster/models/pixie_face_uv.json'
    if face_uv.exists():
        output['faceUvMapping'] = json.loads(face_uv.read_text(encoding='utf-8'))
        output['faceUvMappingSha256'] = hashlib.sha256(face_uv.read_bytes()).hexdigest()
    DEST.parent.mkdir(exist_ok=True)
    DEST.write_text(json.dumps(output, indent=2), encoding='utf-8')
    print(DEST)


if __name__ == '__main__':
    main()
