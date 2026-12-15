"""Independently match generated hook selections against actual javap instructions.

This checks signatures and server call paths, not just the generator's output count.
Actual Minecraft transformation and entity effects remain dedicated-server checks.
"""
import json
import pathlib
import re

root = pathlib.Path.cwd()
bytecode = (root / 'reference/scalar-bytecode.txt').read_text(encoding='utf-8')
report = json.loads((root / 'reference/scalar-controls.json').read_text(encoding='utf-8'))
classes = {}
for block in bytecode.split('Compiled from ')[1:]:
    header = re.search(r'public class ([\w.]+)', block)
    if not header:
        continue
    cls = header[1]
    methods = {}
    for part in re.split(r'\n  (?=(?:public|private|protected) )', block)[1:]:
        lines = part.splitlines()
        if not lines or '(' not in lines[0]:
            continue
        name = re.search(r'([\w$]+)\(', lines[0])[1]
        descriptor = re.search(r'descriptor: ([^\s]+)', part)
        if descriptor:
            methods[name + descriptor[1]] = part
    classes[cls] = methods

checks = 0
for source in (root / 'src/main/java/dev/arcanum/irons/nativescalars/mixin').glob('*.java'):
    text = source.read_text(encoding='utf-8')
    cls = re.search(r'@Mixin\(targets = "([^"]+)"', text)[1]
    native = classes[cls]
    for annotation in re.findall(r'@(Inject|ModifyExpressionValue|ModifyArg|WrapOperation|WrapMethod)\((.*?)\)\n', text):
        kind, args = annotation
        selector = re.search(r'method = (\{[^}]+\}|"[^"]+")', args)[1]
        names = re.findall(r'"([^"]+)"', selector)
        target = re.search(r'target = "([^"]+)"', args)
        for selected in names:
            matched = [(n, body) for n, body in native.items() if n == selected or n.startswith(selected + '(')]
            assert len(matched) == 1, (source.name, selected, 'selection is absent or ambiguous', matched)
            name, body = matched[0]
            checks += 1
            if not target:
                if kind == 'WrapMethod':
                    assert name.startswith(('onCast(', 'onServerCastTick(')) and name.endswith(')V'), (source.name, 'unexpected guarded callback')
                else:
                    assert kind == 'Inject' and '"RETURN"' in args
                    assert name[-1] in 'IFD', (source.name, 'must be scalar result')
                continue
            owner, invocation, desc = re.match(r'L([^;]+);([^\(]+)(\([^\s]+)', target[1]).groups()
            assert '\\n' not in target[1] and '\\r' not in target[1], (source.name, 'whitespace in descriptor')
            # javap omits the owner only for methods on the same native class.
            owner_variants = [owner + '.' + invocation, owner + '."' + invocation + '"']
            if owner == cls.replace('.', '/'):
                owner_variants.append(invocation)
            matches = [o for o in owner_variants if ('// Method ' + o + ':' + desc) in body or ('// InterfaceMethod ' + o + ':' + desc) in body]
            assert matches, (source.name, selected, target[1], 'no matching actual instruction')
            checks += 1
            index = re.search(r'index = (\d+)', args)
            if kind == 'ModifyArg':
                argument_types = re.findall(r'\[*L[^;]+;|\[*[BCDFIJSZ]', desc[1:desc.index(')')])
                assert index and int(index[1]) < len(argument_types), (source.name, 'invalid argument index')
                checks += 1

ids = [s['id'] for s in report['spells'] if s['controls']]
assert len(ids) == len(set(ids)) == 109
for spell in report['spells']:
    keys = [c['key'] for c in spell['controls']]
    assert len(keys) == len(set(keys)), (spell['id'], 'duplicate keys')
    for c in spell['controls']:
        assert c['serverPath'], (spell['id'], c['key'], 'missing real server path')
        checks += 1
result = {'result': 'PASS', 'checks': checks, 'spells': len(ids), 'controls': report['controlCount'],
          'limit': 'Static class/instruction matching only; runtime transformation and effect probes still required.'}
(root / 'reference/scalar-hook-audit.json').write_text(json.dumps(result, indent=2) + '\n', encoding='utf-8')
print(json.dumps(result))
