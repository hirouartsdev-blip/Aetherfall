"""Export the actual equipped mesh/UVs to a self-contained, offline WebGL viewer."""
from pathlib import Path
import base64
import hashlib
import io
import json
import numpy as np
from PIL import Image
import preview_elemental_robes as p

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'inspection/elemental-robes-v6'

def main():
    image, source = p.find_robe_texture(None)
    texture = np.array(image)
    cloth, trim = p.school_tints()
    textures, tex_ids, models = [], {}, []
    def texture_id(tex):
        signature = hashlib.sha256(tex.tobytes()).hexdigest()
        if signature not in tex_ids:
            mem = io.BytesIO()
            Image.fromarray(tex).save(mem, format='PNG')
            tex_ids[signature] = len(textures)
            textures.append('data:image/png;base64,' + base64.b64encode(mem.getvalue()).decode())
        return tex_ids[signature]
    for school in p.CONCEPT_SCHOOLS:
        groups = {}
        faces = p.collect_faces(school, texture, cloth[school], trim[school])
        for positions, uv, tex, tint, name in faces:
            tex_id = texture_id(tex)
            channel = 'main' if name.startswith('dye') else 'detail' if name.startswith('armor') or name == 'belt' else 'fixed'
            concept = p.concept_bone(name)
            gray_id = None
            if concept:
                channel = {'cloth': 'main', 'trim': 'detail', 'accessory': 'accessory', 'fixed': 'fixed'}[concept[0]]
                base = 'cloth' if concept[1] == 'cloth' else 'details'
                gray_id = texture_id(np.array(p.load_asset_texture('arcanum:textures/models/armor/concept/' + base + '_gray.png')))
            if name.startswith('elementAccessory.') and p.accessory_materials()[name.split('.')[1]]['dyeable']:
                channel = 'accessory'
            key = (tex_id, channel, tuple(np.round(tint, 4)), gray_id)
            group = groups.setdefault(key, {'texture': key[0], 'channel': channel, 'tint': list(key[2]), 'grayTexture': gray_id, 'concept': bool(concept), 'vertices': []})
            normal = np.cross(positions[1]-positions[0], positions[2]-positions[0])
            length = np.linalg.norm(normal)
            if length < 1e-8:
                continue
            normal /= length
            for i in (0, 1, 2, 0, 2, 3):
                group['vertices'].extend(round(float(v), 4) for v in [*positions[i], uv[i][0]/tex.shape[1], uv[i][1]/tex.shape[0], *normal])
        models.append({'id': school, 'label': p.LABELS[school], 'main': f'#{cloth[school]:06x}', 'detail': f'#{trim[school]:06x}', 'groups': list(groups.values())})
    payload = json.dumps({'models': models, 'textures': textures}, separators=(',', ':'), ensure_ascii=False)
    html = (ROOT / 'tools/robe_viewer_template.html').read_text(encoding='utf-8').replace('/*MODEL_DATA*/null', payload)
    OUT.mkdir(parents=True, exist_ok=True)
    target = OUT / 'vestes-elementais-3d.html'
    target.write_text(html, encoding='utf-8')
    print(json.dumps({'viewer': str(target), 'schools': len(models), 'textures': len(textures), 'bytes': target.stat().st_size}))

if __name__ == '__main__':
    main()
