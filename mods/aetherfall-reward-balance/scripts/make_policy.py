"""Curated category rules: never classify an entire magic namespace as rare."""
from pathlib import Path
import json,re
ROOT=Path(__file__).resolve().parents[1]
items=json.loads((ROOT/'audit/items.json').read_text(encoding='utf-8'))
rules={}
def assign(ns, names, tier):
    for name in names.split():rules[ns+':'+name]=tier
for item in items:
    ns,name=item.split(':',1)
    if ns=='artifacts' and not name.endswith('spawn_egg'): rules[item]='STRONG'
    if ns=='relics' and name not in ('solid_snowball','relic_experience_bottle'):rules[item]='STRONG'
    if ns=='arsenal' and name.startswith('unique_'):rules[item]='EXCEPTIONAL'
    if ns=='crystal_chronicles' and (re.search(r'_(helmet|chestplate|leggings|boots|sword|shield|hammer|scythe|staff|sickle|chakram|spear|bident|twinblade)$',name) or name=='diffraction_ring'):rules[item]='STRONG'
    if ns=='simplyswords':
        if name.startswith('runic_') and name!='runic_tablet':rules[item]='STRONG'
        elif name not in ('runic_tablet','runefused_gem','netherfused_gem','empowered_remnant','contained_remnant','tampered_remnant') and not re.match(r'(iron|gold|diamond|netherite)_',name) and not any(x in name for x in ('description','onattack','onrightclick','slot','power','awakening')):rules[item]='EXCEPTIONAL'
    if ns=='irons_spellbooks':
        if re.search(r'_(helmet|chestplate|leggings|boots)$',name) and not name.startswith(('wizard_','wandering_magician_','pumpkin_')):rules[item]='STRONG'
        if name.endswith('_spell_book') and not name.startswith(('iron_','copper_','gold_','wimpy_')):rules[item]='STRONG'
        if re.search(r'_(ring|amulet|talisman|necklace|charm)$',name) and not name.endswith('_desc'):rules[item]='STRONG'
    if ns=='runic_arsenal':
        # Conventional material variants stay common. Runes, ingots, keys, shards and catalysts stay progression.
        if not re.match(r'(wooden|stone|copper|iron|golden|amethyst|diamond|netherite|mythril)_',name) and re.search(r'_(glaive|scythe|hammer|katana|battleaxe|dagger|claymore|small_axe|rapier|spear|lance|gauntlet|cutlass|knife|sickle|battlestaff|anchor|halberd|battle_pickaxe|katar_claw|mace|sword|greataxe|roundshield|flail|morningstar|sai|hook_sword)$',name):rules[item]='STRONG'
        if re.search(r'_(armor|robe)_(helmet|chestplate|leggings|boots)$',name) and not name.startswith(('copper_','amethyst_','guard_','reinforced_mail_','thief_','wolf_','mercenary_')):rules[item]='STRONG'
    if ns=='aquamirae' and (re.search(r'^(terrible|abyssal|salvager)_',name) and not any(x in name for x in ('template','amethyst'))):rules[item]='STRONG'
    if ns=='cataclysm' and re.search(r'^(ignitium|cursium)_(helmet|chestplate|leggings|boots|elytra_chestplate)$',name):rules[item]='EXCEPTIONAL'

assign('artifacts','aqua_dashers helium_flamingo cloud_in_a_bottle warp_drive chorus_totem scarf_of_invisibility obsidian_skull antidote_vessel crystal_heart vampiric_glove fire_gauntlet power_glove cross_necklace bunny_hoppers strider_shoes','EXCEPTIONAL')
assign('relics','aqua_walker magma_walker magic_mirror space_dissector elytra_booster phantom_boot holy_locket reflection_necklace midnight_robe rage_glove shadow_glaive','EXCEPTIONAL')
assign('irons_spellbooks','scroll','PROGRESSION')
assign('irons_spellbooks','spell_book wimpy_spell_book iron_spell_book copper_spell_book gold_spell_book ruined_book common_ink uncommon_ink rare_ink epic_ink legendary_ink arcane_salvage arcane_ingot cinder_essence arcane_essence','COMMON')
assign('irons_spellbooks','staff_of_the_nines blood_staff improved_blood_staff magehunter spellbreaker amethyst_rapier truthseeker claymore misery keeper_flamberge autoloader_crossbow pyrium_staff graybeard_staff artificer_cane ice_staff lightning_rod hither_thither_wand cinderous_soulcaller hellrazor decrepit_scythe legionnaire_flamberge boreal_blade twilight_gale chronicle','STRONG')
assign('irons_spellbooks','invisibility_ring teleportation_amulet fireward_ring poisonward_ring frostward_ring greater_conjurers_talisman speed_boots dead_king_phylactery wicked_bone_ring','EXCEPTIONAL')
assign('irons_jewelry','ring necklace','STRONG')
assign('irons_artifice','flintlock musket arquebus blunderbuss six_shooter blackpowder_revolver clockwork_rifle','STRONG')
assign('irons_artifice','singularity_charge_modifier antigravity_powder_modifier hook_shot_modifier mechanical_accelerator_modifier','STRONG')
assign('chronomancy','book_of_time_managment geminated_ring deferred_pendulum second_chance_watch ring_of_rifts hourglass_of_focus temporal_anchor clocksmith_helmet clocksmith_chestplate clocksmith_leggings clocksmith_boots clock_hand rift_creator','STRONG')
assign('chronomancy','second_chance_watch ring_of_rifts rift_creator','EXCEPTIONAL')
assign('wind_spellbooks','wind_staff wind_spell_book aeromancer_helmet aeromancer_chestplate aeromancer_leggings aeromancer_boots','STRONG')
assign('cataclysm','infernal_forge brontes final_fractal zweiender belt_of_beginner ring_of_grudged berserker_soul_amulet vitality_ankh unbreakable_skull sturdy_boots bone_reptile_helmet bone_reptile_chestplate bulwark_of_the_flame gauntlet_of_guard the_incinerator cursed_bow the_annihilator soul_render monstrous_helm wither_assault_shoulder_weapon void_assault_shoulder_weapon gauntlet_of_bulwark void_forge coral_spear coral_bardiche azure_sea_shield tidal_claws bloom_stone_pauldrons meat_shredder laser_gatling necklace_of_the_desert sandstorm_in_a_bottle sticky_gloves ancient_spear astrape ceraunus gauntlet_of_maelstrom blazing_grips wrath_of_the_desert the_immolator','EXCEPTIONAL')
assign('aquamirae','shatterblade shatterspike dagger_of_greed tidepiercer remnant_saber echo_compass oxygen_tank tempest_trident jawbreaker oxyhelium dreadwake maelstrom_vestige','STRONG')
assign('runic_arsenal','iron_hide_amulet shock_powder corrupted_seeds bag_of_torment blood_exile_medal deathcap_mushroom dunecap_fungus totem_of_regeneration harvester soul_healer soul_bow red_snake purple_storm nocturnal_bow elite_powerbow corrupted_beacon lightning_rod scarab_pendant ruby_ankh blazing_feather spider_charm love_medallion toiling_bell cursed_bell nether_bell','STRONG')
assign('iceandfire','dragon_flute dragon_horn summoning_crystal_fire summoning_crystal_ice summoning_crystal_lightning hippogryph_sword dragonbone_sword dragonbone_sword_fire dragonbone_sword_ice dragonbone_sword_lightning dragonsteel_fire_sword dragonsteel_ice_sword dragonsteel_lightning_sword tide_trident amphithere_macuahuitl hippogryph_talon sea_serpent_fang stymphalian_bird_dagger ghost_sword cockatrice_scepter','STRONG')
assign('minecraft','elytra totem_of_undying','EXCEPTIONAL')
assign('minecraft','enchanted_golden_apple','EXCEPTIONAL')
assign('born_in_chaos_v1','staff_of_magic_arrows pumpkinstaffa staffof_blindness bonescaller_staff spiny_shell_armor_chestplate spiny_shell_armor_helmet darkwarblade stop_hammer nut_hammer','STRONG')
assign('born_in_chaos_v1','charmof_endurance charmof_stealth charmof_fury charmof_power charmof_resistance all_charm nightmare_scythe orbofthe_summoner fel_lamp killer_rabbit_ears_helmet','STRONG')
assign('runic_arsenal','necromancer_staff','STRONG')
assign('alexscaves','sea_staff sugar_staff magic_conch','STRONG')
assign('alexscaves','totem_of_possession','EXCEPTIONAL')
assign('iceandfire','lich_staff dread_queen_staff pixie_wand','STRONG')
assign('kingsandmonsters','bog_eye_charm ogreblood_totem','STRONG')
assign('choups_drakvyrn_mod','ignition_staff drakvyrn_amulet','STRONG')
assign('luminousworld','beast_totem jungle_pendant','STRONG')
assign('skeleton_overlord_set','sol_staff','STRONG')
assign('mowziesmobs','sculptor_staff','STRONG')
assign('netherman','chance_totem','STRONG')
# Ready staffs and spellblades; pedestal fabrication/rituals themselves remain unfiltered.
assign('somakespells','soul_fire_ignitium_staff infernal_fire_ignitium_staff archangels_staff aquamancer_staff ignitium_staff totem_dagger frostflow_light_saber frostflow_dual_saber exo_light_saber exo_dual_saber plague_light_saber plague_dual_saber flare_light_saber flare_dual_saber','STRONG')

for name in ('hippogryph_talon','sea_serpent_fang'):rules['iceandfire:'+name]='COMMON'
policy={
 '_comment':'Retenção da disponibilidade ORIGINAL, aplicada uma vez após todas as injeções. Índices: fora de expedição, dificuldade 1, 2, 3, 4, 5. Essências protegidas no código, antes de qualquer regra. Fabricação e inventários existentes não são filtrados.',
 'schema':1,'expeditionCap':10,'strongCap':5,'exceptionalCap':2,'lesserCap':5,
 'retention':{'COMMON':[1,1,1,1,1,1],'PROGRESSION':[0.03,0.05,0.08,0.12,0.18,0.24],'STRONG':[0.02,0.06,0.12,0.25,0.4,0.6],'EXCEPTIONAL':[0.005,0.01,0.02,0.05,0.1,0.2]},
 'items':dict(sorted(rules.items())),
 'classes':{'artifacts.item.ArtifactItem':'STRONG','it.hurts.sskirillss.relics.items.relics.base.RelicItem':'STRONG','net.sweenus.simplyswords.item.UniqueWeaponItem':'EXCEPTIONAL','net.sweenus.simplyswords.item.UniqueSwordItem':'EXCEPTIONAL','net.sweenus.simplyswords.item.RunicSwordItem':'STRONG','io.redspace.ironsspellbooks.item.curios.CurioBaseItem':'STRONG','io.redspace.ironsjewelry.item.CurioBaseItem':'STRONG','dev.shadowsoffire.apotheosis.item.PotionCharmItem':'STRONG'},
 'interfaces':{'top.theillusivec4.curios.api.type.capability.ICurioItem':'STRONG'},
 'tags':[{'tag':'aetherfall_rewards:strong','tier':'STRONG'},{'tag':'aetherfall_rewards:exceptional','tier':'EXCEPTIONAL'}],
 'components':[{'component':'apotheosis:affixes','tier':'PROGRESSION'},{'component':'apotheosis:rarity','contains':'apotheosis:rare','tier':'STRONG'},{'component':'apotheosis:rarity','contains':'apotheosis:epic','tier':'EXCEPTIONAL'},{'component':'apotheosis:rarity','contains':'apotheosis:mythic','tier':'EXCEPTIONAL'},{'component':'apotheosis:rarity','contains':'apotheosis:ancient','tier':'EXCEPTIONAL'},{'component':'apotheosis:gem','tier':'PROGRESSION'},{'component':'apotheosis:purity','contains':'flawless','tier':'STRONG'},{'component':'apotheosis:purity','contains':'perfect','tier':'EXCEPTIONAL'}],
 'attributeThresholds':{'minecraft:generic.max_health':{'minimum':4,'exceptional':20,'tier':'STRONG'},'minecraft:generic.attack_damage':{'minimum':11,'exceptional':20,'tier':'STRONG'},'minecraft:generic.movement_speed':{'minimum':0.1,'exceptional':0.3,'tier':'STRONG'},'irons_spellbooks:spell_power':{'minimum':0.1,'exceptional':0.5,'tier':'STRONG'},'apothic_attributes:life_steal':{'minimum':0.05,'exceptional':0.2,'tier':'STRONG'},'apothic_attributes:crit_chance':{'minimum':0.15,'exceptional':0.5,'tier':'STRONG'}},
 'spells':{'_comment':'Raridade de Iron\'s: COMMON=0, UNCOMMON=1, RARE=2, EPIC=3, LEGENDARY=4. Limiares podem ser sobrescritos por ID de escola.', 'default':{'strongLevel':4,'exceptionalLevel':8,'strongRarity':2,'exceptionalRarity':3},'irons_spellbooks:ender':{'strongLevel':2,'exceptionalLevel':6,'strongRarity':1,'exceptionalRarity':3},'wind_spellbooks:wind':{'strongLevel':3,'exceptionalLevel':7,'strongRarity':2,'exceptionalRarity':3}}
}
policy['classes']['net.minecraft.world.item.ElytraItem']='EXCEPTIONAL'
policy['items'].update({'artifacts:whoopee_cushion':'COMMON','artifacts:novelty_drinking_hat':'PROGRESSION','artifacts:plastic_drinking_hat':'PROGRESSION','artifacts:lucky_scarf':'EXCEPTIONAL','artifacts:superstitious_hat':'EXCEPTIONAL','irons_jewelry:ring':'COMMON','irons_jewelry:necklace':'COMMON'})
policy['components'].append({'component':'irons_jewelry:jewelry_data','tier':'STRONG'})
for predicate in policy['components']:
    if predicate['component']=='irons_jewelry:jewelry_data':predicate['nonEmpty']='parts'
    if predicate['component']=='apotheosis:affixes':predicate['nonEmpty']=True
policy['powerfulEnchantments']={'minecraft:mending':'STRONG','apothic_enchanting:life_mending':'EXCEPTIONAL','apothic_enchanting:scavenger':'EXCEPTIONAL'}
policy['attributeThresholds'].update({'minecraft:generic.armor':{'minimum':9,'exceptional':16,'tier':'STRONG'},'minecraft:generic.knockback_resistance':{'minimum':0.5,'exceptional':1,'tier':'STRONG'},'neoforge:swim_speed':{'minimum':0.3,'exceptional':1,'tier':'STRONG'},'apothic_attributes:dodge_chance':{'minimum':0.1,'exceptional':0.4,'tier':'STRONG'}})
registry=ROOT/'validation/runtime-registry.json'
if registry.exists():
    actual={r['id'] for r in json.loads(registry.read_text(encoding='utf-8'))}
    absent={k:v for k,v in policy['items'].items() if k not in actual}
    (ROOT/'audit/unregistered-name-candidates.json').write_text(json.dumps(absent,indent=2)+'\n',encoding='utf-8')
    policy['items']={k:v for k,v in policy['items'].items() if k in actual}
out=ROOT/'src/main/resources/default-policy.json';out.parent.mkdir(parents=True,exist_ok=True);out.write_text(json.dumps(policy,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
print('Curated item rules:',len(rules))
