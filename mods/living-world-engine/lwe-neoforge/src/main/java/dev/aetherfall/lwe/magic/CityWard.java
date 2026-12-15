package dev.aetherfall.lwe.magic;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.build.Lookout;
import dev.aetherfall.lwe.compat.ArcaneWardCompat;
import dev.aetherfall.lwe.compat.ArcaneWardCompat.Ward;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.magic.ManaPool;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Defesa mágica da cidade (9.4) com o Totem da Barreira Arcana (mod do dono, aprovado em 2026-12-14).
 *
 * <ul>
 *   <li><b>Totem:</b> uma Cidade (ou Capital) que tem mago ergue um totem no centro, com a vila como dona. Custa pedra
 *       do estoque. Só com jogador perto (chunk carregado); a barreira é do mod do dono e ele guarda tudo no save dele.</li>
 *   <li><b>Mana de verdade:</b> os magos livres andam até o totem e passam mana deles (a mesma que gastam em magia),
 *       com o rastro de partículas, até o totem ficar bem abastecido. Ninguém cria mana do nada.</li>
 *   <li><b>Portões fechados só no ataque:</b> a barreira do dono só deixa passar jogadores da lista, nunca criaturas. Se
 *       ficasse ligada, morador de fora não voltaria para casa. Por isso a vila a liga quando o sino toca (vigia ou fera
 *       agressiva) e desliga quando o perigo passa. Os jogadores por perto entram na lista dela.</li>
 * </ul>
 */
public final class CityWard {
    /** Pedra que o totem custa (a pedra lavrada e o cristal da receita do dono a vila não sabe fazer). */
    static final Key STONE = Key.of("minecraft", "cobblestone");
    static final int STONE_COST = 32;
    /** Os magos abastecem até esta fração da capacidade. */
    static final double FILL = 0.6;
    /** Mana por segundo que um mago passa (a mesma taxa da Transferência de Mana do jogador). */
    static final float TRANSFER_PER_SECOND = 40;
    /** O mago para de doar quando a própria mana cai a esta fração (fica com o bastante para lutar). */
    static final float KEEP = 0.4f;

    private final MinecraftServer server;
    private final WorldSim sim;
    /** Mago → vila para a qual está abastecendo. */
    private final Map<UUID, UUID> feeding = new HashMap<>();

    public CityWard(MinecraftServer server, WorldSim sim, BudgetScheduler scheduler) {
        this.server = server;
        this.sim = sim;
        scheduler.register("livingworld:city-ward", 20, 41, this::pass);
    }

    private boolean pass(long now, Budget budget) {
        if (!ArcaneWardCompat.loaded()) return true;
        for (Settlement s : sim.communities().settlements()) {
            if (!budget.hasTime()) return false;
            ServerLevel level = server.getLevel(DimensionKeys.levelKey(s.center().dimension()));
            if (level == null || s.abandoned()) continue;
            BlockPos c = DimensionKeys.blockPos(s.center());
            if (!level.isLoaded(c)) continue;
            step(level, s, now);
        }
        return true;
    }

    /** Um passo da vila. Público para o teste. */
    public void step(ServerLevel level, Settlement s, long now) {
        Optional<Ward> ward = ArcaneWardCompat.ownedBy(level, s.id());
        if (ward.isEmpty()) {
            if (now % 200 == 0 && wants(s)) build(level, s);
            return;
        }
        Ward w = ward.get();
        boolean danger = Lookout.alerted(s, now).isPresent();
        if (danger && !w.enabled() && w.mana() > 0) {
            for (ServerPlayer p : level.players())
                if (p.position().distanceTo(w.center()) < w.radius() + 64) ArcaneWardCompat.allow(level, w, p.getUUID(), p.getGameProfile().getName());
            ArcaneWardCompat.setEnabled(level, w, true);
            level.playSound(null, w.pos(), SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 3f, 1.2f);
            LivingWorld.LOG.info("Living World: 🔮 {} ergueu a barreira arcana (mana {}/{})", s.name(), Math.round(w.mana()), Math.round(w.capacity()));
            releaseAll(level, s);
        } else if (danger && w.enabled()) {
            // Quem chega durante o ataque (jogador) também entra na lista.
            if (now % 100 == 0) for (ServerPlayer p : level.players())
                if (p.position().distanceTo(w.center()) < w.radius() + 32) ArcaneWardCompat.allow(level, w, p.getUUID(), p.getGameProfile().getName());
        } else if (!danger && w.enabled()) {
            ArcaneWardCompat.setEnabled(level, w, false);
            level.playSound(null, w.pos(), SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 2f, 1.2f);
            LivingWorld.LOG.info("Living World: 🔮 {} baixou a barreira: o perigo passou", s.name());
        }
        if (!danger) feed(level, s, w, now);
    }

    /** Cidade ou Capital, com pelo menos um mago morando nela. */
    boolean wants(Settlement s) {
        if (s.tier().ordinal() < SettlementTier.TOWN.ordinal()) return false;
        for (UUID id : s.residentList()) {
            var p = sim.personas().get(id);
            if (p.isPresent() && p.get().alive() && sim.magic().isMage(p.get())) return true;
        }
        return false;
    }

    /** Ergue o totem perto do centro, fora dos lotes, sem encostar em outra barreira. */
    Optional<Ward> build(ServerLevel level, Settlement s) {
        if (s.stockpile().count(STONE) < STONE_COST) return Optional.empty();
        double radius = s.radius() + 16;
        BlockPos c = DimensionKeys.blockPos(s.center());
        for (int r = 2; r <= 12; r++) {
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                int x = c.getX() + dx, z = c.getZ() + dz;
                if (inLot(s, x, z)) continue;
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                BlockPos base = new BlockPos(x, y, z);
                if (!level.getBlockState(base.below()).isFaceSturdy(level, base.below(), net.minecraft.core.Direction.UP)) continue;
                if (!level.getBlockState(base).canBeReplaced() || !level.getBlockState(base.above()).isAir()
                        || !level.getBlockState(base.above(2)).isAir()) continue;
                if (ArcaneWardCompat.overlaps(level, Vec3.atCenterOf(base), radius)) return Optional.empty();
                var w = ArcaneWardCompat.build(level, base, s.id(), s.name(), radius);
                if (w.isPresent()) {
                    sim.stockOut(s, STONE, STONE_COST, StockReason.BUILT, level.getGameTime());
                    LweServer.get().ifPresent(LweServer::markDirty);
                    level.playSound(null, base, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 2f, 1f);
                    LivingWorld.LOG.info("Living World: 🔮 {} ergueu um totem da barreira arcana em {}", s.name(), base.toShortString());
                }
                return w;
            }
        }
        return Optional.empty();
    }

    private static boolean inLot(Settlement s, int x, int z) {
        for (Building b : s.buildings()) if (b.overlaps(x, z, 1, 1, 1)) return true;
        return false;
    }

    /** Magos livres abastecem o totem até {@link #FILL}, com a mana deles. */
    void feed(ServerLevel level, Settlement s, Ward w, long now) {
        boolean needs = w.mana() < w.capacity() * FILL;
        Vec3 crystal = w.center();
        for (UUID id : s.residentList()) {
            var b = LweServer.get().flatMap(LweServer::embodiment).flatMap(e -> e.body(id)).orElse(null);
            if (!(b instanceof CivilianBody mage) || !mage.isAlive() || !MageCombat.isMage(mage)) continue;
            boolean mine = s.id().equals(feeding.get(mage.getUUID()));
            var p = mage.persona().orElse(null);
            if (p == null) continue;
            var circle = sim.magic().circle(p);
            ManaPool pool = mage.mageState().mana;
            boolean able = needs && mage.getTarget() == null && !pool.exhausted() && pool.fraction(circle) > KEEP
                    && (mine || !mage.onDuty())
                    && mage.activity().map(a -> a != dev.aetherfall.lwe.sim.life.Activity.SLEEP).orElse(true);
            if (!able) {
                if (mine) release(mage);
                continue;
            }
            feeding.put(mage.getUUID(), s.id());
            if (mage.position().distanceTo(crystal) > 6) {
                Vec3 dir = mage.position().subtract(crystal).multiply(1, 0, 1);
                dir = dir.lengthSqr() < 1e-3 ? new Vec3(1, 0, 0) : dir.normalize();
                mage.setDutyWalk(Vec3.atBottomCenterOf(w.pos()).add(dir.scale(3.5)), crystal);
                continue;
            }
            mage.getLookControl().setLookAt(crystal);
            float give = Math.min(TRANSFER_PER_SECOND, pool.mana(circle) - ManaPool.max(circle) * KEEP);
            if (give <= 0) continue;
            double took = ArcaneWardCompat.addMana(level, w, give);
            if (took <= 0) continue;
            pool.pay(circle, (float) took);
            mage.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            Vec3 from = mage.getEyePosition().add(mage.getLookAngle().scale(0.4));
            Vec3 d = crystal.subtract(from);
            for (int i = 1; i <= 10; i++) {
                Vec3 at = from.add(d.scale(i / 10.0));
                level.sendParticles(ParticleTypes.ENCHANT, at.x, at.y, at.z, 2, 0.05, 0.05, 0.05, 0.0);
            }
            level.sendParticles(ParticleTypes.END_ROD, crystal.x, crystal.y, crystal.z, 3, 0.15, 0.15, 0.15, 0.01);
            if (now % 40 == 0) level.playSound(null, w.pos(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1f, 1.4f);
        }
    }

    private void release(CivilianBody mage) {
        feeding.remove(mage.getUUID());
        mage.setDuty(null, null);
    }

    private void releaseAll(ServerLevel level, Settlement s) {
        feeding.entrySet().removeIf(e -> {
            if (!e.getValue().equals(s.id())) return false;
            if (level.getEntity(e.getKey()) instanceof CivilianBody cb) cb.setDuty(null, null);
            return true;
        });
    }
}
