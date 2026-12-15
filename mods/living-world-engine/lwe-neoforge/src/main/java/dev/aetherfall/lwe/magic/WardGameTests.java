package dev.aetherfall.lwe.magic;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.beast.BeastWorld;
import dev.aetherfall.lwe.build.Lookout;
import dev.aetherfall.lwe.compat.ArcaneWardCompat;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.magic.ManaPool;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Barreira Arcana (mod do dono) numa Cidade com mago. Roda só com o arcane-ward 0.4.0 e o Iron's instalados:
 * {@code ./gradlew :lwe-neoforge:runGameTestServerWard -PlweModsDir=<pasta com arcane-ward-*.jar>}.
 * Sem jogador falso (o Iron's derruba o servidor de teste mandando dados a ele).
 */
@GameTestHolder("livingworld_ward")
@PrefixGameTestTemplate(false)
public final class WardGameTests {
    private static final int FLOOR = 2;

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void cityRaisesTheWardOnlyWhenTheBellRings(GameTestHelper h) {
        h.assertTrue(ArcaneWardCompat.loaded(), "Barreira Arcana não carregou (API mudou?)");
        var sim = LweServer.get().flatMap(LweServer::sim).orElseThrow();
        var bodies = LweServer.get().flatMap(LweServer::embodiment).orElseThrow();
        var ward = BeastWorld.get().orElseThrow().cityWard();
        for (int x = 0; x < 9; x++) for (int z = 0; z < 9; z++) h.setBlock(new BlockPos(x, FLOOR - 1, z), Blocks.STONE);
        Vec3 home = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, FLOOR, 4)));
        Settlement s = new Settlement(UUID.randomUUID(), "Cidade da barreira", Optional.of(Key.lwe("merchant_guild")),
                DimensionKeys.location(h.getLevel(), home), 8, List.of(), Optional.empty());
        s.setTier(SettlementTier.TOWN);
        sim.communities().addSettlement(s);
        sim.stockIn(s, Key.of("minecraft", "cobblestone"), 40, StockReason.ADMIN, 0);
        Persona p = sim.createPersona("Maga", Key.lwe("villager"), s.faction(), DimensionKeys.location(h.getLevel(), home),
                h.getLevel().getGameTime()).orElseThrow();
        h.assertTrue(sim.assignProfession(p, Key.lwe("mage")), "profissão de mago recusada");
        sim.moveIn(s, p);
        CivilianBody mage = (CivilianBody) bodies.embody(h.getLevel(), p).orElseThrow();
        ArcaneWardCompat.Ward w = null;
        try {
            long t = (h.getLevel().getGameTime() / 200 + 1) * 200;
            ward.step(h.getLevel(), s, t);
            w = ArcaneWardCompat.ownedBy(h.getLevel(), s.id()).orElseThrow(() -> new AssertionError("a cidade não ergueu o totem"));
            var totem = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("arcane_ward", "totem"));
            h.assertTrue(h.getLevel().getBlockState(w.pos()).is(totem), "o bloco do totem não está no mundo");
            h.assertTrue(s.stockpile().count(Key.of("minecraft", "cobblestone")) == 8, "o totem não custou a pedra");
            h.assertTrue(!w.enabled(), "a barreira começou ligada (morador de fora não voltaria)");
            // A maga abastece com a mana dela (perto do totem).
            mage.moveTo(w.center().x + 2, w.pos().getY(), w.center().z);
            var circle = sim.magic().circle(p);
            float before = mage.mageState().mana.mana(circle);
            double wardBefore = w.mana();
            for (int i = 0; i < 3; i++) ward.step(h.getLevel(), s, t + 20 + 20L * i);
            h.assertTrue(w.mana() > wardBefore, "o totem não recebeu mana: " + w.mana());
            float spent = before - mage.mageState().mana.mana(circle);
            h.assertTrue(Math.abs(spent - (w.mana() - wardBefore)) < 1.0, "mana do totem não saiu da maga: gastou " + spent
                    + ", totem ganhou " + (w.mana() - wardBefore));
            h.assertTrue(mage.mageState().mana.fraction(circle) >= 0.39f, "a maga doou demais e ficou sem poder lutar");
            // O sino toca: a barreira sobe; o perigo passa: desce.
            long alarm = t + 100;
            Lookout.raise(s, w.center().add(30, 0, 0), alarm);
            ward.step(h.getLevel(), s, alarm);
            h.assertTrue(w.enabled(), "a barreira não subiu com o sino");
            ward.step(h.getLevel(), s, alarm + 20 * 31);
            h.assertTrue(!w.enabled(), "a barreira não desceu depois do perigo");
            LivingWorld.LOG.info("Living World (teste): barreira em {} com {} de mana", w.pos().toShortString(), Math.round(w.mana()));
        } finally {
            if (w != null) h.getLevel().removeBlock(w.pos(), false);
            mage.setDuty(null, null);
            mage.discard();
            sim.killPersona(p, 0);
            sim.personas().remove(p.id());
            sim.communities().removeSettlement(s.id());
        }
        h.succeed();
    }
}
