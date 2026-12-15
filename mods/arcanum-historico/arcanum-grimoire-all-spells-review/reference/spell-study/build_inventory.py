from pathlib import Path
import collections
import hashlib
import json
import re
import struct
import zipfile

ROOT = Path(__file__).resolve().parents[3]
OUT = Path(__file__).resolve().parent
IRON_JAR = ROOT / 'local-mods/irons_spellbooks-1.21.1-3.16.3.jar'
IRON_ZIP = Path(r'C:\Users\Alan\Downloads\irons-spells-n-spellbooks-1.21.zip')
PROFILE = Path(r'C:\Users\Alan\curseforge\minecraft\Instances\Minezinho\mods')


def class_metadata(data):
    pos = 8
    count = struct.unpack_from('>H', data, pos)[0]
    pos += 2
    cp = [None] * count
    i = 1
    while i < count:
        tag = data[pos]
        pos += 1
        if tag == 1:
            length = struct.unpack_from('>H', data, pos)[0]
            pos += 2
            cp[i] = data[pos:pos+length].decode('utf-8', errors='replace')
            pos += length
        elif tag in (3, 4): pos += 4
        elif tag in (5, 6): pos += 8; i += 1
        elif tag in (7, 8, 16, 19, 20): pos += 2
        elif tag in (9, 10, 11, 12, 17, 18): pos += 4
        elif tag == 15: pos += 3
        else: raise ValueError(tag)
        i += 1
    pos += 6
    n = struct.unpack_from('>H', data, pos)[0]
    pos += 2 + 2 * n
    names = []
    for section in ('fields', 'methods'):
        n = struct.unpack_from('>H', data, pos)[0]
        pos += 2
        for _ in range(n):
            _, name_i, _, attrs = struct.unpack_from('>HHHH', data, pos)
            pos += 8
            if section == 'methods': names.append(cp[name_i])
            for _ in range(attrs):
                _, length = struct.unpack_from('>HI', data, pos)
                pos += 6 + length
    return set(x for x in cp if isinstance(x, str)), set(names)


def evidence(text, source_path, selector, methods=None):
    lines = text.splitlines()
    found = []
    if selector.startswith('@'):
        method = selector[1:]
        assert methods is None or method in methods, (source_path, method, 'missing in JAR')
        definition = re.compile(r'\b(?:public|private|protected)\s+(?:static\s+|final\s+)*(?:float|int|double|long)\s+' + re.escape(method) + r'\s*\(')
        for i, line in enumerate(lines):
            if definition.search(line) and not line.strip().startswith('//'):
                end = i
                braces = 0
                started = False
                for end in range(i, min(i + 18, len(lines))):
                    braces += lines[end].count('{') - lines[end].count('}')
                    started = started or '{' in lines[end]
                    if started and braces <= 0: break
                found.append({'source': source_path, 'line': i + 1, 'code': '\n'.join(lines[i:end+1]), 'jar_method_verified': methods is not None})
        usages = [(i, line) for i, line in enumerate(lines) if re.search(r'\b' + re.escape(method) + r'\s*\(', line) and not definition.search(line) and not line.strip().startswith('//')]
        for i, line in usages[-3:]:
            found.append({'source': source_path, 'line': i + 1, 'code': line.strip(), 'role': 'use'})
    else:
        pattern = re.compile(selector)
        for i, line in enumerate(lines):
            if pattern.search(line) and not line.strip().startswith('//'):
                found.append({'source': source_path, 'line': i + 1, 'code': line.strip()})
                if len(found) >= 5: break
    assert found, (source_path, selector, 'no source evidence')
    return found


# Labels are curated per behavior. Selectors refer to concrete code, never ordinal placeholders.
# None of these candidate entries automatically becomes a working editor control.
SPEC = {
    'acupuncture': ('projeteis_multiplos', [('needle_count', 'Quantidade de agulhas', 'agulhas', '@getCount'), ('damage', 'Dano de cada agulha', 'pontos', '@getDamage')]),
    'blood_needles': ('projeteis_multiplos', [('needle_count', 'Quantidade de agulhas', 'agulhas', '@getCount'), ('damage', 'Dano de cada agulha', 'pontos', '@getDamage'), ('lifesteal', 'Roubo de vida', 'proporção', r'setLifestealPercent')]),
    'blood_slash': ('projetil', [('damage', 'Dano do corte', 'pontos', r'setDamage\(getSpellPower'), ('lifesteal', 'Roubo de vida', 'proporção', r'setLifestealPercent')]),
    'blood_step': ('mobilidade', [('teleport_distance', 'Distância do teletransporte', 'blocos', '@getDistance'), ('invisibility_duration', 'Duração da invisibilidade', 'ticks', r'TRUE_INVISIBILITY, 100')]),
    'devour': ('projetil', [('damage', 'Dano da mordida', 'pontos', '@getDamage'), ('health_bonus', 'Bônus de vida ao abater', 'pontos', '@getHpBonus')]),
    'heartstop': ('efeito_pessoal', [('effect_duration', 'Duração de Parada Cardíaca', 'ticks', r'new MobEffectInstance.*HEARTSTOP')]),
    'raise_dead': ('invocacao', [('summon_count', 'Quantidade de mortos-vivos', 'criaturas', '@getSummonCount'), ('summon_duration', 'Duração da invocação', 'ticks', r'int summonTime')]),
    'ray_of_siphoning': ('feixe_canalizado', [('beam_range', 'Alcance do raio', 'blocos', '@getRange'), ('pulse_damage', 'Dano de cada pulso', 'pontos', '@getTickDamage')]),
    'sacrifice': ('alvo_area', [('damage', 'Dano do sacrifício', 'pontos', '@getDamage'), ('explosion_radius', 'Raio do sacrifício', 'blocos', '@getRadius')]),
    'wither_skull': ('projetil', [('damage', 'Dano do crânio', 'pontos', '@getDamage')]),
    'abyssal_shroud': ('efeito_pessoal', [('effect_duration', 'Duração do manto', 'ticks', r'new MobEffectInstance.*ABYSSAL_SHROUD')]),
    'eldritch_blast': ('raio_instantaneo', [('beam_range', 'Alcance do raio', 'blocos', '@getRange'), ('damage', 'Dano do raio', 'pontos', '@getDamage'), ('cast_count', 'Quantidade de disparos', 'disparos', '@getRecastCount')]),
    'planar_sight': ('percepcao', [('effect_duration', 'Duração da visão', 'ticks', r'new MobEffectInstance.*PLANAR_SIGHT')]),
    'pocket_dimension': ('utilidade_dimensional', []),
    'sculk_tentacles': ('area_em_aneis', [('damage', 'Dano dos tentáculos', 'pontos', '@getDamage'), ('ring_count', 'Quantidade de anéis', 'anéis', '@getRings')]),
    'sonic_boom': ('raio_instantaneo', [('beam_range', 'Alcance da onda sônica', 'blocos', '@getRange'), ('damage', 'Dano da onda sônica', 'pontos', '@getDamage')]),
    'telekinesis': ('controle_canalizado', [('grab_range', 'Alcance para agarrar', 'blocos', '@getRange')]),
    'arcane_shackle': ('projetil_controle', [('chain_health', 'Resistência da corrente', 'pontos de vida', '@getChainHealth'), ('chain_duration', 'Duração da prisão', 'ticks', '@getChainDuration'), ('leash_radius', 'Distância permitida ao preso', 'blocos', '@getLashRadius')]),
    'black_hole': ('area_controle', [('field_radius', 'Raio do buraco negro', 'blocos', '@getRadius'), ('damage', 'Dano do buraco negro', 'pontos', '@getDamage')]),
    'counterspell': ('alvo_utilidade', [('target_range', 'Alcance para interromper', 'blocos', r'normalize\(\)\.scale\(80\)')]),
    'dragon_breath': ('sopro_canalizado', [('damage', 'Dano do sopro', 'pontos', '@getDamage')]),
    'echoing_strikes': ('efeito_pessoal', [('echo_count', 'Quantidade de golpes extras', 'golpes', '@getHitCount'), ('effect_duration', 'Duração dos golpes ecoantes', 'ticks', r'ECHOING_STRIKES, 2 \* 20 \* 60')]),
    'evasion': ('efeito_pessoal', [('effect_duration', 'Duração da evasão', 'ticks', r'EVASION, 60 \* 20'), ('dodge_count', 'Quantidade de esquivas', 'esquivas', r'EVASION,.*getSpellPower')]),
    'gravity_fissure': ('area_movel_controle', [('field_radius', 'Raio da fissura', 'blocos', '@getRadius'), ('field_duration', 'Duração da fissura', 'ticks', '@getDurationTicks'), ('travel_speed', 'Velocidade de avanço', 'blocos/tick', r'setDeltaMovement.*scale\(\.2\)')]),
    'magic_arrow': ('projetil', [('damage', 'Dano da flecha', 'pontos', r'setDamage\(getSpellPower')]),
    'magic_missile': ('projetil', [('damage', 'Dano do míssil', 'pontos', '@getDamage')]),
    'portal': ('portal_duplo', [('portal_size', 'Tamanho do portal', 'multiplicador', r'new PortalEntity'), ('portal_duration', 'Duração do par de portais', 'ticks', '@getPortalDuration'), ('placement_range', 'Alcance para posicionar', 'blocos', '@getCastDistance')]),
    'recall': ('utilidade_dimensional', []),
    'shadow_slash': ('mobilidade_ataque', [('damage', 'Dano do corte sombrio', 'pontos', '@getDamage')]),
    'starfall': ('bombardeio_area', [('damage', 'Dano de cada estrela', 'pontos', '@getDamage'), ('target_radius', 'Raio da área marcada', 'blocos', '@getRadius')]),
    'summon_ender_chest': ('utilidade_inventario', []),
    'summon_swords': ('invocacao', [('health_bonus', 'Bônus de vida das espadas', 'pontos', '@getHealthBonus'), ('damage_bonus', 'Bônus de dano das espadas', 'pontos', '@getDamageBonus')]),
    'teleport': ('mobilidade', [('teleport_distance', 'Distância do teletransporte', 'blocos', '@getDistance')]),
    'arrow_volley': ('bombardeio_area', [('arrow_count', 'Quantidade de flechas', 'flechas', '@getCount'), ('row_count', 'Quantidade de fileiras', 'fileiras', '@getRows'), ('damage', 'Dano de cada flecha', 'pontos', '@getDamage')]),
    'chain_creeper': ('projeteis_multiplos', [('head_count', 'Quantidade de cabeças', 'cabeças', '@getCount'), ('damage', 'Dano de cada cabeça', 'pontos', '@getDamage')]),
    'fang_strike': ('area_linha', [('fang_count', 'Quantidade de presas', 'presas', '@getCount'), ('damage', 'Dano das presas', 'pontos', '@getDamage')]),
    'fang_swirl': ('area_persistente', [('placement_range', 'Alcance para posicionar', 'blocos', '@getRange'), ('field_radius', 'Raio do redemoinho', 'blocos', '@getSwirlRadius'), ('field_duration', 'Duração do redemoinho', 'ticks', '@getSwirlDurationTicks'), ('damage', 'Dano das presas', 'pontos', '@getDamage')]),
    'fang_ward': ('area_em_aneis', [('ring_count', 'Quantidade de anéis', 'anéis', '@getRings'), ('damage', 'Dano das presas', 'pontos', '@getDamage')]),
    'firecracker': ('projetil', [('travel_range', 'Alcance do estalinho', 'blocos', '@getRange'), ('damage', 'Dano do estalinho', 'pontos', '@getDamage')]),
    'gust': ('projetil_controle', [('travel_range', 'Alcance da rajada', 'blocos', '@getRange'), ('push_strength', 'Força de empurrão', 'intensidade', '@getStrength')]),
    'invisibility': ('efeito_pessoal', [('effect_duration', 'Duração da invisibilidade', 'ticks', '@getDuration')]),
    'lob_creeper': ('projetil', [('damage', 'Dano da explosão', 'pontos', '@getDamage')]),
    'scapegoat': ('invocacao_controle', [('placement_range', 'Alcance para posicionar o bode', 'blocos', '@getRange'), ('summon_health', 'Vida do bode', 'pontos', '@getGoatHealth'), ('summon_duration', 'Duração da invocação', 'ticks', r'setDurationRemaining')]),
    'shield': ('barreira', [('shield_health', 'Resistência do escudo', 'pontos de vida', '@getShieldHP')]),
    'slow': ('efeito_alvo', [('effect_duration', 'Duração da lentidão', 'ticks', '@getDuration'), ('effect_intensity', 'Intensidade da lentidão', 'nível do efeito', '@getAmplifier')]),
    'spectral_hammer': ('utilidade_escavacao', [('mining_depth', 'Profundidade da escavação', 'blocos', '@getDepth'), ('mining_radius', 'Raio da escavação', 'blocos', '@getRadius')]),
    'summon_horse': ('invocacao_montaria', [('horse_speed', 'Velocidade do cavalo', 'atributo de movimento', r'float speed ='), ('horse_jump', 'Força do salto', 'atributo de salto', r'float jump ='), ('horse_health', 'Vida do cavalo', 'pontos', r'float health ='), ('summon_duration', 'Duração da invocação', 'ticks', r'int summonTime')]),
    'summon_vex': ('invocacao', [('summon_count', 'Quantidade de Vex', 'criaturas', '@getSummonCount'), ('summon_duration', 'Duração da invocação', 'ticks', r'int summonTime')]),
    'throw': ('projetil_item', [('damage', 'Dano do item arremessado', 'pontos', '@getDamage')]),
    'wololo': ('utilidade_cor', [('wool_color', 'Cor da lã', 'cor', r'sheep.setColor')]),
    'blaze_storm': ('projeteis_canalizados', [('damage', 'Dano de cada projétil', 'pontos', '@getDamage')]),
    'burning_dash': ('mobilidade_ataque', [('damage', 'Dano da investida', 'pontos', '@getDamage')]),
    'fire_arrow': ('projetil_area', [('damage', 'Dano da flecha', 'pontos', '@getDamage'), ('explosion_radius', 'Raio da explosão', 'blocos', '@getRadius')]),
    'fire_breath': ('sopro_canalizado', [('damage', 'Dano do sopro', 'pontos', '@getDamage')]),
    'fireball': ('projetil_area', [('damage', 'Dano da explosão', 'pontos', '@getDamage'), ('explosion_radius', 'Raio da explosão', 'blocos', '@getRadius')]),
    'firebolt': ('projetil', [('damage', 'Dano da seta', 'pontos', '@getDamage')]),
    'flaming_barrage': ('projeteis_multiplos', [('cast_count', 'Quantidade de disparos', 'disparos', '@getRecastCount'), ('damage', 'Dano de cada projétil', 'pontos', '@getDamage')]),
    'flaming_strike': ('ataque_proximo', [('damage', 'Dano do golpe', 'pontos', '@getDamage')]),
    'heat_surge': ('area_efeito', [('effect_radius', 'Raio da onda de calor', 'blocos', '@getRadius'), ('effect_duration', 'Duração da fragilidade', 'ticks', '@getDuration'), ('effect_intensity', 'Intensidade da fragilidade', 'nível do efeito', '@getRendAmplifier')]),
    'magma_bomb': ('projetil_area', [('damage', 'Dano do impacto', 'pontos', '@getDamage'), ('field_radius', 'Raio da área de magma', 'blocos', '@getRadius'), ('field_damage', 'Dano da área de magma', 'pontos', '@getAoeDamage')]),
    'raise_hell': ('area_multiplos_pilares', [('pillar_count', 'Quantidade de conjurações', 'conjurações', '@getRecastCount'), ('pillar_radius', 'Raio do pilar', 'blocos', '@getRadius'), ('damage', 'Dano do pilar', 'pontos', '@getDamage')]),
    'scorch': ('area_persistente', [('damage', 'Dano do impacto', 'pontos', '@getDamage'), ('field_radius', 'Raio da área incendiada', 'blocos', '@getRadius'), ('field_duration', 'Duração do fogo no chão', 'ticks', r'fire.setDuration')]),
    'soulfire_ray': ('raio_instantaneo', [('beam_range', 'Alcance do raio', 'blocos', '@getRange'), ('damage', 'Dano do raio', 'pontos', '@getDamage')]),
    'wall_of_fire': ('barreira_area', [('wall_length', 'Comprimento da muralha', 'blocos', '@getWallLength'), ('damage', 'Dano da muralha', 'pontos', '@getDamage')]),
    'angel_wing': ('mobilidade_voo', [('flight_duration', 'Duração do voo', 'ticks', '@getEffectDuration')]),
    'blessing_of_life': ('cura_alvo', [('healing', 'Cura do alvo', 'pontos de vida', r'float healAmount = getSpellPower')]),
    'cleanse': ('area_utilidade', [('cleanse_radius', 'Raio da purificação', 'blocos', r'float radius = 3')]),
    'cloud_of_regeneration': ('cura_area', [('healing', 'Cura por pulso', 'pontos de vida', '@getHealing'), ('healing_radius', 'Raio da cura', 'blocos', r'public static final float radius = 5')]),
    'divine_smite': ('ataque_proximo', [('damage', 'Dano do golpe', 'pontos', '@getDamage')]),
    'fortify': ('area_efeito', [('effect_radius', 'Raio da fortificação', 'blocos', r'public static final float radius = 8'), ('effect_duration', 'Duração da fortificação', 'ticks', r'FORTIFY, 20 \* 120')]),
    'greater_heal': ('cura_pessoal', []),
    'guiding_bolt': ('projetil', [('damage', 'Dano da seta', 'pontos', '@getDamage')]),
    'haste': ('efeito_alvo', [('effect_duration', 'Duração da pressa', 'ticks', '@getDuration'), ('effect_intensity', 'Intensidade da pressa', 'nível do efeito', '@getAmplifier')]),
    'heal': ('cura_pessoal', [('healing', 'Vida recuperada', 'pontos de vida', r'float healAmount = getSpellPower')]),
    'healing_circle': ('cura_area_persistente', [('healing', 'Cura por pulso', 'pontos de vida', '@getHealing'), ('healing_radius', 'Raio do círculo', 'blocos', '@getRadius'), ('field_duration', 'Duração do círculo', 'ticks', '@getDuration')]),
    'sunbeam': ('feixe_persistente', [('damage', 'Dano do raio solar', 'pontos', '@getDamage')]),
    'wisp': ('projetil_guiado', [('target_range', 'Alcance para selecionar alvo', 'blocos', r'preCastTargetHelper.*48'), ('damage', 'Dano do fogo-fátuo', 'pontos', r'new WispEntity.*getSpellPower')]),
    'blizzard': ('area_movel', [('field_radius', 'Raio da nevasca', 'blocos', '@getRadius'), ('field_duration', 'Duração da nevasca', 'ticks', '@getDurationTicks'), ('travel_speed', 'Velocidade de avanço', 'blocos/tick', r'setDeltaMovement.*scale\(0.05f\)')]),
    'cone_of_cold': ('sopro_canalizado', [('damage', 'Dano do cone de frio', 'pontos', '@getDamage')]),
    'frost_step': ('mobilidade_ataque', [('teleport_distance', 'Distância do passo', 'blocos', '@getDistance'), ('damage', 'Dano na chegada', 'pontos', '@getDamage')]),
    'frostbite': ('efeito_pessoal', [('effect_duration', 'Duração da geladura', 'ticks', r'new MobEffectInstance.*FROSTBITTEN_STRIKES'), ('damage', 'Dano adicional de gelo', 'pontos', '@getDamage')]),
    'frostwave': ('area_efeito', [('effect_radius', 'Raio da onda de gelo', 'blocos', '@getRadius'), ('effect_duration', 'Duração do resfriamento', 'ticks', '@getDuration')]),
    'ice_block': ('queda_alvo', [('damage', 'Dano do bloco', 'pontos', '@getDamage')]),
    'ice_spikes': ('area_linha', [('spike_count', 'Quantidade de espinhos', 'espinhos', '@getCount'), ('damage', 'Dano do espinho final', 'pontos', '@getDamage')]),
    'ice_tomb': ('barreira_cura', [('tomb_duration', 'Duração da tumba', 'ticks', '@getDuration'), ('healing', 'Vida recuperada na tumba', 'pontos de vida', '@getHealing')]),
    'icicle': ('projetil', [('damage', 'Dano da estalactite', 'pontos', '@getDamage')]),
    'ray_of_frost': ('raio_instantaneo', [('beam_range', 'Alcance do raio', 'blocos', '@getRange'), ('damage', 'Dano do raio', 'pontos', '@getDamage'), ('freeze_duration', 'Tempo de congelamento aplicado', 'ticks', '@getFreezeTime')]),
    'snowball': ('projetil_area_efeito', [('effect_radius', 'Raio do resfriamento', 'blocos', '@getRadius'), ('effect_duration', 'Duração do resfriamento', 'ticks', '@getDuration')]),
    'summon_polar_bear': ('invocacao', [('summon_health', 'Vida do urso', 'pontos', '@getBearHealth'), ('summon_damage', 'Dano do urso', 'pontos', '@getBearDamage'), ('summon_duration', 'Duração da invocação', 'ticks', r'int summonTime')]),
    'ascension': ('mobilidade_ataque', [('damage', 'Dano da ascensão', 'pontos', '@getDamage')]),
    'ball_lightning': ('projetil', [('damage', 'Dano da esfera', 'pontos', '@getDamage')]),
    'chain_lightning': ('raio_em_cadeia', [('damage', 'Dano de cada raio', 'pontos', '@getDamage'), ('connection_count', 'Máximo de alvos conectados', 'conexões', '@getMaxConnections'), ('connection_range', 'Distância para ligar o próximo alvo', 'blocos', '@getRange')]),
    'charge': ('efeito_pessoal', [('effect_duration', 'Duração da carga', 'ticks', '@getDurationTicks')]),
    'electrocute': ('sopro_canalizado', [('damage', 'Dano da eletricidade', 'pontos', '@getDamage')]),
    'lightning_bolt': ('area_alvo', [('damage', 'Dano central do relâmpago', 'pontos', r'float damage = getSpellPower'), ('impact_radius', 'Raio de impacto', 'blocos', r'float radius = 4')]),
    'lightning_lance': ('projetil', [('damage', 'Dano da lança', 'pontos', r'setDamage\(getSpellPower')]),
    'shockwave': ('area_pessoal', [('effect_radius', 'Raio da onda de choque', 'blocos', '@getRadius'), ('damage', 'Dano da onda de choque', 'pontos', '@getDamage')]),
    'thunder_step': ('mobilidade_projetil', [('damage', 'Dano do passo', 'pontos', '@getDamage')]),
    'thunderstorm': ('efeito_pessoal_area', [('effect_duration', 'Duração da tempestade', 'ticks', '@getDurationTicks')]),
    'volt_strike': ('mobilidade_ataque', [('damage', 'Dano da investida voltaica', 'pontos', '@getDamage')]),
    'acid_orb': ('projetil_area_efeito', [('effect_radius', 'Raio do ácido', 'blocos', '@getRadius'), ('effect_duration', 'Duração da fragilidade', 'ticks', '@getRendDuration'), ('effect_intensity', 'Intensidade da fragilidade', 'nível do efeito', '@getRendAmplifier')]),
    'blight': ('efeito_alvo', [('effect_duration', 'Duração da praga', 'ticks', '@getDuration'), ('effect_intensity', 'Intensidade da praga', 'nível do efeito', '@getAmplifier')]),
    'earthquake': ('area_persistente', [('effect_radius', 'Raio do terremoto', 'blocos', '@getRadius'), ('damage', 'Dano do terremoto', 'pontos', '@getDamage'), ('slowness_intensity', 'Intensidade da lentidão', 'nível do efeito', '@getSlownessAmplifier')]),
    'firefly_swarm': ('projetil_guiado', [('damage', 'Dano do enxame', 'pontos', '@getDamage')]),
    'gluttony': ('efeito_pessoal', [('effect_duration', 'Duração da gula', 'ticks', r'new MobEffectInstance.*GLUTTONY')]),
    'oakskin': ('efeito_pessoal', [('effect_duration', 'Duração da pele de carvalho', 'ticks', r'new MobEffectInstance.*OAKSKIN')]),
    'poison_arrow': ('projetil_area', [('arrow_damage', 'Dano do impacto da flecha', 'pontos', '@getArrowDamage'), ('poison_damage', 'Dano da área venenosa', 'pontos', '@getAOEDamage')]),
    'poison_breath': ('sopro_canalizado', [('damage', 'Dano do sopro', 'pontos', '@getDamage')]),
    'poison_splash': ('area_cone', [('damage', 'Dano do salpico', 'pontos', '@getDamage'), ('poison_duration', 'Duração do veneno', 'ticks', '@getDuration')]),
    'root': ('controle_alvo', [('root_duration', 'Duração das raízes', 'ticks', '@getDuration'), ('root_health', 'Resistência das raízes', 'pontos de vida', '@getRootHealth')]),
    'spider_aspect': ('efeito_pessoal', [('effect_duration', 'Duração do aspecto da aranha', 'ticks', r'new MobEffectInstance.*SPIDER_ASPECT')]),
    'stomp': ('area_linha', [('travel_range', 'Alcance do tremor', 'blocos', '@getRange'), ('damage', 'Dano do tremor', 'pontos', '@getDamage')]),
    'touch_dig': ('utilidade_escavacao', [('mining_range', 'Alcance da escavação', 'blocos', r'private static final int distance = 8')]),
}


def candidate(key, label, unit, proof, note=None):
    result = {'proposed_key': key, 'label_pt_br': label, 'meaning': label, 'native_unit': unit,
              'status': 'proposta_nao_implementada', 'bounds': None, 'evidence': proof}
    if note: result['integration_note'] = note
    return result


jar = zipfile.ZipFile(IRON_JAR)
sources = zipfile.ZipFile(IRON_ZIP)
lang_pt = json.loads(jar.read('assets/irons_spellbooks/lang/pt_br.json'))
lang_en = json.loads(jar.read('assets/irons_spellbooks/lang/en_us.json'))
registry_bytecode = (OUT / 'registry-bytecode.txt').read_text(encoding='utf-8-sig')
registered_classes = set(re.findall(r'// class (io/redspace/ironsspellbooks/spells/[^\s]+Spell)', registry_bytecode))
source_paths = {n.split('/src/main/java/', 1)[1][:-5]: n for n in sources.namelist() if '/src/main/java/' in n and n.endswith('Spell.java')}
entries = []
actual_ids = set()
for path in sorted(jar.namelist()):
    if not path.startswith('io/redspace/ironsspellbooks/spells/') or not path.endswith('Spell.class') or path.endswith('/NoneSpell.class'): continue
    java_class = path[:-6]
    src_path = source_paths[java_class]
    text = sources.read(src_path).decode('utf-8')
    constants, methods = class_metadata(jar.read(path))
    spell_path = re.search(r'MODID,\s*"([^"]+)"', text)[1]
    assert spell_path in constants, (path, spell_path)
    actual_ids.add(spell_path)
    full_id = 'irons_spellbooks:' + spell_path
    school = re.search(r'SchoolRegistry\.(\w+)_RESOURCE', text)[1].lower()
    family, specs = SPEC[spell_path]
    name_key = 'spell.irons_spellbooks.' + spell_path
    guide_key = name_key + '.guide'
    proposals = [candidate(key, label, unit, evidence(text, src_path, selector, methods)) for key, label, unit, selector in specs]
    entry = {'id': full_id, 'mod': 'irons_spellbooks', 'class': java_class.replace('/', '.'),
             'present_in_jar': True, 'registered_in_jar': java_class in registered_classes,
             'status': 'ativa' if java_class in registered_classes else 'classe_presente_sem_registro',
             'name_pt_br': lang_pt.get(name_key), 'name_en_us': lang_en.get(name_key),
             'name_display': lang_pt.get(name_key, lang_en.get(name_key, spell_path)),
             'school_id': 'irons_spellbooks:' + school, 'school_name_pt_br': lang_pt.get('school.irons_spellbooks.' + school),
             'guide_key': guide_key, 'guide_pt_br': lang_pt.get(guide_key), 'guide_en_us': lang_en.get(guide_key),
             'family': family, 'source_zip_member': src_path, 'source_class_id_verified_in_jar': True,
             'source_default_deprecated': '.setDeprecated(true)' in text,
             'functional_arcanum_controls': [], 'proposed_controls': proposals,
             'review_notes': []}
    if not proposals:
        entry['review_notes'].append('Sem parâmetro numérico independente recomendado nesta etapa: preservar a mecânica nativa e usar página informativa.')
    if spell_path in ('greater_heal', 'recall', 'pocket_dimension', 'summon_ender_chest'):
        entry['review_notes'].append('Cura Maior já cura toda a vida; Retorno usa destino registrado; Dimensão de Bolso e Baú do Ender abrem utilidades. Não oferecer tamanho/velocidade genéricos.')
    if spell_path == 'portal':
        entry['review_notes'].append('Tamanho solicitado pelo usuário foi implementado no código desta revisão. Duração e alcance permanecem propostas. Portal entidade e moldura de blocos são caminhos distintos; o tamanho do portal entidade controla a abertura visual, caixa de teletransporte e persistência dos dois destinos. Molduras de blocos preservam a estrutura nativa.')
    if spell_path == 'wololo':
        entry['review_notes'].append('Cor é escolha categórica; o protocolo atual SpellParameters só armazena double. Não expor enum como número sem editor apropriado.')
    if spell_path == 'scapegoat':
        entry['review_notes'].append('tauntRange aparece como tooltip nesta classe, sem setter correspondente no onCast. Não propor esse campo como controle funcional até revisar a IA da entidade.')
    if spell_path in ('charge', 'oakskin', 'gluttony', 'spider_aspect', 'planar_sight', 'thunderstorm'):
        entry['review_notes'].append('Potência/intensidade depende de amplifier e de código do efeito. Duração tem significado direto; percentuais independentes exigem revisão e adaptação do MobEffect, sem reaproveitar indiscriminadamente o nível da magia.')
    if spell_path == 'arrow_volley':
        entry['review_notes'].append('Quantidade total e fileiras são acopladas pela fórmula nativa; escolher uma parametrização consistente, sem botões redundantes que prometam independência.')
    if spell_path == 'starfall':
        entry['review_notes'].append('Raio da área marcada e raio da explosão de cada estrela são conceitos distintos; getRadius desta classe é área de alvos, não tamanho do projétil.')
    if spell_path == 'ice_spikes':
        entry['review_notes'].append('O código aplica metade do dano aos espinhos intermediários e dano completo ao último; o texto do controle deve explicar a diferença.')
    if spell_path in ('wisp', 'sunbeam', 'gust'):
        entry['review_notes'].append('Há helpers antigos sem uso mecânico nesta classe; eles foram excluídos das propostas. Só nome de método não prova que alterar esse helper mudará a magia.')
    if spell_path == 'frostbite':
        entry['review_notes'].append('Dano do getDamage é exibido no tooltip; o dano efetivo é aplicado por FrostbiteEffect.getDamageForAmplifier ao quebrar o clone de gelo. Adaptação precisa alcançar o efeito, não apenas o texto do tooltip.')
    if entry['source_default_deprecated']:
        entry['review_notes'].append('DefaultConfig da fonte marca esta magia como deprecated; registrada não significa obtível normalmente no perfil. Confirmar configuração/disponibilidade antes de incluir como página adquirível.')
    entries.append(entry)
assert actual_ids == set(SPEC), (actual_ids - set(SPEC), set(SPEC) - actual_ids)


addon_bytecode = (OUT / 'ironsable-bytecode.txt').read_text(encoding='utf-8-sig')
addon_blocks = {re.search(r'^public class ([^ ]+)', b, re.M)[1]: b for b in re.split(r'(?=Compiled from)', addon_bytecode) if re.search(r'^public class ([^ ]+)', b, re.M)}
addon_jar = zipfile.ZipFile(PROFILE / 'ironsable-1.2.1.jar')
addon_lang_en = json.loads(addon_jar.read('assets/ironsable/lang/en_us.json'))
addon_spec = {
    'maelstrom': ('MaelstromSpell', 'área_cone_atracao', [('pull_range', 'Alcance da atração', 'blocos', 'BASE_RANGE'), ('entity_pull', 'Força de atração de criaturas', 'intensidade', 'BASE_ENTITY_PULL'), ('ship_pull', 'Força de atração de estruturas', 'intensidade', 'BASE_BODY_PULL')]),
    'tempests_grasp': ('TempestsGraspSpell', 'tornado_controle_canalizado', [('grab_range', 'Alcance para agarrar', 'blocos', 'BASE_REACH'), ('pull_strength', 'Força de atração', 'intensidade', 'BASE_PULL')]),
    'gyroscopic_spin': ('GyroscopicSpinSpell', 'rotacao_estrutura_canalizada', [('target_range', 'Alcance da estrutura', 'blocos', 'BASE_REACH'), ('spin_acceleration', 'Aceleração do giro', 'intensidade', 'BASE_SPIN_ACCEL'), ('max_spin_speed', 'Velocidade máxima de giro', 'voltas/segundo', 'BASE_MAX_TURNS_PER_SECOND')]),
    'downburst': ('DownburstSpell', 'area_coluna_estruturas', [('target_range', 'Alcance para posicionar', 'blocos', 'BASE_AIM_RANGE'), ('field_radius', 'Raio da coluna', 'blocos', 'BASE_RADIUS'), ('column_height', 'Altura da coluna', 'blocos', 'BASE_COLUMN_HEIGHT'), ('slam_strength', 'Força do impacto para baixo', 'intensidade', 'BASE_SLAM')]),
    'stasis_lock': ('StasisLockSpell', 'imobilizacao_estrutura_canalizada', [('target_range', 'Alcance da estrutura', 'blocos', 'BASE_REACH'), ('linear_drag', 'Freio do movimento', 'intensidade', 'LINEAR_DRAG'), ('angular_drag', 'Freio da rotação', 'intensidade', 'ANGULAR_DRAG')]),
    'kinetic_barrier': ('KineticBarrierSpell', 'barreira_estrutura_canalizada', [('field_radius', 'Raio mínimo da barreira', 'blocos', 'BASE_RADIUS'), ('repulsion_strength', 'Força de repulsão', 'intensidade', 'BASE_REPULSION')]),
    'elastic_tether': ('ElasticTetherSpell', 'vinculo_estruturas', [('target_range', 'Alcance dos pontos de vínculo', 'blocos', 'BASE_REACH'), ('bond_duration', 'Duração do vínculo', 'ticks', 'DURATION_TICKS')]),
    'puppet_chains': ('PuppetChainsSpell', 'controle_canalizado', [('hold_duration', 'Duração máxima da captura', 'ticks', 'getCastTime')]),
}
for spell_path, (cls, family, specs) in addon_spec.items():
    java_class = 'com.ironsable.spells.' + cls
    cp, methods = class_metadata(addon_jar.read(java_class.replace('.', '/') + '.class'))
    assert spell_path in cp
    assert re.search(r'// String ' + spell_path + r'\b', addon_blocks['com.ironsable.Ironsable'])
    block = addon_blocks[java_class]
    school_match = re.search(r'SchoolRegistry\.(\w+)_RESOURCE', block)
    school = 'irons_spellbooks:' + school_match[1].lower() if school_match else 'wind_spellbooks:wind'
    proposals = []
    for key, label, unit, identifier in specs:
        assert identifier in cp
        block_line_offset = addon_bytecode[:addon_bytecode.index(block)].count('\n')
        matching_lines = [{'source': 'ironsable-bytecode.txt', 'line': block_line_offset+i+1, 'code': l.strip()} for i,l in enumerate(block.splitlines()) if identifier in l and (l.strip().endswith(';') or '// Field ' in l)][:5]
        assert matching_lines
        proposals.append(candidate(key, label, unit, matching_lines, 'Verificado no bytecode do JAR instalado; fonte Java do addon não foi fornecido. Proposta requer integração com física Sable e sincronização correspondente.'))
    key = 'spell.ironsable.' + spell_path
    entries.append({'id': 'ironsable:' + spell_path, 'mod': 'ironsable', 'class': java_class,
                    'present_in_jar': True, 'registered_in_jar': True, 'status': 'ativa',
                    'name_pt_br': None, 'name_en_us': addon_lang_en[key], 'name_display': addon_lang_en[key],
                    'school_id': school, 'school_name_pt_br': lang_pt.get('school.' + school.replace(':', '.')),
                    'guide_key': key + '.guide', 'guide_pt_br': None, 'guide_en_us': addon_lang_en.get(key+'.guide'),
                    'family': family, 'functional_arcanum_controls': [], 'proposed_controls': proposals,
                    'review_notes': ['Este JAR não fornece pt_br.json; o nome e a descrição nativos atuais são em inglês. Rótulos de controle em português acima são propostas editoriais, não traduções já presentes no addon.',
                                     'Maelstrom, Tempest\'s Grasp e Downburst consultam WindSchool.orEvocation; com wind_spellbooks instalado usam wind_spellbooks:wind, sem ele usam Evocação.']})


wind_jar = zipfile.ZipFile(PROFILE / 'wind_spellbooks-1.0.5.jar')
wind_pt = json.loads(wind_jar.read('assets/wind_spellbooks/lang/pt_br.json'))
wind_en = json.loads(wind_jar.read('assets/wind_spellbooks/lang/en_us.json'))
wind_bytecode = (OUT / 'wind-spellbooks-bytecode.txt').read_text(encoding='utf-8-sig')
wind_blocks = {re.search(r'^public class ([^ ]+)', b, re.M)[1]: b for b in re.split(r'(?=Compiled from)', wind_bytecode) if re.search(r'^public class ([^ ]+)', b, re.M)}
wind_specs = {
    'wind_jump': ('WindJumpSpell', 'mobilidade_salto', [('jump_strength', 'Força do salto', 'intensidade', 'getJumpStrength'), ('slow_fall_duration', 'Duração da queda lenta', 'ticks', 'getFloatDuration')]),
    'tornado': ('TornadoSpell', 'tornado_area', [('tornado_radius', 'Raio do tornado', 'blocos', 'getRadius'), ('tornado_damage', 'Dano do tornado', 'pontos', 'getDamage'), ('tornado_duration', 'Duração do tornado', 'ticks', 'getDuration')]),
    'iron_slash': ('IronSlashSpell', 'mobilidade_ataque', [('dash_distance', 'Distância da investida', 'blocos', 'getDistance'), ('damage', 'Dano do corte', 'pontos', 'getDamage')]),
    'aeropic': ('AeropicSpell', 'mobilidade_ataque', [('damage', 'Dano do ataque', 'pontos', 'getDamageInt'), ('cast_count', 'Quantidade de repetições', 'conjurações', 'getRecastCount')]),
    'almighty_push': ('AlmightyPushSpell', 'area_pessoal_controle', [('field_radius', 'Alcance do empurrão', 'blocos', 'getRange'), ('push_strength', 'Força do empurrão', 'intensidade', 'getStrength'), ('field_duration', 'Duração do campo', 'ticks', 'getDuration')]),
    'wind_blade': ('WindBladeSpell', 'projetil', [('damage', 'Dano da lâmina', 'pontos', 'getDamage')]),
    'tailwind': ('TailwindSpell', 'efeito_pessoal_mobilidade', [('effect_duration', 'Duração do vento favorável', 'ticks', 'onCast')]),
}
wind_registered = set(re.findall(r'// class (net/raptorzizi/wind_spellbooks/spells/wind/[^\s]+Spell)', wind_blocks['net.raptorzizi.wind_spellbooks.registries.ModSpellRegistry']))
assert len(wind_registered) == 7
for spell_path, (cls, family, specs) in wind_specs.items():
    java_class = 'net.raptorzizi.wind_spellbooks.spells.wind.' + cls
    constants, methods = class_metadata(wind_jar.read(java_class.replace('.', '/')+'.class'))
    assert spell_path in constants
    assert java_class.replace('.', '/') in wind_registered
    block = wind_blocks[java_class]
    block_offset = wind_bytecode[:wind_bytecode.index(block)].count('\n')
    proposals = []
    for key, label, unit, method in specs:
        assert method in methods
        definition = re.search(r'^  (?:public|private|protected).*?\b'+method+r'\([^\n]+;', block, re.M)
        assert definition
        next_declaration = re.search(r'^  (?:public|private|protected).*?;', block[definition.end():], re.M)
        end = definition.end() + next_declaration.start() if next_declaration else len(block)
        code = block[definition.start():end].strip()
        if method == 'onCast': code = '\n'.join(code.splitlines()[:32])
        proof = [{'source': 'wind-spellbooks-bytecode.txt', 'line': block_offset+block[:definition.start()].count('\n')+1, 'code': code, 'jar_method_verified': True}]
        proposals.append(candidate(key,label,unit,proof,'Fonte Java deste addon não fornecido; fórmula e aplicação verificadas diretamente pelo bytecode. Não implementado no editor Arcanum.'))
    lang_key = 'spell.wind_spellbooks.' + spell_path
    entries.append({'id': 'wind_spellbooks:'+spell_path, 'mod': 'wind_spellbooks', 'class': java_class,
                    'present_in_jar': True, 'registered_in_jar': True, 'status': 'ativa',
                    'name_pt_br': wind_pt[lang_key], 'name_en_us': wind_en[lang_key], 'name_display': wind_pt[lang_key],
                    'school_id': 'wind_spellbooks:wind', 'school_name_pt_br': wind_pt['school.wind_spellbooks.wind'],
                    'guide_key': lang_key+'.guide', 'guide_pt_br': wind_pt[lang_key+'.guide'], 'guide_en_us': wind_en[lang_key+'.guide'],
                    'family': family, 'functional_arcanum_controls': [], 'proposed_controls': proposals,
                    'review_notes': ['Addon identificado no perfil ao conferir a integração de vento. Incluído para cobrir o Tornado nativo; nenhuma mecânica desta família foi modificada nesta etapa.']})


arcanum_lang = json.loads((ROOT / 'src/main/resources/assets/arcanum/lang/pt_br.json').read_text(encoding='utf-8-sig'))
arcanum = [
    ('fireball', 'dev.arcanum.irons.spells.ArcanumFireballSpell', 'projetil_area', True),
    ('crush', 'dev.arcanum.irons.spells.crush.ArcanumCrushSpell', 'queda_alvo', False),
    ('hurricane', 'dev.arcanum.irons.hurricane.HurricaneSpell', 'area_movel_controle', False),
    ('fire_hurricane', 'dev.arcanum.irons.hurricane.HurricaneSpell', 'area_movel_controle', False),
]
functional = [
    {'key': 'size', 'label_pt_br': 'Tamanho da bola e da explosão', 'unit': 'multiplicador', 'min': 0.5, 'max': 2.0, 'step': 0.1, 'default': 1.0,
     'meaning': 'Aumenta dimensões do projétil e raio da explosão.'},
    {'key': 'speed', 'label_pt_br': 'Velocidade do projétil', 'unit': 'multiplicador', 'min': 0.5, 'max': 2.0, 'step': 0.1, 'default': 1.0,
     'meaning': 'Multiplica a velocidade do projétil.'},
    {'key': 'range', 'label_pt_br': 'Distância máxima de voo', 'unit': 'multiplicador', 'min': 0.5, 'max': 3.0, 'step': 0.1, 'default': 1.0,
     'meaning': 'Multiplica o alcance de voo; não é o raio da explosão.'},
]
for spell_path, cls, family, active in arcanum:
    key = 'spell.arcanum.' + spell_path
    entry = {'id': 'arcanum:' + spell_path, 'mod': 'arcanum', 'class': cls, 'present_in_jar': None,
             'registered_in_current_source': active, 'status': 'ativa' if active else 'removida_por_ordem_usuario_legado',
             'name_pt_br': arcanum_lang.get(key, {'fireball':'Bola de fogo','crush':'Esmagar','hurricane':'Furacão','fire_hurricane':'Furacão de Fogo'}[spell_path]),
             'name_display': arcanum_lang.get(key, {'fireball':'Bola de fogo','crush':'Esmagar','hurricane':'Furacão','fire_hurricane':'Furacão de Fogo'}[spell_path]),
             'school_id': 'irons_spellbooks:fire' if spell_path in ('fireball','fire_hurricane') else 'irons_spellbooks:evocation',
             'guide_key': key+'.guide', 'guide_pt_br': arcanum_lang.get(key+'.guide'), 'family': family,
             'functional_arcanum_controls': functional if active else [], 'proposed_controls': [],
             'review_notes': ['Registros/mecânicas de legado excluídos do catálogo ativo por ordem explícita do usuário nesta revisão.'] if not active else []}
    entries.append(entry)
native_fireball = next(e for e in entries if e['id'] == 'irons_spellbooks:fireball')
native_fireball['functional_arcanum_controls'] = functional
native_fireball['review_notes'].append('Tamanho já agrega dimensões e raio da explosão; não expor um segundo botão de raio antes de decidir se ficará independente do tamanho. Propostas damage/explosion_radius são futuras alternativas de esquema.')
native_portal = next(e for e in entries if e['id'] == 'irons_spellbooks:portal')
native_portal['functional_arcanum_controls'] = [{'key': 'size', 'label_pt_br': 'Tamanho do portal', 'unit': 'multiplicador',
    'min': 1.0, 'max': 3.0, 'step': 0.1, 'default': 1.0,
    'meaning': 'Amplia abertura visual e caixa atravessável dos portais entidade, conservando o mesmo tamanho nos dois destinos e o custo de mana nativo.'}]
native_portal['proposed_controls'] = [c for c in native_portal['proposed_controls'] if c['proposed_key'] != 'portal_size']


active = [e for e in entries if e['status'] == 'ativa']
inventory = {
    'study_version': 1,
    'scope_date': '2026-10-12',
    'scope': 'Catálogo estático das magias do Iron\'s 3.16.3, addons Ironsable e Wind Spellbooks instalados e Fireball Arcanum; sem teste no jogo.',
    'sources': [{'path': str(IRON_JAR), 'sha256': hashlib.sha256(IRON_JAR.read_bytes()).hexdigest()},
                {'path': str(IRON_ZIP), 'sha256': hashlib.sha256(IRON_ZIP.read_bytes()).hexdigest()}],
    'coverage': {'iron_spell_classes_excluding_none': 113, 'iron_registered_spells': 111,
                 'iron_unregistered_spell_classes': 2, 'sentinel_excluded': 'irons_spellbooks:none',
                 'iron_classes_with_source': 113, 'iron_ids_verified_in_jar': 113,
                 'iron_names_pt_br': sum(e['name_pt_br'] is not None for e in entries if e['mod']=='irons_spellbooks'),
                 'iron_guides_pt_br': sum(e['guide_pt_br'] is not None for e in entries if e['mod']=='irons_spellbooks'),
                 'ironsable_registered_spells': 8, 'ironsable_names_pt_br': 0,
                 'wind_spellbooks_registered_spells': 7, 'wind_spellbooks_names_pt_br': 7, 'wind_spellbooks_guides_pt_br': 7,
                 'arcanum_active_spells': 1, 'arcanum_removed_legacy_spells': 3,
                 'native_and_addon_active_total': 126, 'active_total_including_arcanum': len(active),
                 'inventory_total_including_disabled_and_legacy': len(entries)},
    'addon_coverage': [
        {'jar': 'ironsable-1.2.1.jar', 'new_spell_classes': 8, 'registered_spells': 8, 'translation_pt_br_provided': False,
         'registry_evidence': 'ironsable-bytecode.txt / com.ironsable.Ironsable static initializer'},
        {'jar': 'ironsable-wind-1.0.0.jar', 'new_spell_classes': 0, 'registered_spells': 0,
         'note': 'Não acrescenta classe de magia; integra a física Sable com Tornado, Aerópico, Empurrão Supremo e Lâmina do Vento existentes no addon Wind Spellbooks.'},
        {'jar': 'ironssablecompat-1.0.4.jar', 'new_spell_classes': 0, 'registered_spells': 0,
         'note': 'Compatibilidade por mixins em PortalSpell e TouchDigSpell, sem magia própria.'},
        {'jar': 'wind_spellbooks-1.0.5.jar', 'new_spell_classes': 7, 'registered_spells': 7,
         'translation_pt_br_provided': True, 'registry_evidence': 'wind-spellbooks-bytecode.txt / ModSpellRegistry static initializer'}],
    'functional_controls_scope': {
        'implemented_before_this_revision': ['arcanum:fireball', 'irons_spellbooks:fireball'],
        'portal_size': 'implementado_no_codigo_desta_revisao_validacao_runtime_delegada_ao_integrador',
        'all_other_candidates': 'propostas_verificadas_no_codigo_sem_backend_de_edicao_implementado'},
    'native_hurricane_candidates': [
        {'id': 'wind_spellbooks:tornado', 'reason': 'Tornado oficial do Wind Spellbooks instalado: nome/guia pt_br confirmados e onCast cria TornadoEntity. Candidato direto para a próxima tarefa de furacão nativo, ainda depende da identificação do usuário.'},
        {'id': 'ironsable:tempests_grasp', 'reason': 'Guia e drawTornado indicam tornado canalizado que puxa estruturas/criaturas. Candidato mais direto à referência visual de furacão; não confirmado pelo usuário.'},
        {'id': 'ironsable:maelstrom', 'reason': 'Guia e suckCreatures/suckStructures indicam cone de atração, oposto de Gust. Possível referência pelo nome, mas mecânica/visual distintos do tornado.'}],
    'families_active': dict(sorted(collections.Counter(e['family'] for e in active).items())),
    'limits': [
        'Estudo estático; não houve lançamento de Minecraft nem validação de jogabilidade nesta subtarefa.',
        'IDs, classes, métodos candidatos e registro Iron\'s conferidos no JAR; sem equivalência byte-a-byte entre fórmulas do ZIP e bytecode de cada método.',
        'Fontes podem corresponder a checkout diferente da versão compilada; nenhuma fórmula candidata é tratada como parâmetro funcional sem integração e teste.',
        'Nomes/descrições Iron\'s vêm do pt_br do JAR alvo; ausências registradas como null e fallback inglês preservado.',
        'Ironsable e Wind Spellbooks não têm fonte fornecido; estudo usa declarações e instruções javap. Ironsable só fornece en_us; Wind Spellbooks também fornece pt_br completo.',
        'Propostas não definem automaticamente limites, passos ou custo de mana; balanceamento precisa ser estabelecido por magia e validado no servidor.',
        'Mapeamento inclui magias registradas, mesmo que a configuração do perfil possa desativá-las ou o jogador ainda não as tenha desbloqueado.',
        'Catálogo cobre os quatro addons verificados, não todos os outros mods externos potencialmente instalados.'
    ],
    'editor_plan': [
        'Mostrar nome e descrição reais por ID; esconder linha sem descriptor validado e sem backend funcional. Nunca preencher Parameter 3/4/5.',
        'Para controles funcionais, fornecer rótulo específico, significado em tooltip, unidade, mínimo, máximo, passo e cotação de mana do servidor.',
        'Separar tamanho visual, raio da área, velocidade de deslocamento, alcance de alvo e duração: só combinar quando o backend efetivamente combina, como Fireball size.',
        'Tratar Portal size nos dois destinos e em colisão/teletransporte, persistência e renderer; preservar o caminho de molduras de blocos.',
        'Implementar família por família após validação do JAR: projéteis; áreas; efeitos; invocações; mobilidade/utilidade; física Ironsable.',
        'Invocações exigem limites inteiros de quantidade e expiração coordenada; evitar confundir recast para dispensar com quantidade de criaturas.',
        'Buffs/debuffs exigem parâmetros próprios do efeito; nível e amplifier nativos nem sempre equivalem a força independente.',
        'Magias utilitárias podem permanecer informativas; não criar tamanho/velocidade/dano genéricos sem significado verificável.',
        'Furacão nativo fica para tarefa futura; o candidato mais direto é wind_spellbooks:tornado. Confirmar visual/ID com o usuário antes de alterar.'
    ],
    'spells': sorted(entries, key=lambda e:e['id'])
}

assert len(active) == 127
assert len(entries) == 132
OUT.mkdir(parents=True, exist_ok=True)
(OUT / 'spell-inventory.json').write_text(json.dumps(inventory, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')

report = [
    'ESTUDO DAS MAGIAS E DOS CONTROLES DO GRIMÓRIO — 12/10/2026',
    '',
    'O problema de Parameter 3/4/5 não se resolve renomeando posições: cada linha deve corresponder a uma propriedade real da magia e a um backend de edição implementado.',
    '',
    'COBERTURA VALIDADA',
    'Iron\'s 3.16.3: 113 classes concretas de magia no JAR, 111 registradas; soulfire_ray e thunder_step estão presentes mas sem registro. NoneSpell é sentinela e foi excluída.',
    'Todas as 113 classes concretas têm fonte no ZIP fornecido, e os IDs literais foram conferidos no constant pool dos arquivos .class.',
    f'Tradução Iron\'s: {inventory["coverage"]["iron_names_pt_br"]}/113 nomes e {inventory["coverage"]["iron_guides_pt_br"]}/113 descrições .guide presentes em pt_br no JAR.',
    'Ironsable 1.2.1: 8 magias registradas; registro confirmado no bytecode, sem pt_br no JAR. Ironsable Wind e Ironssablecompat não acrescentam magias.',
    'Wind Spellbooks 1.0.5 encontrado no perfil: 7 magias registradas com nome e descrição em pt_br, incluindo o Tornado nativo.',
    'Total registrado ativo no escopo: 126 magias nativas/addons + 1 Fireball Arcanum = 127. Inventário completo com 2 classes inativas e 3 magias Arcanum removidas: 132 entradas.',
    'Nuvem de Regeneração integra a contagem por ter registro, mas a fonte marca deprecated. Configuração/disponibilidade no jogo ainda devem ser conferidas.',
    'Esmagar, Furacão e Furacão de Fogo do Arcanum foram classificados como legado removido por ordem do usuário e ficam fora da contagem ativa.',
    '',
    'O QUE JÁ É CONTROLE E O QUE É PROPOSTA',
    'Fireball Arcanum e Fireball nativa: size/speed/range implementados no código existente. Tamanho afeta também o raio da explosão; alcance significa distância de voo.',
    'Portal size: implementado no código desta revisão (1x a 3x, passo 0,1). Aumenta abertura e caixa atravessável; par conserva tamanho capturado e mana nativa. Validação no jogo é responsabilidade do integrador. Duração e alcance de posicionamento continuam propostas.',
    'Todos os demais campos do inventário são propostas com referência de código. Nada nesta subtarefa acrescenta sliders, mecânicas ou custos ao mod.',
    '',
    'FURACÃO NATIVO PARA A PRÓXIMA TAREFA',
    'wind_spellbooks:tornado — Tornado: o candidato mais direto. Nome e guia oficiais em português; onCast cria TornadoEntity e define raio, dano e duração. Nenhuma modificação feita nesta magia.',
    'ironsable:tempests_grasp — Tempest\'s Grasp: guia menciona tornado e bytecode contém drawTornado; alternativa canalizada, distinta do Tornado oficial do Wind Spellbooks.',
    'ironsable:maelstrom — Maelstrom: cone de atração oposto de Gust; nome sugere redemoinho, mas não é o mesmo comportamento de Tempest\'s Grasp.',
    '',
    'PLANO PARA EDITORES COMPREENSÍVEIS',
]
report.extend(f'{i}. {x}' for i,x in enumerate(inventory['editor_plan'],1))
report.extend(['', 'LIMITES DO ESTUDO'])
report.extend('- '+x for x in inventory['limits'])
report.extend(['', 'INVENTÁRIO POR MAGIA'])
for entry in inventory['spells']:
    report.append('')
    report.append(f'{entry["name_display"]} | {entry["id"]} | {entry["status"]}')
    report.append(f'Escola: {entry["school_name_pt_br"] if entry.get("school_name_pt_br") else entry["school_id"]}; família: {entry["family"]}; classe: {entry["class"]}')
    desc = entry.get('guide_pt_br') or entry.get('guide_en_us')
    report.append('Descrição .guide: '+(desc if desc else 'ausente no idioma/fonte deste item; não inventada'))
    if entry['functional_arcanum_controls']:
        report.append('Controles implementados: '+ '; '.join(f'{x["label_pt_br"]} ({x["key"]}): {x["meaning"]}' for x in entry['functional_arcanum_controls']))
    else:
        report.append('Controles Arcanum implementados: nenhum nesta entrada.')
    if entry['proposed_controls']:
        for c in entry['proposed_controls']:
            ref = c['evidence'][0]
            report.append(f'Proposta: {c["label_pt_br"]} [{c["native_unit"]}] — {ref["source"]}:{ref["line"]}; ainda requer backend, limites e cotação próprios.')
    else: report.append('Propostas numéricas nesta etapa: nenhuma.')
    for note in entry['review_notes']: report.append('Nota: '+note)
(OUT / 'spell-study-report.txt').write_text('\n'.join(report)+'\n', encoding='utf-8')
print(json.dumps(inventory['coverage'], ensure_ascii=False, indent=2))
print('Candidates:', sum(len(e['proposed_controls']) for e in entries))
print('Output:', OUT)
