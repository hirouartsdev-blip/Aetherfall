"""Generate audited RETURN hooks from the actual installed 3.16.3 bytecode.

The source ZIP supplies Portuguese labels, never proof that a backend exists.
Every generated getter must be reachable from an actual server cast entrypoint.
Run from the review project root. Does not alter any external mod or shared files.
"""
import hashlib
import json
import pathlib
import re

ROOT = pathlib.Path.cwd()
INV = json.loads((ROOT / 'reference/spell-study/spell-inventory.json').read_text(encoding='utf-8-sig'))
BYTECODE = (ROOT / 'reference/scalar-bytecode.txt').read_text(encoding='utf-8')
SOURCES = (ROOT / 'reference/scalar-native-sources.txt').read_text(encoding='utf-8')
JAVA = ROOT / 'src/main/java/dev/arcanum/irons/nativescalars'
JAVA.mkdir(parents=True, exist_ok=True)
(JAVA / 'mixin').mkdir(exist_ok=True)

def quote(s):
    return json.dumps(s, ensure_ascii=False)

def methods(s):
    start = BYTECODE.index('class ' + s['class'] + ' ')
    end = BYTECODE.find('\nCompiled from ', start)
    section = BYTECODE[start:end if end >= 0 else len(BYTECODE)]
    result = {}
    for block in re.split(r'\n  (?=(?:public|private|protected) )', section)[1:]:
        head = block.splitlines()[0]
        if '(' not in head:
            continue
        name = re.search(r'([\w$]+)\(', head)[1]
        descriptor = re.search(r'descriptor: (.*)', block)
        if descriptor:
            result[name] = {'header': head, 'descriptor': descriptor[1], 'bytecode': block}
    return result

def callers(ms, name):
    return [n for n, m in ms.items() if re.search(r'// (?:Interface)?Method (?:[\w/$]+\.)?' + re.escape(name) + r':', m['bytecode'])]

def server_path(ms, name, seen=None):
    seen = set() if seen is None else seen
    if name in seen:
        return []
    seen = seen | {name}
    for caller in callers(ms, name):
        if caller in ('onCast', 'onServerCastTick', 'checkPreCastConditions', 'onRecastFinished') or 'lambda$onCast$' in caller:
            return [caller, name]
        route = server_path(ms, caller, seen)
        if route:
            return route + [name]
    return []

def semantics(key, unit):
    if key == 'wall_length':
        return 'range', .5, 1.5, 1., 128
    if key == 'leash_radius':
        return 'range', .5, 1.5, .5, 128
    if 'intensity' in key or 'amplifier' in key or key == 'dodge_count':
        return 'amplifier', .5, 1.5, 1., 255
    if any(k in key for k in ('count', 'rings', 'rows')):
        return 'count', .5, 1.5, 1., 64
    if 'duration' in key or unit == 'ticks':
        return 'duration', .5, 2., .75, 72000
    if any(k in key for k in ('radius', 'wall_length')):
        return 'radius', .5, 1.5, 2., 32 if key != 'mining_radius' else 8
    if any(k in key for k in ('range', 'distance', 'depth')):
        return 'range', .5, 1.5, .5, 128 if key != 'mining_depth' else 16
    return 'scalar', .5, 2., 1., 1000000

def control(s, key, label, native_unit, method, desc, route, kind='getter', mode=None, owner='scalar', at_target=None):
    mode1, lo, hi, exponent, ceiling = semantics(key, native_unit)
    mode = mode or mode1
    explanation = {
        'amplifier': 'Multiplica o nível efetivo do efeito (amplificador nativo + 1), arredondado para um nível inteiro.',
        'count': 'Multiplica a quantidade nativa, arredondada para um inteiro; mantém pelo menos uma unidade.',
        'duration': 'Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.',
        'radius': 'Multiplica o raio real da área em blocos; a área cresce com o quadrado do raio.',
        'range': 'Multiplica a distância real usada para procurar o alvo ou executar o deslocamento.',
        'scalar': 'Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.'
    }[mode]
    if key == 'wall_length':
        explanation = 'Multiplica o comprimento real da parede de fogo em blocos, incluindo seus segmentos de dano.'
    elif key == 'leash_radius':
        explanation = 'Multiplica a distância máxima em blocos que o alvo acorrentado pode percorrer em torno da âncora.'
    elif key == 'mining_radius':
        explanation = 'Multiplica a extensão lateral real da escavação, arredondada para blocos inteiros.'
    elif key == 'mining_depth':
        explanation = 'Multiplica a profundidade real da escavação, arredondada para blocos inteiros.'
    result = dict(key=key, label=label, help=explanation, min=lo, max=hi, step=.1,
                  defaultValue=1., unit='multiplier', nativeUnit=native_unit, costExponent=exponent,
                  mode=mode, absoluteCeiling=ceiling, method=method, descriptor=desc,
                  kind=kind, owner=owner, serverPath=route,
                  status='implemented_static_bytecode_verified_runtime_pending')
    if at_target:
        result['atTarget'] = at_target
    return result

spells = []
mixins = []
pending = []

for s in INV['spells']:
    if s['mod'] != 'irons_spellbooks' or not s.get('registered_in_jar'):
        continue
    if s['id'] in ('irons_spellbooks:fireball', 'irons_spellbooks:portal'):
        continue
    ms = methods(s)
    cs = []
    exclusions = []
    for p in s['proposed_controls']:
        declarations = [e.get('code', '') for e in p['evidence'] if e.get('jar_method_verified')]
        getter = next((re.search(r'(\w+)\([^)]*\)\s*\{', d) for d in declarations if '{' in d), None)
        if not getter:
            continue
        name = getter[1]
        if name not in ms:
            exclusions.append({'key': p['proposed_key'], 'reason': 'method absent from actual jar', 'method': name})
            continue
        m = ms[name]
        path = server_path(ms, name)
        if not path:
            exclusions.append({'key': p['proposed_key'], 'reason': 'no server call path; tooltip-only or dead getter', 'method': name})
            continue
        if not re.search(r'\)[IFD]$', m['descriptor']):
            continue
        # Sacrifice passes the summon, not the caster, to this particular getter.
        # A call-site hook below carries the correct original caster instead.
        if s['id'].endswith(':sacrifice') and name == 'getRadius':
            continue
        if 'LivingEntity;' not in m['descriptor']:
            # These methods receive no caster; modify the onCast result with its caster.
            cs.append(control(s, p['proposed_key'], p['label_pt_br'], p['native_unit'], name,
                              m['descriptor'], path, 'call_result', at_target='L'+s['class'].replace('.', '/')+';'+name+m['descriptor']))
        else:
            cs.append(control(s, p['proposed_key'], p['label_pt_br'], p['native_unit'], name,
                              m['descriptor'], path))

    # Actual getter omitted by the earlier study, independently verified above.
    extra_getters = {
        'arrow_volley': [('getArrowsPerRow', 'arrows_per_row', 'Flechas por fileira', 'flechas')],
        'oakskin': [('getAmplifier', 'effect_intensity', 'Resistência da casca', 'nível do efeito')],
        'thunderstorm': [('getAmplifierForLevel', 'effect_intensity', 'Força da tempestade', 'nível do efeito')]
    }
    for name, key, label, unit in extra_getters.get(s['id'].split(':')[1], []):
        path = server_path(ms, name)
        assert path and name in ms
        cs.append(control(s, key, label, unit, name, ms[name]['descriptor'], path))

    spells.append(dict(id=s['id'], targetClass=s['class'], name=s['name_display'], controls=cs,
                       rejectedProposals=exclusions, methods=ms))

# Inline effects: the actual MobEffectInstance duration argument is more precise
# than multiplying general spell power (which can affect independent mechanics).
duration_labels = {
    'abyssal_shroud':'Duração do manto', 'evasion':'Duração da evasão',
    'fortify':'Duração da fortificação', 'frostbite':'Duração dos golpes gelados',
    'gluttony':'Duração da gula', 'heartstop':'Duração da parada cardíaca',
    'oakskin':'Duração da casca', 'planar_sight':'Duração da visão planar',
    'spider_aspect':'Duração do aspecto', 'echoing_strikes':'Duração dos ecos'
}
for s in spells:
    sid = s['id'].split(':')[1]
    ms = s['methods']
    if sid in duration_labels:
        relevant = [n for n in ms if n == 'onCast' or 'lambda$onCast$' in n]
        sites = [(n, re.search(r'// Method net/minecraft/world/effect/MobEffectInstance\."<init>":(\([^\s]+)', ms[n]['bytecode'])) for n in relevant]
        sites = [(n, m[1]) for n, m in sites if m]
        assert len(sites) == 1, (sid, sites)
        n, desc = sites[0]
        s['controls'].append(control(s, 'effect_duration', duration_labels[sid], 'ticks', n, desc,
                                     [n, 'MobEffectInstance duration'], 'effect_duration_arg',
                                     at_target='Lnet/minecraft/world/effect/MobEffectInstance;<init>'+desc))

    power_labels = {
        'blessing_of_life':('healing','Cura concedida','pontos de vida'),
        'blood_slash':('damage','Dano do corte','pontos de dano'),
        'heal':('healing','Cura pessoal','pontos de vida'),
        'lightning_bolt':('damage','Dano do relâmpago','pontos de dano'),
        'lightning_lance':('damage','Dano da lança','pontos de dano'),
        'magic_arrow':('damage','Dano da flecha','pontos de dano'),
        'wisp':('damage','Dano do espírito','pontos de dano')
    }
    if sid in power_labels:
        key,label,unit=power_labels[sid]
        actual_power = re.findall(r'// Method getSpellPower:([^\s]+)', ms['onCast']['bytecode'])
        assert len(actual_power) == 1, (sid, actual_power)
        s['controls'].append(control(s,key,label,unit,'onCast',actual_power[0],
                                     ['onCast','getSpellPower result'], 'call_result',
                                     at_target='L'+s['targetClass'].replace('.', '/')+';getSpellPower'+actual_power[0]))

    # Correct caster at the call-site; getRadius receives a summon as its argument.
    if sid == 'sacrifice':
        s['controls'].append(control(s,'explosion_radius','Raio do sacrifício','blocos','onCast',
                                     '(Lnet/minecraft/world/entity/LivingEntity;)F',
                                     ['onCast','getRadius(summon)'], 'call_result',
                                     at_target='L'+s['targetClass'].replace('.', '/')+';getRadius(Lnet/minecraft/world/entity/LivingEntity;)F'))

    # Helpers with genuine block-target or entity-target ranges.
    if sid in ('wololo','wisp','blessing_of_life','touch_dig'):
        name = 'checkPreCastConditions'
        target = re.search(r'// Method io/redspace/ironsspellbooks/api/util/Utils\.(preCastTargetHelper|getTargetBlock):([^\s]+)',ms[name]['bytecode'])
        assert target, sid
        unit='blocos';key='mining_range' if sid=='touch_dig' else 'target_range'
        label='Alcance de escavação' if sid=='touch_dig' else 'Alcance do alvo'
        c=control(s,key,label,unit,name,target[2],[name,target[1]],'range_arg',
                  at_target='Lio/redspace/ironsspellbooks/api/util/Utils;'+target[1]+target[2])
        c['argIndex']=3 if sid=='touch_dig' else 4
        c['alsoOnCast']=sid=='touch_dig'
        s['controls'].append(c)

    # Native utilities have an actual server cast-time/cooldown backend owned by
    # the common lifecycle integrator. No fictitious damage/size controls.
    if sid in ('pocket_dimension','recall','summon_ender_chest'):
        for key,label,method,desc in [('cast_time','Tempo de conjuração','getEffectiveCastTime','(ILnet/minecraft/world/entity/LivingEntity;)I'),
                                      ('cooldown','Recarga','getSpellCooldown','()I')]:
            c=control(s,key,label,'ticks',method,desc,['AbstractSpell',method],'lifecycle',owner='root')
            c.update(min=.5,max=2.,costExponent=-1.,help=('Multiplica o tempo de conjuração nativo; valores menores conjuram mais rápido.' if key=='cast_time' else 'Multiplica o intervalo nativo antes de poder usar esta magia novamente.'))
            s['controls'].append(c)

    # Remaining implementations are hand-written below; the generation asserts
    # and preserves their exact actual-bytecode call-site evidence.
    if sid == 'greater_heal':
        target='Lnet/minecraft/world/entity/LivingEntity;getMaxHealth()F'
        assert '// Method net/minecraft/world/entity/LivingEntity.getMaxHealth:()F' in ms['onCast']['bytecode']
        c=control(s,'healing','Fração de cura total','pontos de vida','onCast','()F',['onCast','getMaxHealth'],'call_result',at_target=target)
        c.update(min=.5,max=1.,help='Multiplica a cura calculada a partir da vida máxima; 1× mantém a cura total nativa.')
        s['controls'].append(c)

    if sid == 'summon_horse':
        # Its one power call populates speed, jump and health together. The label
        # explicitly states all three coupled native outcomes, without inventing
        # separate controls that the backend cannot honor independently.
        actual_power = re.findall(r'// Method getSpellPower:([^\s]+)', ms['onCast']['bytecode'])
        assert len(actual_power) == 1
        c=control(s,'horse_power','Atributos do cavalo','velocidade, salto e vida','onCast',
                  actual_power[0],['onCast','setAttributes'],'call_result',
                  at_target='L'+s['targetClass'].replace('.', '/')+';getSpellPower'+actual_power[0])
        c.update(max=1.5,help='Multiplica em conjunto a velocidade, a força do salto e a vida do cavalo, conforme o cálculo nativo.')
        s['controls'].append(c)

    if sid == 'cleanse':
        for key,label in [('cleanse_radius','Raio da purificação')]:
            assert 'AABB.ofSize:' in ms['onCast']['bytecode']
            c=control(s,key,label,'blocos','onCast','(Lnet/minecraft/world/phys/Vec3;DDD)Lnet/minecraft/world/phys/AABB;',
                      ['onCast','AABB.ofSize'],'cleanse_box',at_target='Lnet/minecraft/world/phys/AABB;ofSize(Lnet/minecraft/world/phys/Vec3;DDD)Lnet/minecraft/world/phys/AABB;')
            preview=re.search(r'// Method io/redspace/ironsspellbooks/entity/spells/target_area/TargetedAreaEntity\.createTargetAreaEntity:([^\s]+)',ms['checkPreCastConditions']['bytecode'])
            assert preview
            c['previewTarget']='Lio/redspace/ironsspellbooks/entity/spells/target_area/TargetedAreaEntity;createTargetAreaEntity'+preview[1]
            c['help']='Multiplica a metade da largura, da altura e da profundidade do volume real de purificação em blocos.'
            s['controls'].append(c)
    if sid == 'counterspell':
        assert 'net/minecraft/world/phys/Vec3.scale:(D)' in ms['onCast']['bytecode']
        s['controls'].append(control(s,'target_range','Alcance da anulação','blocos','onCast','(D)Lnet/minecraft/world/phys/Vec3;',
                                     ['onCast','Vec3.scale(80)'],'range_scale_arg',at_target='Lnet/minecraft/world/phys/Vec3;scale(D)Lnet/minecraft/world/phys/Vec3;'))

    # No source-only proposal is silently counted as a working control.
    if not s['controls']:
        pending.append(s['id'])

    short=s['targetClass'].split('.')[-1]+'ScalarMixin'
    owned=[c for c in s['controls'] if c['owner']=='scalar']
    if not owned and not any(n in s['methods'] for n in ('onCast','onServerCastTick')):
        continue
    chunks=['package dev.arcanum.irons.nativescalars.mixin;\n',
            'import dev.arcanum.irons.nativescalars.NativeScalarMath;\n',
            'import dev.arcanum.irons.nativetuning.NativeTuningContext;\n',
            'import dev.arcanum.irons.nativetuning.NativeTuningGuards;\n',
            'import io.redspace.ironsspellbooks.api.magic.MagicData;\n',
            'import io.redspace.ironsspellbooks.api.spells.CastSource;\n',
            'import net.minecraft.world.level.Level;\n',
            'import com.llamalad7.mixinextras.injector.ModifyExpressionValue;\n',
            'import com.llamalad7.mixinextras.sugar.Local;\n',
            'import net.minecraft.world.entity.LivingEntity;\n',
            'import org.spongepowered.asm.mixin.Mixin;\n',
            'import org.spongepowered.asm.mixin.injection.At;\n',
            'import org.spongepowered.asm.mixin.injection.Inject;\n',
            'import org.spongepowered.asm.mixin.injection.ModifyArg;\n',
            'import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;\n',
            'import net.minecraft.world.phys.Vec3;\n',
            'import net.minecraft.world.phys.AABB;\n',
            'import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;\n',
            'import com.llamalad7.mixinextras.injector.wrapoperation.Operation;\n\n',
            'import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;\n',
            '/** Audited against native 3.16.3 server bytecode; untouched outside its frozen book context. */\n',
            '@Mixin(targets = '+quote(s['targetClass'])+', remap = false)\n',
            'public abstract class '+short+' {\n']
    if 'onCast' in s['methods']:
        chunks += ['    @WrapMethod(method = '+quote('onCast'+s['methods']['onCast']['descriptor'])+', remap = false)\n',
                   '    private void arcanum$guardEffect(Level world, int level, LivingEntity caster, CastSource source, MagicData magic, Operation<Void> original) {\n',
                   '        NativeTuningGuards.runEffect('+quote(s['id'])+', world, level, caster, source, magic, () -> { original.call(world, level, caster, source, magic); });\n',
                   '    }\n\n']
    if 'onServerCastTick' in s['methods']:
        chunks += ['    @WrapMethod(method = '+quote('onServerCastTick'+s['methods']['onServerCastTick']['descriptor'])+', remap = false)\n',
                   '    private void arcanum$guardTick(Level world, int level, LivingEntity caster, MagicData magic, Operation<Void> original) {\n',
                   '        NativeTuningGuards.runTick('+quote(s['id'])+', world, level, caster, magic, () -> { original.call(world, level, caster, magic); });\n',
                   '    }\n\n']
    for i,c in enumerate(owned):
        k=c['key']; multiplier='NativeTuningContext.multiplier('+quote(s['id'])+', '+quote(k)+', caster)'
        kind=c['kind']; rt=c['descriptor'][-1]; typ={'F':'float','I':'int','D':'double'}.get(rt,'float')
        box={'float':'Float','int':'Integer','double':'Double'}[typ]
        mode=c['mode']; calc=('NativeScalarMath.amplifier(original, '+multiplier+')' if mode=='amplifier'
                              else 'NativeScalarMath.integer(original, '+multiplier+', '+str(int(c['absoluteCeiling']))+', '+('1' if mode=='count' else '0')+')' if typ=='int'
                              else 'NativeScalarMath.'+('floating' if typ=='float' else 'decimal')+'(original, '+multiplier+')')
        h='arcanum$'+k
        if kind=='getter':
            st=' static' if ' static ' in s['methods'][c['method']]['header'] else ''
            args='LivingEntity caster' if c['descriptor'].startswith('(L') else 'int level, LivingEntity caster'
            chunks += ['    @Inject(method = '+quote(c['method']+c['descriptor'])+', at = @At("RETURN"), cancellable = true, remap = false)\n',
                       '    private'+st+' void '+h+'('+args+', CallbackInfoReturnable<'+box+'> result) {\n',
                       '        '+typ+' original = result.getReturnValue();\n',
                       '        result.setReturnValue('+calc+');\n    }\n\n']
        elif kind=='call_result':
            chunks += ['    @ModifyExpressionValue(method = "onCast", at = @At(value = "INVOKE", target = '+quote(c['atTarget'])+'), remap = false)\n',
                       '    private '+typ+' '+h+'('+typ+' original, @Local(argsOnly = true) LivingEntity caster) {\n',
                       '        return '+calc+';\n    }\n\n']
        elif kind=='effect_duration_arg':
            # Synthetic lambdas can capture caster and target; explicit ordinal
            # selects the original caster, validated against actual descriptor.
            local='@Local(argsOnly = true'+(', ordinal = 0' if 'lambda$' in c['method'] else '')+') LivingEntity caster'
            chunks += ['    @ModifyArg(method = '+quote(c['method'])+', at = @At(value = "INVOKE", target = '+quote(c['atTarget'])+'), index = 1, remap = false)\n',
                       '    private int '+h+'(int original, '+local+') {\n',
                       '        return NativeScalarMath.integer(original, '+multiplier+', 72000, 1);\n    }\n\n']
        elif kind=='range_arg':
            names='{ "checkPreCastConditions", "onCast" }' if c.get('alsoOnCast') else '"checkPreCastConditions"'
            desc=c['atTarget'];args1=re.findall(r'\[*L[^;]+;|\[*[BCDFIJSZ]',desc[desc.index('(')+1:desc.index(')')])
            type1={'I':'int','D':'double','F':'float'}[args1[c['argIndex']]]
            f=('NativeScalarMath.integer(original, '+multiplier+', 128, 1)' if type1=='int' else
               'NativeScalarMath.'+('decimal' if type1=='double' else 'floating')+'(original, '+multiplier+')')
            chunks += ['    @ModifyArg(method = '+names+', at = @At(value = "INVOKE", target = '+quote(desc)+'), index = '+str(c['argIndex'])+', remap = false)\n',
                       '    private '+type1+' '+h+'('+type1+' original, @Local(argsOnly = true) LivingEntity caster) {\n        return '+f+';\n    }\n\n']
        elif kind=='range_scale_arg':
            chunks += ['    @ModifyArg(method = "onCast", at = @At(value = "INVOKE", target = '+quote(c['atTarget'])+', ordinal = 0), index = 0, remap = false)\n',
                       '    private double '+h+'(double original, @Local(argsOnly = true) LivingEntity caster) {\n',
                       '        return NativeScalarMath.decimal(original, '+multiplier+');\n    }\n\n']
        elif kind=='cleanse_box':
            chunks += ['    @WrapOperation(method = "onCast", at = @At(value = "INVOKE", target = '+quote(c['atTarget'])+'), remap = false)\n',
                       '    private AABB '+h+'(Vec3 center, double x, double y, double z, Operation<AABB> original, @Local(argsOnly = true) LivingEntity caster) {\n',
                       '        double scale = '+multiplier+';\n',
                       '        return original.call(center, NativeScalarMath.decimal(x, scale), NativeScalarMath.decimal(y, scale), NativeScalarMath.decimal(z, scale));\n    }\n\n',
                       '    @ModifyArg(method = "checkPreCastConditions", at = @At(value = "INVOKE", target = '+quote(c['previewTarget'])+'), index = 2, remap = false)\n',
                       '    private float arcanum$previewRadius(float original, @Local(argsOnly = true) LivingEntity caster) {\n',
                       '        return NativeScalarMath.floating(original, '+multiplier+');\n    }\n\n']
        else:
            raise AssertionError(kind)
        c['mixin']=short
        if kind=='getter':c['bytecodeEvidence']=s['methods'][c['method']]['bytecode']
        else:c['bytecodeEvidence']=s['methods'].get(c['method'],s['methods'].get('onCast',{})).get('bytecode','')
    chunks.append('}\n')
    (JAVA/'mixin'/f'{short}.java').write_text(''.join(chunks),encoding='utf-8')
    mixins.append(short)

catalog=['package dev.arcanum.irons.nativescalars;\n\n',
         'import java.util.*;\n\n',
         '/** Only actual verified server controls; native defaults remain 1×. */\n',
         'public final class NativeScalarCatalog {\n',
         '    public record Control(String key, String label, String help, double min, double max, double step, double defaultValue, String unit, String nativeUnit, double costExponent) {}\n',
         '    private static final Map<String, List<Control>> CONTROLS = create();\n',
         '    private static Map<String, List<Control>> create() {\n',
         '        var result = new LinkedHashMap<String, List<Control>>();\n']
for s in spells:
    if not s['controls']:continue
    catalog.append('        result.put('+quote(s['id'])+', List.of(\n')
    rows=[]
    for c in s['controls']:
        vals=[quote(c[k]) for k in ('key','label','help')]+[str(float(c[k])) for k in ('min','max','step','defaultValue')]+[quote(c['unit']),quote(c['nativeUnit']),str(float(c['costExponent']))]
        rows.append('                new Control('+', '.join(vals)+')')
    catalog.append(',\n'.join(rows)+'));\n')
catalog += ['        return Collections.unmodifiableMap(result);\n    }\n',
            '    public static Set<String> ids() { return CONTROLS.keySet(); }\n',
            '    public static List<Control> controls(String id) { return CONTROLS.getOrDefault(id, List.of()); }\n',
            '    public static Map<String, Double> defaults(String id) {\n',
            '        var result = new LinkedHashMap<String, Double>();\n',
            '        controls(id).forEach(c -> result.put(c.key(), c.defaultValue()));\n',
            '        return Collections.unmodifiableMap(result);\n    }\n',
            '    public static Map<String, Double> validate(String id, Map<String, Double> values) {\n',
            '        var controls = controls(id);\n',
            '        if (controls.isEmpty() || values == null || !values.keySet().equals(defaults(id).keySet())) throw new IllegalArgumentException("Invalid scalar keys: " + id);\n',
            '        for (var c : controls) {\n',
            '            Double v = values.get(c.key());\n',
            '            if (v == null || !Double.isFinite(v) || v < c.min() - 1e-8 || v > c.max() + 1e-8 || Math.abs((v - c.min()) / c.step() - Math.rint((v - c.min()) / c.step())) > 1e-6) throw new IllegalArgumentException("Invalid scalar value: " + c.key());\n',
            '        }\n',
            '        return Collections.unmodifiableMap(new LinkedHashMap<>(values));\n    }\n',
            '    public static int quote(String id, int nativeBase, Map<String, Double> values) {\n',
            '        var validated = validate(id, values);\n',
            '        double factor = 1;\n',
            '        for (var c : controls(id)) factor *= Math.pow(validated.get(c.key()), c.costExponent());\n',
            '        if (nativeBase <= 0) return 0;\n',
            '        return (int) Math.min(Integer.MAX_VALUE, Math.max(1, Math.ceil(nativeBase * factor)));\n    }\n',
            '    private NativeScalarCatalog() {}\n}\n']
(JAVA/'NativeScalarCatalog.java').write_text(''.join(catalog),encoding='utf-8')
config=dict(required=True,minVersion='0.8',package='dev.arcanum.irons.nativescalars.mixin',compatibilityLevel='JAVA_21',mixins=mixins,injectors={'defaultRequire':1})
(ROOT/'src/main/resources/arcanum.native-scalars.mixins.json').write_text(json.dumps(config,indent=2)+'\n',encoding='utf-8')
for s in spells:del s['methods']
report=dict(version=1,targetJar='irons_spellbooks-1.21.1-3.16.3.jar',
            targetJarSha256=hashlib.sha256((ROOT/'local-mods/irons_spellbooks-1.21.1-3.16.3.jar').read_bytes()).hexdigest(),
            status='implementation_and_static_bytecode_verified; compile_and_runtime_not_yet_run',
            spellCount=len([s for s in spells if s['controls']]),controlCount=sum(len(s['controls']) for s in spells),
            mixinCount=len(mixins),excludedExisting=['irons_spellbooks:fireball','irons_spellbooks:portal'],pending=pending,spells=spells)
(ROOT/'reference/scalar-controls.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
print(json.dumps({k:v for k,v in report.items() if k!='spells'},ensure_ascii=False))
