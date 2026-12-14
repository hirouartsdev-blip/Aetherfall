package dev.aetherfall.lwe.combat;

import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.entity.LweEntities;
import dev.aetherfall.lwe.sim.combat.CombatStyle;
import dev.aetherfall.lwe.sim.combat.Formation;
import dev.aetherfall.lwe.sim.combat.Tactics;
import net.minecraft.world.item.Items;

import java.util.UUID;

/**
 * Quem é quem na luta: estilo de cada povo, quem é besteiro e a patente para escolher o líder.
 *
 * <p>Besteiros (pedido do dono: "parede de escudos, besteiros atrás"): entre os soldados Pillager, 1 em cada 3 (e todo
 * batedor); entre os guardas Villager, 1 em cada 4. Sempre o mesmo para a mesma Persona. Campeão, Ogro, Goblin, mago e
 * vigia nunca são besteiros.
 */
public final class CombatRoles {
    private CombatRoles() {}

    public static CombatStyle style(CivilianBody b) {
        var t = b.getType();
        if (t == LweEntities.OGRE.get()) return CombatStyle.BRUTE;
        if (t == LweEntities.GOBLIN.get()) return CombatStyle.SWARM;
        return b.persona().map(p -> CombatStyle.ofSpecies(p.species().path()))
                .orElse(t == LweEntities.PILLAGER.get() ? CombatStyle.AGGRESSIVE : CombatStyle.DISCIPLINED);
    }

    /** Este lutador anda de besta (o kit dá a besta; ver {@code CivilianBody.Kit}). */
    public static boolean crossbowman(CivilianBody b) {
        if (!b.isFighter() || dev.aetherfall.lwe.magic.MageCombat.isMage(b)) return false;
        var t = b.getType();
        if (t == LweEntities.OGRE.get() || t == LweEntities.GOBLIN.get() || t == LweEntities.VILLAGER_CHAMPION.get()) return false;
        if (t != LweEntities.PILLAGER.get() && t != LweEntities.VILLAGER_GUARD.get()) return false;
        var prof = b.persona().flatMap(p -> p.profession()).map(k -> k.path()).orElse("");
        return crossbowman(b.personaId().orElse(b.getUUID()), t == LweEntities.PILLAGER.get(), prof);
    }

    /** A mesma regra, pela Persona (antes de ter corpo). */
    public static boolean crossbowmanById(UUID id, dev.aetherfall.lwe.sim.id.Key species, String job) {
        boolean pillager = species.path().equals("illager");
        if (!pillager && !(species.path().equals("villager") && job.equals("guard"))) return job.equals("scout");
        return crossbowman(id, pillager, job);
    }

    static boolean crossbowman(UUID id, boolean pillager, String job) {
        if (job.equals("scout")) return true;
        long h = Math.floorMod(id.getMostSignificantBits() ^ (id.getLeastSignificantBits() >>> 7), 1000L);
        return pillager ? h % 3 == 1 : h % 4 == 1;
    }

    /** Está com a arma de longe na mão (besteiro do grupo, não o vigia da luneta). */
    public static boolean ranged(CivilianBody b) {
        return !b.isLookout() && (b.getMainHandItem().is(Items.CROSSBOW) || b.getMainHandItem().is(Items.BOW)) && crossbowman(b);
    }

    public static boolean hasShield(CivilianBody b) {
        return b.getOffhandItem().is(Items.SHIELD);
    }

    /** Papel na formação. */
    public static Formation.Role role(CivilianBody b, boolean coverWounded) {
        if (ranged(b)) return Formation.Role.RANGED;
        if (coverWounded && b.getHealth() < b.getMaxHealth() * 0.4f) return Formation.Role.WOUNDED;
        return hasShield(b) ? Formation.Role.SHIELD : Formation.Role.MELEE;
    }

    public static int rank(CivilianBody b) {
        boolean elite = b.profession().map(d -> d.combat() > 1f).orElse(false);
        int vet = b.persona().map(p -> p.veterancy()).orElse(0);
        return Tactics.rankScore(elite, vet);
    }
}
