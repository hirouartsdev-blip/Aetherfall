"""Compare actual Uranus-drawn textured vertices with the offline model preview."""
from pathlib import Path
from itertools import permutations
import hashlib
import json
import sys
import numpy as np

ROOT = Path(__file__).resolve().parents[1]
PREVIEW = ROOT.parent / 'aetherfall-whimscape-companion/preview/pixie-remaster'
sys.path.insert(0, str(PREVIEW))
from review_remaster import load_model, registered_faces


def main():
    actual = json.loads((ROOT / 'build/actual-model-quads.json').read_text())
    mapping = json.loads((ROOT / 'src/main/resources/assets/aetherfall_fairy_remaster/models/pixie_face_uv.json').read_text())
    image_size = np.array(mapping['sourceSize'])
    actual_quads, preview_quads = [], []
    normals_finite = True
    for start in range(0, len(actual['positions']), 4):
        points = np.array(actual['positions'][start:start + 4]) * 16
        points[:, 1] = 24 - points[:, 1]
        if np.linalg.norm(np.cross(points[1] - points[0], points[2] - points[0])) < 1e-7:
            continue
        uv = actual['uv'][start:start + 4]
        actual_quads.append(np.column_stack([points, uv]))
        normals_finite &= bool(np.isfinite(actual['normals'][start:start + 4]).all())
    for face in registered_faces(load_model(), mapping):
        points = np.array(face['p'])
        if np.linalg.norm(np.cross(points[1] - points[0], points[2] - points[0])) < 1e-7:
            continue
        preview_quads.append(np.column_stack([points, np.array(face['uv']) / image_size]))
    unmatched = list(preview_quads)
    missing = []
    tolerance = np.array([2e-5, 2e-5, 2e-5, 1e-6, 1e-6])
    max_error = np.zeros(5)
    for actual_quad in actual_quads:
        found = False
        for index, preview_quad in enumerate(unmatched):
            if np.any(np.abs(actual_quad.mean(axis=0) - preview_quad.mean(axis=0)) > tolerance):
                continue
            for permutation in permutations(range(4)):
                delta = np.abs(actual_quad - preview_quad[list(permutation)])
                if (delta <= tolerance).all():
                    max_error = np.maximum(max_error, delta.max(axis=0))
                    found = True
                    break
            if found:
                unmatched.pop(index)
                break
        if not found:
            missing.append(actual_quad)
    result = {'actualVisibleQuads': len(actual_quads), 'previewVisibleQuads': len(preview_quads),
              'missingMatches': len(missing), 'extraMatches': len(unmatched),
              'coordinateToleranceModelUnits': 2e-5, 'normalizedUvTolerance': 1e-6,
              'maxErrorXYZUV': max_error.tolist(), 'normalsFinite': normals_finite,
              'uvMapSha256': hashlib.sha256((ROOT / 'model/pixie-art-uv.json').read_bytes()).hexdigest(),
              'scope': 'Neutral visible geometry and oriented UV vertex sets. Excludes zero-area wing edge faces. Not Minecraft screenshot/shader/AI validation.',
              'pass': not missing and not unmatched and normals_finite}
    (ROOT / 'build/preview-parity.json').write_text(json.dumps(result, indent=2), encoding='utf-8')
    print(json.dumps(result, indent=2))
    if missing or unmatched:
        print('First unmatched actual:', missing[:1])
        print('First unmatched preview:', unmatched[:1])
        raise SystemExit(1)


if __name__ == '__main__':
    main()
