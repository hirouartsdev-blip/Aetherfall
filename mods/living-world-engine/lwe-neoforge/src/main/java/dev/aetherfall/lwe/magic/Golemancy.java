package dev.aetherfall.lwe.magic;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.life.ItemCatalogs;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.magic.Circle;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Mago golemante (pedido do dono, 2026-12-15): na defesa da vila, um mago desperta o <b>Golem da Natureza</b> do
 * Aether Golems (mod do dono) e manda o golem atacar o inimigo, como o jogador faz com "Golem: Atacar".
 *
 * <ul>
 *   <li>Precisa da <b>Semente Ancestral</b>, como o jogador: sai do estoque da vila ou o mago a faz pela receita do
 *       dono (muda + farinha de osso + bagas brilhantes + esmeralda = 2 sementes), se a vila tiver tudo.</li>
 *   <li>Ritual de 2,5 s: o mago para, segura a semente, círculo de esporos no chão; o golem brota entre o mago e o
 *       inimigo. O golem da natureza é temporário (o mod do dono o desfaz em folhas no fim) e serve ao mago.</li>
 *   <li>Mago do grau Iniciado para cima, um golem por vila de cada vez, e no máximo um a cada 3 minutos.</li>
 *   <li>Funciona com as duas versões do Aether Golems: a do código-fonte (golem que cresce; aqui sai num tamanho
 *       médio, para não esmagar a vila) e a do jar do pack de 2026-12-09 (golem grande).</li>
 * </ul>
 * Tudo por reflexão: o jar do dono não está em nenhum repositório; nada dele é copiado.
 */
public final class Golemancy {
    private Golemancy() {}

    static final String MOD_ID = "aethergolems";
    static final Key SEED = Key.of(MOD_ID, "ancient_seed");
    /** Golem de pedra: Totem da Imortalidade, como o jogador faz com a magia "Despertar Golem". */
    static final Key TOTEM = Key.of("minecraft", "totem_of_undying");
    static final long RITUAL = 50;
    static final long COOLDOWN = 20 * 180;
    /** Tamanho do golem na versão que cresce (1 = o grande de 21 blocos): médio, uns 12 blocos. */
    static final double SCALE = 0.55;

    private record Ritual(long start, UUID target, Vec3 ground, float yaw, boolean stone) {}

    private static final Map<UUID, Ritual> rituals = new HashMap<>();
    /** Vila → golem de agora. */
    private static final Map<UUID, UUID> golems = new HashMap<>();
    private static final Map<UUID, Long> lastGolem = new HashMap<>();
    private static Boolean ok;

    static boolean available() {
        if (ok == null) ok = ModList.get() != null && ModList.get().isLoaded(MOD_ID) && natureSpell() != null;
        return ok;
    }

    /** Um tick do mago em luta. Devolve true enquanto ele está no ritual (não faz mais nada). */
    static boolean tick(CivilianBody mage, ServerLevel level, WorldSim sim) {
        if (!available()) return false;
        Persona p = mage.persona().orElse(null);
        Settlement home = p == null ? null : sim.homeOf(p).orElse(null);
        if (home == null) return false;
        long now = level.getGameTime();
        Ritual r = rituals.get(mage.getUUID());
        if (r != null) return ritual(mage, level, sim, home, r, now);
        // Golem já de pé: ataca o inimigo do mago.
        LivingEntity target = mage.getTarget();
        Entity g = golemOf(level, home);
        if (g != null) {
            if (target != null && target.isAlive() && now % 40 == 0) attack(g, target);
            return false;
        }
        if (target == null || !target.isAlive() || mage.isCastingSpell()) return false;
        if (sim.magic().circle(p).ordinal() < Circle.ADEPT.ordinal()) return false;
        if (now - lastGolem.getOrDefault(home.id(), -COOLDOWN) < COOLDOWN) return false;
        double d = mage.distanceTo(target);
        if (d < 8 || d > 40) return false;
        // Com Totem da Imortalidade no estoque: golem de pedra (fica, não vira folhas). Senão, o da Natureza (semente).
        boolean stone = home.stockpile().count(TOTEM) > 0;
        if (!stone && !haveSeed(sim, home, now)) return false;
        Vec3 toward = target.position().subtract(mage.position()).multiply(1, 0, 1);
        Vec3 spot = mage.position().add(toward.scale(0.4));
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(spot.x), (int) Math.floor(spot.z));
        float yaw = (float) Math.toDegrees(Math.atan2(-toward.x, toward.z));
        rituals.put(mage.getUUID(), new Ritual(now, target.getUUID(), new Vec3(spot.x, y, spot.z), yaw, stone));
        sim.stockOut(home, stone ? TOTEM : SEED, 1, StockReason.CONSUMED, now);
        Item seed = stone ? net.minecraft.world.item.Items.TOTEM_OF_UNDYING
                : BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(MOD_ID, "ancient_seed"));
        mage.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(seed));
        level.playSound(null, mage.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.NEUTRAL, 1.5f, 0.7f);
        LivingWorld.LOG.info("Living World: 🌳 {} de {} começa a despertar o Golem {} (totens no estoque: {})", p.name(), home.name(),
                stone ? "de Pedra" : "da Natureza", home.stockpile().count(TOTEM));
        return true;
    }

    private static boolean ritual(CivilianBody mage, ServerLevel level, WorldSim sim, Settlement home, Ritual r, long now) {
        mage.getNavigation().stop();
        mage.getLookControl().setLookAt(r.ground());
        long t = now - r.start();
        double rad = 2 + 4 * Math.min(1, t / (double) RITUAL);
        for (int i = 0; i < 24; i++) {
            double a = 2 * Math.PI * i / 24 + t * 0.1;
            level.sendParticles(r.stone() ? ParticleTypes.ENCHANT : ParticleTypes.HAPPY_VILLAGER, r.ground().x + Math.cos(a) * rad, r.ground().y + 0.2,
                    r.ground().z + Math.sin(a) * rad, 1, 0, 0.05, 0, 0);
        }
        level.sendParticles(r.stone() ? ParticleTypes.TOTEM_OF_UNDYING : ParticleTypes.SPORE_BLOSSOM_AIR, r.ground().x, r.ground().y + 1, r.ground().z, 6, 1.0, 1.0, 1.0, 0);
        if (t % 10 == 0) mage.swing(InteractionHand.MAIN_HAND);
        if (t < RITUAL) return true;
        rituals.remove(mage.getUUID());
        Persona p = mage.persona().orElse(null);
        int spellLevel = p == null ? 1 : Math.max(1, 1 + sim.magic().circle(p).ordinal() / 2);
        Entity golem = summon(level, mage, spellLevel, r.ground(), r.yaw(), r.stone());
        mage.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        if (golem == null) {
            LivingWorld.LOG.info("Living World: 🌳 o Golem da Natureza não brotou (sem chão ou API mudou)");
            return false;
        }
        golems.put(home.id(), golem.getUUID());
        lastGolem.put(home.id(), now);
        Entity target = level.getEntity(r.target());
        if (target instanceof LivingEntity le && le.isAlive()) attack(golem, le);
        LivingWorld.LOG.info("Living World: 🌳 {} despertou um Golem {} em {}", home.name(), r.stone() ? "de Pedra" : "da Natureza", BlockPos.containing(r.ground()).toShortString());
        return false;
    }

    /** A vila tem semente, ou o mago faz pela receita do dono com o que há no estoque (rende 2). */
    static boolean haveSeed(WorldSim sim, Settlement s, long now) {
        if (s.stockpile().count(SEED) > 0) return true;
        Key bone = Key.of("minecraft", "bone_meal"), berries = Key.of("minecraft", "glow_berries"), emerald = Key.of("minecraft", "emerald");
        if (s.stockpile().count(bone) < 1 || s.stockpile().count(berries) < 1 || s.stockpile().count(emerald) < 1) return false;
        Key sapling = null;
        for (Key k : s.stockpile().items()) if (k.path().endsWith("_sapling") && s.stockpile().count(k) > 0) { sapling = k; break; }
        if (sapling == null) return false;
        for (Key k : new Key[]{sapling, bone, berries, emerald}) sim.stockOut(s, k, 1, StockReason.CRAFTED, now);
        sim.stockIn(s, SEED, 2, StockReason.CRAFTED, now);
        return true;
    }

    static Entity golemOf(ServerLevel level, Settlement s) {
        UUID id = golems.get(s.id());
        if (id == null) return null;
        Entity e = level.getEntity(id);
        if (e == null || !e.isAlive() || e.isRemoved()) { golems.remove(s.id()); return null; }
        return e;
    }

    // ------------------------------------------------------------------ API do Aether Golems (reflexão)

    private static Object natureSpell() {
        return spell("AWAKEN_NATURE_GOLEM");
    }

    /** A magia do golem de pedra ("Despertar Golem"); nulo nas versões que não têm. */
    private static Object stoneSpell() {
        return spell("AWAKEN_GOLEM");
    }

    private static Object spell(String field) {
        try {
            Class<?> mod = Class.forName("dev.aetherfall.golems.AetherGolems");
            Object supplier = mod.getField(field).get(null);
            return ((java.util.function.Supplier<?>) supplier).get();
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            return null;
        }
    }

    /**
     * Desperta o golem. Versão nova: {@code AwakenGolemSpell.summon(ServerLevel, LivingEntity, int, double, Vec3, float)}
     * (gasta a semente da mão). Versão do pack (2026-12-09): {@code GolemCoreEntity.create(level, chão + 10,5, yaw, mana,
     * dono, GolemKind.NATURE)} e a madeira do bioma, como a magia dela faz.
     */
    static Entity summon(ServerLevel level, LivingEntity mage, int spellLevel, Vec3 ground, float yaw) {
        return summon(level, mage, spellLevel, ground, yaw, false);
    }

    static Entity summon(ServerLevel level, LivingEntity mage, int spellLevel, Vec3 ground, float yaw, boolean stone) {
        Object spell = stone && stoneSpell() != null ? stoneSpell() : natureSpell();
        if (spell == null) return null;
        try {
            Method m = spell.getClass().getMethod("summon", ServerLevel.class, LivingEntity.class, int.class, double.class, Vec3.class, float.class);
            return (Entity) m.invoke(spell, level, mage, spellLevel, SCALE, ground, yaw);
        } catch (NoSuchMethodException old) {
            try {
                Class<?> core = Class.forName("dev.aetherfall.golems.entity.GolemCoreEntity");
                Class<?> kind = Class.forName("dev.aetherfall.golems.golem.GolemKind");
                Object nature = kind.getField("NATURE").get(null);
                Method create = core.getMethod("create", ServerLevel.class, Vec3.class, float.class, float.class, Entity.class, kind);
                Entity e = (Entity) create.invoke(null, level, ground.add(0, 10.5, 0), yaw, 3000f, mage, nature);
                level.addFreshEntity(e);
                Object body = core.getMethod("getBody").invoke(e);
                Object wood = kind.getMethod("woodFor", net.minecraft.core.Holder.class).invoke(null, level.getBiome(BlockPos.containing(ground)));
                body.getClass().getMethod("setWood", String.class).invoke(body, wood);
                level.sendParticles(ParticleTypes.HAPPY_VILLAGER, ground.x, ground.y + 0.3, ground.z, 60, 2.0, 0.3, 2.0, 0);
                level.playSound(null, ground.x, ground.y, ground.z, SoundEvents.BONE_MEAL_USE, SoundSource.NEUTRAL, 1f, 1f);
                return e;
            } catch (ReflectiveOperationException | RuntimeException e2) {
                LivingWorld.LOG.warn("Living World: Aether Golems com API diferente ({})", e2.toString());
                return null;
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            LivingWorld.LOG.warn("Living World: o Golem da Natureza falhou ao brotar ({})", e.toString());
            return null;
        }
    }

    /** {@code core.brain().attack(alvo)}: o mesmo que a magia "Golem: Atacar" faz. */
    static void attack(Entity golem, LivingEntity target) {
        try {
            Object brain = golem.getClass().getMethod("brain").invoke(golem);
            brain.getClass().getMethod("attack", LivingEntity.class).invoke(brain, target);
        } catch (ReflectiveOperationException | RuntimeException e) {
            // golem sem cérebro (API mudou): ele ainda defende o dono sozinho
        }
    }

    /** Para o teste. */
    static Optional<UUID> golemId(Settlement s) { return Optional.ofNullable(golems.get(s.id())); }
}
