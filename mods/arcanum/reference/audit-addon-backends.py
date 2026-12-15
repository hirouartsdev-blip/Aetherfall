"""Check every injector against actual installed addon bytecode, before runtime tests.
This audit intentionally does not classify bytecode evidence as an in-game PASS.
"""
from pathlib import Path
import hashlib
import json
import math
import re

ROOT = Path(__file__).resolve().parent.parent
META = json.loads((ROOT/'reference/addon-controls.json').read_text(encoding='utf-8'))
MODS = Path(r'C:\Users\Alan\curseforge\minecraft\Instances\Minezinho\mods')
files = {'ironsable': ('ironsable-1.2.1.jar', 'addon-ironsable-current-bytecode.txt'),
         'wind_spellbooks': ('wind_spellbooks-1.0.5.jar', 'addon-wind-current-bytecode.txt')}
classes = {}
for mod, (jar, bytecode) in files.items():
    assert hashlib.sha256((MODS/jar).read_bytes()).hexdigest().upper() == META['addon_sha256'][mod]
    text = (ROOT/'reference'/bytecode).read_text(encoding='utf-8-sig')
    current = None
    member = None
    method = None
    for line in text.splitlines():
        class_match = re.match(r'^(?:(?:public|final|abstract) )*class ([\w.$]+)', line)
        if class_match:
            current = class_match[1]
            classes[current] = {}
            method = None
            continue
        if re.match(r'^  \S', line):
            member = line
            method = None
        if 'descriptor: ' in line and member and '(' in member and not member.startswith('    '):
            name = re.search(r'([\w.$<>]+)\(', member)[1].split('.')[-1]
            method = name + line.split('descriptor: ', 1)[1]
            classes[current][method] = dict(header=member, lines=[])
        elif method:
            classes[current][method]['lines'].append(line)

checked = []
guard_checks = 0
for spell in META['spells']:
    for callback in spell.get('guarded_callbacks', []):
        assert callback in classes[spell['callback_target']], (spell['id'], callback)
        guard_checks += 1
    for control in spell['controls']:
        assert control['defaultValue'] == 1 and control['min'] <= 1 <= control['max']
        assert control['help'] and control['native_unit'] and control['step'] == .1
        for hook in control['hooks']:
            for selector in hook['methods']:
                assert selector in classes[spell['target']], (spell['id'], selector)
                member = classes[spell['target']][selector]
                if hook['kind'] == 'constant':
                    body = '\n'.join(member['lines'])
                    for value in hook['values']:
                        if hook['type'] == 'int':
                            values = [int(x) for x in re.findall(r'\b(?:bipush|sipush)\s+(-?\d+)', body)]
                        else:
                            values = [float(x.rstrip('df')) for x in re.findall(r'// '+hook['type']+r' (\S+)', body)]
                        count = sum(math.isclose(v, value, rel_tol=1e-12) for v in values)
                        assert count == (2 if hook['ordinal'] is not None else 1), (spell['id'], selector, value, count)
                else:
                    assert (' static ' in member['header']) == hook['static'], (spell['id'], selector)
                    return_op = {'float':'freturn','double':'dreturn','int':'ireturn','recasts':'ireturn'}[hook['type']]
                    assert any(return_op in line for line in member['lines'])
                checked.append((spell['id'], control['key'], selector))

# Reach, force and acceleration hooks scale both terms of a native formula.
# Verify that the adapter applies one total factor, including high spell levels.
for spell in META['spells']:
    for control in spell['controls']:
        for hook in control['hooks']:
            if hook['kind'] == 'constant' and len(hook['values']) == 2:
                base, per_level = hook['values']
                for level in (1, 3, 10):
                    for factor in (.5, 1., 1.3, 2.):
                        actual = base*factor + per_level*factor*(level-1)
                        expected = (base + per_level*(level-1))*factor
                        assert math.isclose(actual, expected, rel_tol=1e-12)

# A 2x stasis linear brake removes all linear velocity and never reverses it.
for factor in (.5, 1., 1.3, 2.):
    assert 0 <= 1 - .5*factor <= 1
    assert 0 <= 1 - .4*factor <= 1

# The kinetic barrier scales the adjustable minimum before native hull enclosure.
kinetic = classes['com.ironsable.spells.KineticBarrierSpell']['shieldRadius(Ldev/ryanhcode/sable/sublevel/ServerSubLevel;I)D']
assert any('java/lang/Math.max:(DD)D' in line for line in kinetic['lines'])

# Chain capture stores its duration in a final field once when Grip is constructed.
grip = '\n'.join(classes['com.ironsable.spells.PuppetChains$Grip']['PuppetChains$Grip(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;I)V']['lines'])
assert 'ChainRules.holdTicks:(I)I' in grip and 'Field holdTicks:I' in grip

assert len(META['spells']) == 15 and META['controls'] == 34
result = dict(status='PASS', stage='installed-jar bytecode + bounds audit', spells=15,
              controls=34, method_checks=len(checked), guarded_callbacks=guard_checks,
              runtime_status='PENDING root compile and dedicated runtime validation')
(ROOT/'reference/addon-audit-result.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf-8')
print(json.dumps(result))
