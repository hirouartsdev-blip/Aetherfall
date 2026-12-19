package dev.aetherfall.lwe.magic;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.magic.SpellInfo;
import dev.aetherfall.lwe.sim.magic.SpellInfo.Role;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.magic.SpellSelectionManager;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.spells.CastingMobAimingData;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Os magos lançam as magias do Iron's Spells 'n Spellbooks (e dos addons que registram magias nele).
 *
 * <p>O Iron's é "All Rights Reserved": aqui só chamamos a API pública dele em tempo de jogo, nada é copiado. O passo a
 * passo é o mesmo que os magos do próprio Iron's seguem (olhar o alvo, {@code checkPreCastConditions},
 * {@code onServerPreCast}, um tick por vez com {@code onServerCastTick}, e {@code onCast} no fim da magia longa ou a cada
 * 10 ticks da contínua). Os dados de magia do mago vêm do próprio Iron's ({@link MagicData#getPlayerMagicData}, que
 * serve para qualquer criatura). A mana é nossa ({@code ManaPool}, em {@link MageCombat}): cada magia custa o que o
 * Iron's cobra do jogador ({@link #manaCost}).
 *
 * <p>Uma magia que dá erro ao ser lançada por um NPC é desligada para os magos até o servidor reiniciar (fica no log).
 */
final class IronsSpellcaster implements Spellcaster {
    /** Papel de magias que o nome não deixa claro. O resto sai das palavras do nome ({@link #roleOf}). */
    static final Map<String, Role> ROLES = Map.ofEntries(
            Map.entry("irons_spellbooks:counterspell", Role.DEFENSE),
            Map.entry("irons_spellbooks:evasion", Role.DEFENSE),
            Map.entry("irons_spellbooks:abyssal_shroud", Role.DEFENSE),
            Map.entry("irons_spellbooks:oakskin", Role.DEFENSE),
            Map.entry("irons_spellbooks:frostbite", Role.DEFENSE),
            Map.entry("irons_spellbooks:heartstop", Role.DEFENSE),
            Map.entry("irons_spellbooks:charge", Role.SUPPORT),
            Map.entry("irons_spellbooks:haste", Role.SUPPORT),
            Map.entry("irons_spellbooks:fortify", Role.SUPPORT),
            Map.entry("irons_spellbooks:cleanse", Role.SUPPORT),
            Map.entry("irons_spellbooks:invisibility", Role.UTILITY),
            Map.entry("irons_spellbooks:true_invisibility", Role.UTILITY),
            Map.entry("irons_spellbooks:wololo", Role.UTILITY),
            Map.entry("irons_spellbooks:spider_aspect", Role.SUPPORT),
            Map.entry("irons_spellbooks:echoing_strikes", Role.SUPPORT),
            Map.entry("irons_spellbooks:raise_dead", Role.SUMMON),
            Map.entry("irons_spellbooks:sacrifice", Role.UTILITY),
            Map.entry("irons_spellbooks:scapegoat", Role.UTILITY),
            Map.entry("irons_spellbooks:throw", Role.UTILITY),
            Map.entry("irons_spellbooks:gust", Role.ATTACK),
            Map.entry("irons_spellbooks:black_hole", Role.ATTACK),
            // Aether Golems (mod do dono): despertar é do mago golemante (Golemancy); comandos e levitar não são de luta.
            Map.entry("aethergolems:awaken_golem", Role.UTILITY),
            Map.entry("aethergolems:awaken_nature_golem", Role.UTILITY),
            Map.entry("aethergolems:command_attack", Role.UTILITY),
            Map.entry("aethergolems:command_walk", Role.UTILITY),
            Map.entry("aethergolems:command_sleep", Role.UTILITY),
            Map.entry("aethergolems:command_hand", Role.UTILITY),
            Map.entry("aethergolems:levitate", Role.MOVE));

    private final Set<String> broken = new HashSet<>();

    static Spellcaster create() {
        LivingWorld.LOG.info("Living World: magos lançam as magias do Iron's Spells");
        return new IronsSpellcaster();
    }

    @Override
    public List<SpellInfo> catalog() {
        List<SpellInfo> out = new ArrayList<>();
        for (AbstractSpell s : SpellRegistry.REGISTRY) {
            if (s == SpellRegistry.none() || !s.isEnabled()) continue;
            String id = s.getSpellResource().toString();
            out.add(new SpellInfo(id, s.getSchoolType().getId().toString(), s.getMinRarity(), s.getMaxLevel(), roleOf(id)));
        }
        return out;
    }

    /** Papel da magia pela lista acima ou pelas palavras do nome. Sem pista: ataque. */
    static Role roleOf(String id) {
        Role r = ROLES.get(id);
        if (r != null) return r;
        String n = id.substring(id.indexOf(':') + 1);
        if (has(n, "teleport", "_step", "dash", "wing", "leap", "blink", "jump", "dive", "fly", "flight")) return Role.MOVE;
        if (has(n, "telekinesis", "ender_chest", "recall", "portal", "pocket", "light", "sight", "vision", "echolocation",
                "horse", "mount", "climb", "detect", "reveal", "invisib")) return Role.UTILITY;
        if (has(n, "summon", "raise", "conjure", "vex", "wolves", "army", "minion", "familiar", "call_")) return Role.SUMMON;
        if (has(n, "shield", "ward", "barrier", "shroud", "armor", "armour", "aegis", "guard", "protect", "skin")) return Role.DEFENSE;
        if (has(n, "heal", "regen", "bless", "cure", "mend", "restor", "rejuven", "haste", "empower", "buff", "fortif", "strength", "might"))
            return Role.SUPPORT;
        return Role.ATTACK;
    }

    private static boolean has(String n, String... words) {
        for (String w : words) if (n.contains(w)) return true;
        return false;
    }

    @Nullable
    private static AbstractSpell spell(String id) {
        AbstractSpell s = SpellRegistry.getSpell(id);
        return s == null || s == SpellRegistry.none() ? null : s;
    }

    @Override
    public boolean begin(CivilianBody mage, ServerLevel world, SpellInfo info, int level, LivingEntity target) {
        if (broken.contains(info.id())) return false;
        AbstractSpell spell = spell(info.id());
        if (spell == null) return false;
        MagicData md = MagicData.getPlayerMagicData(mage);
        if (md.isCasting()) return false;
        int lvl = Math.max(spell.getMinLevel(), Math.min(level, spell.getMaxLevel()));
        try {
            if (target != mage) look(mage, target);
            if (!spell.checkPreCastConditions(world, lvl, mage, md)) return false;
            if (spell == SpellRegistry.RAY_OF_SIPHONING_SPELL.get()) md.setAdditionalCastData(new CastingMobAimingData());
            md.initiateCast(spell, lvl, spell.getEffectiveCastTime(lvl, mage), CastSource.MOB, SpellSelectionManager.MAINHAND);
            spell.onServerPreCast(world, lvl, mage, md);
            mage.setCastingSpell(info.id());
            if (spell.getCastType() == CastType.INSTANT) {
                spell.onCast(world, lvl, mage, CastSource.MOB, md);
                finish(mage, world, spell, lvl, md, false);
            }
            return true;
        } catch (RuntimeException e) {
            fail(mage, info.id(), e);
            return false;
        }
    }

    @Override
    public boolean tick(CivilianBody mage, ServerLevel world, @Nullable LivingEntity target) {
        MagicData md = MagicData.getPlayerMagicData(mage);
        if (!md.isCasting()) {
            mage.setCastingSpell("");
            return false;
        }
        AbstractSpell spell = md.getCastingSpell().getSpell();
        int lvl = md.getCastingSpellLevel();
        try {
            md.handleCastDuration();
            spell.onServerCastTick(world, lvl, mage, md);
            if (target != null && target != mage && target.isAlive()) look(mage, target);
            int left = md.getCastDurationRemaining();
            if (left <= 0) {
                if (spell.getCastType() == CastType.LONG || spell.getCastType() == CastType.INSTANT)
                    spell.onCast(world, lvl, mage, CastSource.MOB, md);
                finish(mage, world, spell, lvl, md, false);
                return false;
            }
            if (spell.getCastType() == CastType.CONTINUOUS && (left + 1) % 10 == 0)
                spell.onCast(world, lvl, mage, CastSource.MOB, md);
            return true;
        } catch (RuntimeException e) {
            fail(mage, spell.getSpellResource().toString(), e);
            md.resetCastingState();
            mage.setCastingSpell("");
            return false;
        }
    }

    @Override
    public void cancel(CivilianBody mage, ServerLevel world) {
        MagicData md = MagicData.getPlayerMagicData(mage);
        if (md.isCasting()) {
            AbstractSpell spell = md.getCastingSpell().getSpell();
            try {
                finish(mage, world, spell, md.getCastingSpellLevel(), md, true);
            } catch (RuntimeException e) {
                md.resetCastingState();
            }
        }
        mage.setCastingSpell("");
    }

    private static void finish(CivilianBody mage, ServerLevel world, AbstractSpell spell, int lvl, MagicData md, boolean cancelled) {
        spell.onServerCastComplete(world, lvl, mage, md, cancelled);
        md.resetCastingState();
        mage.setCastingSpell("");
    }

    /** O custo de mana do próprio Iron's (o mesmo que o jogador paga). */
    @Override
    public int manaCost(SpellInfo info, int level) {
        AbstractSpell spell = spell(info.id());
        if (spell == null) return 20;
        try {
            return Math.max(0, spell.getManaCost(Math.max(spell.getMinLevel(), Math.min(level, spell.getMaxLevel()))));
        } catch (RuntimeException e) {
            return 20;
        }
    }

    @Override
    public int cooldown(SpellInfo info, int level) {
        AbstractSpell spell = spell(info.id());
        // O tempo de espera do Iron's é pensado para jogador (até minutos); para o NPC, entre 2 e 15 segundos.
        int cd = spell == null ? 100 : spell.getSpellCooldown();
        return Math.max(40, Math.min(300, cd / 2));
    }

    private void fail(CivilianBody mage, String id, RuntimeException e) {
        if (broken.add(id))
            LivingWorld.LOG.warn("Living World: a magia {} deu erro lançada por um NPC ({}); desligada para os magos até reiniciar",
                    id, mage, e);
    }

    /** Olha para o alvo na hora (cabeça, corpo e mira), como os magos do Iron's. */
    static void look(CivilianBody mage, LivingEntity target) {
        // Contra golem (combate tático): mira na junta da vez (perna, braço, núcleo), não no meio do golem.
        var part = dev.aetherfall.lwe.combat.GolemSupport.partPoint(mage, target);
        mage.lookAt(EntityAnchorArgument.Anchor.EYES, part != null ? part : target.getEyePosition());
        mage.setYHeadRot(mage.getYRot());
        mage.setYBodyRot(mage.getYRot());
        mage.yRotO = mage.getYRot();
        mage.xRotO = mage.getXRot();
    }
}
