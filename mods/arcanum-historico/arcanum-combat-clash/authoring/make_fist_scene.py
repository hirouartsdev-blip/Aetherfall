"""Create only the new fist authoring scene; never rewrites an existing scene."""
import json
from make_blockbench_scenes import Scene, MC, OUT, java_rot


class FistScene(Scene):
    def actor(self, role, z, weapon):
        texture = self.texture(role + '_skin.png', MC.read(
            'assets/minecraft/textures/entity/player/wide/steve.png' if role == 'A'
            else 'assets/minecraft/textures/entity/zombie/zombie.png'))
        self.group(role, role + ' • ' + ('JOGADOR' if role == 'A' else 'OPONENTE'), [0, 0, z],
                   rotation=[0, 0, 0] if role == 'A' else [0, 180, 0])
        parts = {
            'head': ([0, 24, z], [-4, 24, z - 4], [4, 32, z + 4], (0, 0)),
            'body': ([0, 24, z], [-4, 12, z - 2], [4, 24, z + 2], (16, 16)),
            'main_arm': ([5, 22, z], [4, 12, z - 2], [8, 24, z + 2], (40, 16)),
            'support_arm': ([-5, 22, z], [-8, 12, z - 2], [-4, 24, z + 2], (32, 48) if role == 'A' else (40, 16)),
            'right_leg': ([1.9, 12, z], [0, 0, z - 2], [4, 12, z + 2], (0, 16)),
            'left_leg': ([-1.9, 12, z], [-4, 0, z - 2], [0, 12, z + 2], (16, 48) if role == 'A' else (0, 16)),
        }
        for part, (pivot, lo, hi, uv) in parts.items():
            self.group(role + '_' + part, part, pivot, role)
            self.cube(role + '_' + part + '_mesh', lo, hi, texture, uv, role + '_' + part)

    def animation(self, label, key, pose, loop=False, length=1):
        # Reuse native tracks and stable UUIDs, but there is deliberately no weapon/sprite track.
        from make_blockbench_scenes import uid
        clip = {'uuid': uid(self.name + label), 'name': label, 'loop': 'loop' if loop else 'hold',
                'length': length, 'snapping': 20, 'animators': {}}
        for role in ['A', 'B']:
            for part, rotation in pose.items():
                self.track(clip, role + '_' + part, 'rotation', rotation)
        self.animations.append(clip)
        self.bindings[clip['uuid']] = {'label': label, 'key': key,
                                     'roles': {'A': key, 'B': key + '_opponent'}, 'length': length}

    def finish(self):
        idle = {'main_arm': java_rot([-1.10, -.20, -.12]),
                'support_arm': java_rot([-.95, .20, .12]), 'body': java_rot([.06, 0, 0]),
                'right_leg': java_rot([.05, 0, 0]), 'left_leg': java_rot([-.05, 0, 0])}
        self.animation('02 • REPOUSO — punhos prontos', 'idle_fist', idle, True)
        guard = dict(idle, main_arm=java_rot([-1.75, -.15, -.18]),
                     support_arm=java_rot([-1.70, .15, .18]))
        self.animation('03 • BLOQUEIO / PARRY — referência', 'reference_guard_fist', guard)
        stagger = dict(idle, main_arm=java_rot([-.66, -.24, -.92]),
                       support_arm=java_rot([-.66, .24, .92]), body=java_rot([-.24, 0, 0]))
        self.animation('04 • RECUO — reação ao impacto', 'stagger_fist', stagger)
        charge = dict(idle, main_arm=java_rot([-2.60, -.18, .10]),
                      support_arm=java_rot([-1.05, .25, .18]), body=java_rot([-.12, 0, 0]),
                      right_leg=java_rot([.20, 0, 0]), left_leg=java_rot([-.16, 0, 0]))
        self.animation('05 • CARREGAR SALTO — preparar o punho', 'charge_fist', charge)
        rise = dict(charge, body=java_rot([-.20, 0, 0]), right_leg=java_rot([.68, 0, 0]),
                    left_leg=java_rot([.48, 0, 0]))
        self.animation('06 • SUBIDA — punho erguido', 'rise_fist', rise, True)
        plunge = dict(rise, main_arm=java_rot([-.25, -.08, -.05]),
                      support_arm=java_rot([-.95, .30, .24]), body=java_rot([.55, 0, 0]),
                      right_leg=java_rot([.92, 0, 0]), left_leg=java_rot([.72, 0, 0]))
        self.animation('07 • MERGULHO — soco para baixo', 'plunge_fist', plunge, False, .4)
        recovery = dict(plunge, body=java_rot([.65, 0, 0]), right_leg=java_rot([.50, 0, 0]),
                        left_leg=java_rot([-.28, 0, 0]))
        self.animation('08 • POUSO — fim do soco', 'recovery_fist', recovery, False, .6)
        model = {'meta': {'format_version': '5.0', 'model_format': 'free', 'box_uv': False},
                 'name': self.name, 'model_identifier': self.name, 'resolution': {'width': 64, 'height': 64},
                 'elements': self.elements, 'groups': self.groups, 'outliner': self.outliner,
                 'textures': self.textures, 'animations': self.animations,
                 'animation_variable_placeholders': '', 'unhandled_root_fields': {}}
        scene = OUT / (self.name + '.bbmodel')
        manifest = scene.with_suffix('.arcanum.json')
        if scene.exists() or manifest.exists():
            raise FileExistsError('Preservando cena já existente: ' + str(scene))
        data = {'version': 1, 'scene': scene.name, 'style': 'fist', 'unarmed': True,
                'weapons': {'A': 'minecraft:air', 'B': 'minecraft:air'},
                'referenceItems': ['runic_arsenal:iron_cestus', 'somakespells:copper_glove'],
                'notes': 'Mãos nativas sem item fictício. A geometria própria de luvas/cestus fica com o mod de origem.',
                'bones': {key: value['uuid'] for key, value in self.map.items()},
                'bind': self.map, 'animations': self.bindings, 'referenceOnly': False,
                'unitsPerBlock': 16, 'initialCenterDistance': 2, 'guardReferenceOnly': True}
        scene.write_text(json.dumps(model, ensure_ascii=False, indent=2), encoding='utf-8')
        manifest.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding='utf-8')
        return scene


if __name__ == '__main__':
    scene = FistScene('08_Soco_no_chao', 'fist', 'minecraft:air', 'minecraft:air')
    scene.actor('A', 16, None)
    scene.actor('B', -16, None)
    print(scene.finish())
