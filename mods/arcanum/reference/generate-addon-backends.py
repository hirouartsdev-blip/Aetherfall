"""Audited adapters for installed Ironsable 1.2.1 / Wind Spellbooks 1.0.5.
Regenerates only this agent's nativeaddons package, mixin config and metadata.
"""
from pathlib import Path
import json

ROOT = Path(__file__).resolve().parent.parent
JAVA = ROOT / 'src/main/java/dev/arcanum/irons/nativeaddons'
MIXINS = JAVA / 'mixin'
MIXINS.mkdir(parents=True, exist_ok=True)
CAST = '(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/spells/CastSource;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V'
TICK = '(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V'
LIVING = '(ILnet/minecraft/world/entity/LivingEntity;)'
SERVER = 'Lnet/minecraft/server/level/ServerLevel;'
CREATURE = 'Lnet/minecraft/world/entity/LivingEntity;'
VEC = 'Lnet/minecraft/world/phys/Vec3;'
BODY = 'Ldev/ryanhcode/sable/sublevel/ServerSubLevel;'
RAY = 'Lcom/ironsable/core/PhysicsMagic$RayHit;'

spells = []
def spell(id, cls, name):
    s = dict(id=id, target=cls, name_pt_br=name, controls=[])
    spells.append(s)
    return s

def control(s, key, label, unit, help, hooks, effect, min=.5, max=2.):
    c = dict(key=key, label=label, help=help, unit='× do original', native_unit=unit,
             min=min, max=max, step=.1, defaultValue=1., hooks=hooks, evidence=effect)
    s['controls'].append(c)

def constants(methods, values, type='double', ordinal=None):
    return dict(kind='constant', methods=methods if isinstance(methods,list) else [methods],
                values=values, type=type, ordinal=ordinal)

def getter(method, type='float', caster=True, static=False):
    return dict(kind='return', methods=[method], type=type, caster=caster, static=static)

s=spell('ironsable:maelstrom','com.ironsable.spells.MaelstromSpell','Maelstrom')
control(s,'pull_range','Alcance da atração','blocos',
        'Multiplica a distância do cone que alcança criaturas e estruturas; 1× mantém o alcance nativo do nível.',
        [constants('onCast'+CAST,[14.,4.])],
        'onCast calcula o mesmo alcance enviado a suckCreatures, suckStructures e drawInrushCone; SpellWinds.livingAround/PhysicsMagic.bodiesNear usam esse alcance no servidor.')
control(s,'entity_pull','Atração de criaturas','intensidade',
        'Multiplica o impulso que puxa criaturas; preserva a redução de força pela distância.',
        [constants('suckCreatures('+SERVER+CREATURE+VEC+VEC+'DI)V',[.55,.12])],
        'suckCreatures calcula (0.55+0.12*(nível-1))*falloff e o passa a SpellWinds.suck.')
control(s,'ship_pull','Atração de estruturas','intensidade',
        'Multiplica o impulso aplicado às estruturas, mantendo a compensação nativa de massa.',
        [constants('suckStructures('+SERVER+CREATURE+VEC+VEC+'DI)V',[.3,.1])],
        'suckStructures calcula (0.3+0.1*(nível-1))*falloff*massCompensation e aplica PhysicsMagic.impulseOnBody.')

s=spell('ironsable:tempests_grasp','com.ironsable.spells.TempestsGraspSpell','Garra da Tempestade')
control(s,'grab_range','Alcance da captura','blocos',
        'Multiplica a distância para mirar uma criatura ou estrutura durante a canalização.',
        [constants('onServerCastTick'+TICK,[96.,42.])],
        'onServerCastTick envia 96+42*(nível-1) a PhysicsMagic.raycastBody e SpellWinds.findLivingAlongRay.')
control(s,'pull_strength','Força de atração','intensidade',
        'Multiplica a atração da presa e das criaturas próximas; a compensação de massa continua nativa.',
        [constants(['haul('+SERVER+RAY+VEC+'I)V', 'haulPrey('+CREATURE+VEC+'I)V',
                    'suckBystanders('+SERVER+CREATURE+VEC+'DI)V'],[.09,.05])],
        'haul aplica PhysicsMagic.impulseOnBody; haulPrey e suckBystanders aplicam SpellWinds.suck a partir da fórmula 0.09+0.05*(nível-1).')

s=spell('ironsable:downburst','com.ironsable.spells.DownburstSpell','Rajada Descendente')
control(s,'target_range','Alcance para posicionar','blocos',
        'Multiplica a distância até o centro escolhido para a coluna de impacto.',
        [constants('aimPoint('+SERVER+CREATURE+'I)'+VEC,[35.,25.])],
        'aimPoint passa 35+25*(nível-1) a SpellAim.pick; é chamado na marcação e no impacto do servidor.')
control(s,'field_radius','Raio da coluna','blocos',
        'Multiplica o raio horizontal que seleciona as estruturas atingidas e desenha a marcação.',
        [getter('radiusFor(I)D','double',False)],
        'onCast envia radiusFor a bodiesInColumn antes de aplicar o impulso; onServerCastTick usa o mesmo getter na marcação.')
control(s,'column_height','Altura da coluna','blocos',
        'Multiplica a altura vertical usada para alcançar estruturas dentro da coluna.',
        [getter('columnHeightFor(I)D','double',False)],
        'onCast envia columnHeightFor a bodiesInColumn, que consulta a extensão vertical real das estruturas.')
control(s,'slam_strength','Força do impacto','intensidade',
        'Multiplica o impulso para baixo nas estruturas selecionadas; a massa é calculada pelo addon.',
        [constants('onCast'+CAST,[1.8,.4])],
        'onCast aplica o vetor (0,-(1.8+0.4*(nível-1))*mass,0) a PhysicsMagic.impulseOnBody.')

s=spell('ironsable:gyroscopic_spin','com.ironsable.spells.GyroscopicSpinSpell','Giro Giroscópico')
control(s,'target_range','Alcance da estrutura','blocos',
        'Multiplica a distância máxima de mira durante a canalização do giro.',
        [constants('onServerCastTick'+TICK,[20.,8.])],
        'onServerCastTick passa 20+8*(nível-1) a PhysicsMagic.raycastBody.')
control(s,'spin_acceleration','Aceleração do giro','intensidade',
        'Multiplica o torque que acelera o giro, preservando a direção da mira e a inércia nativa.',
        [constants('spin('+SERVER+RAY+VEC+'I)V',[.0004,.00008])],
        'spin calcula aceleração a partir de 0.0004+0.00008*(nível-1), braço de alavanca e spinInertiaOf, depois aplica spinBody.')
control(s,'max_spin_speed','Velocidade máxima de giro','voltas/segundo',
        'Multiplica o limite de voltas por segundo que o addon permite à estrutura.',
        [constants('spin('+SERVER+RAY+VEC+'I)V',[.25,.03])],
        'spin passa (0.25+0.03*(nível-1))*2*pi a PhysicsMagic.constrainSpinToAxis.')

s=spell('ironsable:stasis_lock','com.ironsable.spells.StasisLockSpell','Trava de Estase')
control(s,'target_range','Alcance da estrutura','blocos',
        'Multiplica a distância de mira da estrutura que será imobilizada.',
        [constants('onServerCastTick'+TICK,[40.,15.])],
        'onServerCastTick passa 40+15*(nível-1) a PhysicsMagic.raycastBody.')
control(s,'linear_drag','Freio do movimento','intensidade',
        'Multiplica a fração da velocidade linear removida a cada pulso. Em 2× remove 100%, sem inverter o movimento.',
        [constants('onServerCastTick'+TICK,[.5],ordinal=0)],
        'A primeira constante 0.5 de onServerCastTick é o argumento linear de PhysicsMagic.dampBody; a segunda 0.5 é só halo e não é alterada.')
control(s,'angular_drag','Freio do giro','intensidade',
        'Multiplica a fração da velocidade angular removida a cada pulso; 1× mantém o freio original.',
        [constants('onServerCastTick'+TICK,[.4])],
        'onServerCastTick passa 0.4 como freio angular de PhysicsMagic.dampBody, que soma -velocidade*fração.')

s=spell('ironsable:kinetic_barrier','com.ironsable.spells.KineticBarrierSpell','Barreira Cinética')
control(s,'field_radius','Raio mínimo da barreira','blocos',
        'Amplia o raio mínimo do campo. A barreira sempre mantém o tamanho necessário para envolver a estrutura.',
        [constants('shieldRadius('+BODY+'I)D',[10.,2.])],
        'shieldRadius retorna max((10+2*(nível-1))*fator, hullRadius+3); repelIntruders e broadcastShield usam o mesmo resultado.',min=1.)
control(s,'repulsion_strength','Força de repulsão','intensidade',
        'Multiplica o impulso que afasta outras estruturas, mantendo a compensação nativa de massa.',
        [constants('repelIntruders('+SERVER+BODY+VEC+'DI)V',[.35,.08])],
        'repelIntruders aplica (0.35+0.08*(nível-1))*falloff*massCompensation por PhysicsMagic.impulseOnBody.')

s=spell('ironsable:elastic_tether','com.ironsable.spells.ElasticTetherSpell','Vínculo Elástico')
control(s,'target_range','Alcance dos pontos','blocos',
        'Multiplica a distância para selecionar cada ponto do vínculo entre estruturas ou terreno.',
        [constants('aimAndStick('+SERVER+CREATURE+'I)V',[60.,20.])],
        'aimAndStick envia 60+20*(nível-1) a SpellAim.pick antes de selecionar/vincular as âncoras.')
control(s,'bond_duration','Duração do vínculo','ticks',
        'Multiplica os 8 segundos do vínculo concluído. A duração é gravada no vínculo ao conectar o segundo ponto.',
        [constants('aimAndStick('+SERVER+CREATURE+'I)V',[160],type='int')],
        'aimAndStick passa 160 ticks a GlueBonds.link; o Bond guarda ticksLeft e o servidor o decrementa sem reler o livro.')

s=spell('ironsable:puppet_chains','com.ironsable.core.ChainRules','Correntes de Marionete')
control(s,'hold_duration','Duração máxima da captura','ticks',
        'Multiplica o limite de captura do nível. A duração é fixada quando a corrente nasce e a canalização acompanha esse limite.',
        [getter('holdTicks(I)I','int',False,True)],
        'PuppetChains$Grip.<init> guarda ChainRules.holdTicks no campo final holdTicks; PuppetChains.hold compara phaseTicks com esse campo. castTicks usa o mesmo getter mais 20 ticks de voo.')

wind='net.raptorzizi.wind_spellbooks.spells.wind.'
s=spell('wind_spellbooks:wind_jump',wind+'WindJumpSpell','Salto do Vento')
control(s,'jump_strength','Força do salto','intensidade',
        'Multiplica o impulso de lançamento, incluindo a componente vertical. Não altera o tempo de queda lenta.',
        [getter('getJumpStrength'+LIVING+'F')],
        'onCast escala o vetor de salto com getJumpStrength, grava ImpulseCastData e aplica setDeltaMovement no servidor.')
control(s,'slow_fall_duration','Duração da queda lenta','ticks',
        'Multiplica a duração do efeito de queda lenta aplicado no lançamento; 1× mantém 100 ticks por nível.',
        [getter('getFloatDuration'+LIVING+'I','int')],
        'onCast usa getFloatDuration nos dois MobEffectInstance de SLOW_FALLING nativos; os valores ficam armazenados nos efeitos.')

s=spell('wind_spellbooks:tornado',wind+'TornadoSpell','Tornado')
control(s,'tornado_radius','Raio do tornado','blocos',
        'Multiplica o raio nativo de atração do tornado. Mantém a física e a aparência já usadas pelo addon.',
        [getter('getRadius'+LIVING+'F')],
        'onCast chama TornadoEntity.setRadius(getRadius), capturando o valor antes de adicionar a entidade ao servidor.')
control(s,'tornado_damage','Dano do tornado','pontos',
        'Multiplica o dano nativo de cada acerto do tornado; não altera a frequência dos acertos.',
        [getter('getDamage'+LIVING+'F')],
        'onCast chama TornadoEntity.setDamage(getDamage); a entidade usa o campo damage no dano posterior.')
control(s,'tornado_duration','Duração do tornado','ticks',
        'Multiplica o tempo de existência do tornado nativo, fixado no lançamento.',
        [getter('getDuration(I)I','int',False)],
        'onCast chama TornadoEntity.setDuration(getDuration); a entidade guarda o tempo e se remove pelo limite nativo.')

s=spell('wind_spellbooks:iron_slash',wind+'IronSlashSpell','Corte de Ferro')
control(s,'dash_distance','Distância da investida','blocos',
        'Multiplica a distância de mira usada pela investida e pelo corte. A verificação nativa de obstáculos continua ativa.',
        [getter('getDistance'+LIVING+'F')],
        'onCast usa getDistance no raycast/clip do destino, cria IronSlashEntity no segmento e realiza performDash.')
control(s,'damage','Dano do corte','pontos',
        'Multiplica o dano enviado à entidade do corte, incluindo as condições elementais do addon.',
        [getter('getDamage'+LIVING+'F')],
        'onCast passa getDamage ao construtor de IronSlashEntity antes de adicioná-la ao servidor.')

s=spell('wind_spellbooks:aeropic',wind+'AeropicSpell','Aeropic')
control(s,'damage','Dano da acrobacia','pontos',
        'Multiplica o dano que a acrobacia grava no efeito nativo; o addon arredonda esse dano para inteiro.',
        [getter('getDamage'+LIVING+'F')],
        'onCast aplica ACROBATICS com amplifier=getDamageInt; getDamageInt chama getDamage uma vez e trunca o resultado.')
control(s,'dash_strength','Força da investida','intensidade',
        'Multiplica o impulso direcional da acrobacia. Mantém o pequeno impulso vertical nativo e a mistura com o movimento atual.',
        [constants('onCast'+CAST,[3.],type='float')],
        'onCast escala o vetor de mira por 3*((15+spellPower)/20), aplica correção vertical e mistura com a velocidade atual antes de setDeltaMovement. getRecastCount é apenas informação/validação e não foi exposto.')

s=spell('wind_spellbooks:almighty_push',wind+'AlmightyPushSpell','Empurrão Todo Poderoso')
control(s,'field_radius','Raio do campo','blocos',
        'Multiplica o raio do campo que afasta criaturas próximas.',
        [getter('getRange'+LIVING+'F')],
        'onCast chama AlmightyPushEntity.setRadius(getRange) antes de adicionar a entidade ao servidor.')
control(s,'push_strength','Força do empurrão','intensidade',
        'Multiplica a força de empurrão guardada no campo; a física do addon continua a aplicar o impulso.',
        [getter('getStrength'+LIVING+'F')],
        'onCast grava AlmightyPushEntity.strength=getStrength para os impulsos posteriores da entidade.')
control(s,'field_duration','Duração do campo','ticks',
        'Multiplica o tempo de existência do campo, fixado ao conjurar.',
        [getter('getDuration(I)I','int',False)],
        'onCast chama AlmightyPushEntity.setLifetime(getDuration); o tempo fica guardado na entidade.')

s=spell('wind_spellbooks:wind_blade',wind+'WindBladeSpell','Lâmina do Vento')
control(s,'damage','Dano da lâmina','pontos',
        'Multiplica o dano gravado no projétil da lâmina de vento.',
        [getter('getDamage'+LIVING+'F')],
        'onCast chama WindBladeProjectile.setDamage(getDamage) antes de lançar e adicionar o projétil ao servidor.')

s=spell('wind_spellbooks:tailwind',wind+'TailwindSpell','Vento de Cauda')
control(s,'effect_duration','Duração do efeito','ticks',
        'Multiplica a duração do efeito nativo de vento de cauda; mantém os bônus correspondentes ao nível original.',
        [constants('onCast'+CAST,[20.],type='float')],
        'onCast cria MobEffectInstance(TAILWIND,(int)(getSpellPower*20),nível-1,...). Altera só o multiplicador de duração usado nesse construtor.')

def jstring(value):
    return json.dumps(value,ensure_ascii=False)

config=[]
callback_methods = {
    'ironsable:maelstrom': ['onCast'], 'ironsable:tempests_grasp': ['onServerCastTick'],
    'ironsable:downburst': ['onCast', 'onServerCastTick'], 'ironsable:gyroscopic_spin': ['onServerCastTick'],
    'ironsable:stasis_lock': ['onServerCastTick'], 'ironsable:kinetic_barrier': ['onServerCastTick'],
    'ironsable:elastic_tether': ['onCast'],
    'wind_spellbooks:wind_jump': ['onCast'], 'wind_spellbooks:tornado': ['onCast'],
    'wind_spellbooks:iron_slash': ['onCast', 'onServerCastTick'],
    'wind_spellbooks:aeropic': ['onCast'], 'wind_spellbooks:almighty_push': ['onCast'],
    'wind_spellbooks:wind_blade': ['onCast'], 'wind_spellbooks:tailwind': ['onCast'],
}

def guard_code(spell_id, callbacks):
    code=[]
    for callback in callbacks:
        cast=callback=='onCast'
        params='Level world, int level, LivingEntity caster, '+('CastSource source, ' if cast else '')+'MagicData magic, Operation<Void> original'
        args='world, level, caster, '+('source, ' if cast else '')+'magic'
        helper='runEffect' if cast else 'runTick'
        code += ['', '    @WrapMethod(method = '+jstring(callback+(CAST if cast else TICK))+', remap = false)',
                 '    private void arcanum$guard'+('Effect' if cast else 'Tick')+'('+params+') {',
                 '        NativeTuningGuards.'+helper+'('+jstring(spell_id)+', '+args+',',
                 '                () -> original.call('+args+'));', '    }']
    return code

for s in spells:
    short=s['id'].split(':')[1]
    classname=''.join(x.capitalize() for x in short.split('_'))+'TuningMixin'
    config.append(classname)
    code=['package dev.arcanum.irons.nativeaddons.mixin;','',
          'import dev.arcanum.irons.nativeaddons.NativeAddonTuning;',
          'import dev.arcanum.irons.nativetuning.NativeTuningGuards;',
          'import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;',
          'import com.llamalad7.mixinextras.injector.wrapoperation.Operation;',
          'import io.redspace.ironsspellbooks.api.magic.MagicData;',
          'import io.redspace.ironsspellbooks.api.spells.CastSource;',
          'import net.minecraft.world.level.Level;',
          'import net.minecraft.world.entity.LivingEntity;',
          'import org.spongepowered.asm.mixin.Mixin;',
          'import org.spongepowered.asm.mixin.Pseudo;',
          'import org.spongepowered.asm.mixin.injection.At;',
          'import org.spongepowered.asm.mixin.injection.Constant;',
          'import org.spongepowered.asm.mixin.injection.Inject;',
          'import org.spongepowered.asm.mixin.injection.ModifyConstant;',
          'import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;','',
          '/** Optional addon; only primitive values and base-game caster types cross this adapter. */',
          '@Pseudo','@Mixin(targets = '+jstring(s['target'])+', remap = false)',
          'public abstract class '+classname+' {']
    for c in s['controls']:
        for n,h in enumerate(c['hooks']):
            handler='arcanum$'+c['key']+('_'+str(n) if n else '')
            c['mixin']=classname
            methods=', '.join(jstring(x) for x in h['methods'])
            if h['kind']=='constant':
                constants_java=[]
                for v in h['values']:
                    suffix={'double':'d','float':'f','int':''}[h['type']]
                    number=str(v)+suffix
                    ordinal='' if h['ordinal'] is None else ', ordinal = '+str(h['ordinal'])
                    constants_java.append('@Constant('+h['type']+'Value = '+number+ordinal+')')
                count=len(h['methods'])*len(h['values'])
                code += ['', '    @ModifyConstant(method = {'+methods+'},',
                         '            constant = {'+', '.join(constants_java)+'}, require = '+str(count)+', expect = '+str(count)+', remap = false)',
                         '    private '+h['type']+' '+handler+'('+h['type']+' nativeValue) {']
                if h['type']=='int':
                    expr='NativeAddonTuning.ticks(nativeValue, '+jstring(s['id'])+', '+jstring(c['key'])+', null)'
                elif h['type']=='float':
                    expr='NativeAddonTuning.scale(nativeValue, '+jstring(s['id'])+', '+jstring(c['key'])+', null)'
                else:
                    expr='NativeAddonTuning.scale(nativeValue, '+jstring(s['id'])+', '+jstring(c['key'])+')'
                code += ['        return '+expr+';','    }']
            else:
                result={'float':'Float','double':'Double','int':'Integer','recasts':'Integer'}[h['type']]
                static='static ' if h['static'] else ''
                params='int spellLevel, '+('LivingEntity caster, ' if h['caster'] else '')+'CallbackInfoReturnable<'+result+'> cir'
                caster='caster' if h['caster'] else 'null'
                code += ['', '    @Inject(method = {'+methods+'}, at = @At("RETURN"), cancellable = true, require = 1, remap = false)',
                         '    private '+static+'void '+handler+'('+params+') {']
                if h['type']=='double':
                    expr='NativeAddonTuning.scale(cir.getReturnValueD(), '+jstring(s['id'])+', '+jstring(c['key'])+')'
                else:
                    method={'float':'scale','int':'ticks','recasts':'recasts'}[h['type']]
                    ret='F' if h['type']=='float' else 'I'
                    expr='NativeAddonTuning.'+method+'(cir.getReturnValue'+ret+'(), '+jstring(s['id'])+', '+jstring(c['key'])+', '+caster+')'
                code += ['        cir.setReturnValue('+expr+');','    }']
    code += guard_code(s['id'], callback_methods.get(s['id'],[]))
    s['callback_target'] = 'com.ironsable.spells.PuppetChainsSpell' if s['id']=='ironsable:puppet_chains' else s['target']
    callbacks = ['onServerCastTick'] if s['id']=='ironsable:puppet_chains' else callback_methods.get(s['id'],[])
    s['guarded_callbacks'] = [name+(CAST if name=='onCast' else TICK) for name in callbacks]
    code += ['}','']
    (MIXINS/(classname+'.java')).write_text('\n'.join(code),encoding='utf-8')

# The duration getter belongs to ChainRules, but the captured spell callback belongs
# to PuppetChainsSpell and must receive its own optional authorization guard.
chain_guard='PuppetChainsCallbackGuardMixin'
config.append(chain_guard)
code=['package dev.arcanum.irons.nativeaddons.mixin;', '',
      'import dev.arcanum.irons.nativetuning.NativeTuningGuards;',
      'import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;',
      'import com.llamalad7.mixinextras.injector.wrapoperation.Operation;',
      'import io.redspace.ironsspellbooks.api.magic.MagicData;',
      'import io.redspace.ironsspellbooks.api.spells.CastSource;',
      'import net.minecraft.world.entity.LivingEntity;',
      'import net.minecraft.world.level.Level;',
      'import org.spongepowered.asm.mixin.Mixin;', 'import org.spongepowered.asm.mixin.Pseudo;', '',
      '@Pseudo', '@Mixin(targets = "com.ironsable.spells.PuppetChainsSpell", remap = false)',
      'public abstract class '+chain_guard+' {']
code += guard_code('ironsable:puppet_chains',['onServerCastTick'])
code += ['}', '']
(MIXINS/(chain_guard+'.java')).write_text('\n'.join(code),encoding='utf-8')

entries=[]
for s in spells:
    ctrls=[]
    for c in s['controls']:
        args=[jstring(c[x]) for x in ('key','label','help','unit')]+[str(c[x]) for x in ('min','max','step','defaultValue')]
        ctrls.append('new Control('+', '.join(args)+')')
    entries.append('            Map.entry('+jstring(s['id'])+', List.of(\n                    '+',\n                    '.join(ctrls)+'))')
names=',\n'.join('            Map.entry('+jstring(s['id'])+', '+jstring(s['name_pt_br'])+')' for s in spells)
catalog='''package dev.arcanum.irons.nativeaddons;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Only controls proven to reach an installed native server effect belong here. */
public final class NativeAddonCatalog {
    public record Control(String key, String label, String help, String unit,
                          double min, double max, double step, double defaultValue) {}

    private static final Map<String, List<Control>> CONTROLS = Map.ofEntries(
'''+',\n'.join(entries)+''');

    private static final Map<String, String> NAMES = Map.ofEntries(
'''+names+''');

    private NativeAddonCatalog() {}

    public static List<Control> controls(String spellId) {
        return CONTROLS.getOrDefault(spellId, List.of());
    }

    public static Set<String> spellIds() { return CONTROLS.keySet(); }

    public static String name(String spellId) { return NAMES.getOrDefault(spellId, spellId); }
}
'''
(JAVA/'NativeAddonCatalog.java').write_text(catalog,encoding='utf-8')
resource=ROOT/'src/main/resources/arcanum.native-addons.mixins.json'
resource.write_text(json.dumps(dict(required=True,minVersion='0.8',package='dev.arcanum.irons.nativeaddons.mixin',
    compatibilityLevel='JAVA_21',mixins=config,injectors=dict(defaultRequire=1)),indent=2)+'\n',encoding='utf-8')
manifest=dict(schema=1,scope='Backend hooks implemented; integration compile/runtime validation belongs to root.',
    addon_versions={'ironsable':'1.2.1','wind_spellbooks':'1.0.5'},
    addon_sha256={'ironsable':'72A39822D77F94D9C128FC94D9D436A8C95BC84CF12CFCBE0BC697FD62B9C93D',
                  'wind_spellbooks':'2B3507ABFA36DF18BD49B289778CE59D1C3E3D9DC10B4E7AAE4CBE0756815D40'},
    controls=sum(len(s['controls']) for s in spells),spells=spells)
(ROOT/'reference/addon-controls.json').write_text(json.dumps(manifest,indent=2,ensure_ascii=False)+'\n',encoding='utf-8')
print(json.dumps({'spells':len(spells),'controls':manifest['controls'],'mixins':len(config)}))
