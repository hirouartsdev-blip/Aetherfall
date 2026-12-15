package dev.aetherfall.lwe.magic;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Mago golemante com o Aether Golems do dono instalado (e Iron's e Sable):
 * {@code ./gradlew :lwe-neoforge:runGameTestServerGolem -PlweModsDir=<pasta com aethergolems-*.jar>}.
 */
@GameTestHolder("livingworld_golem")
@PrefixGameTestTemplate(false)
public final class GolemGameTests {
    private static final int FLOOR = 2;

    /** Todos os cajados instalados entram na escolha; o grau limita a raridade; a escola puxa o cajado com a cara dela. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void magesPickFromAllInstalledStaffs(GameTestHelper h) {
        var pool = IronsStaffs.pool();
        h.assertTrue(pool.size() >= 6, "poucos cajados: " + pool);
        java.util.Set<String> picked = new java.util.TreeSet<>();
        for (var c : dev.aetherfall.lwe.sim.magic.Circle.values()) {
            for (int i = 0; i < 20; i++) {
                var it = IronsStaffs.pick(new UUID(i, i * 31L), c, "");
                h.assertTrue(it != null && IronsStaffs.rank(it) <= Math.max(IronsStaffs.maxRank(c), 0) || c.ordinal() == 0,
                        "cajado raro demais para " + c + ": " + it);
                picked.add(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(it).toString());
            }
        }
        var ice = IronsStaffs.pick(UUID.randomUUID(), dev.aetherfall.lwe.sim.magic.Circle.ARCHMAGE, "irons_spellbooks:ice");
        LivingWorld.LOG.info("Living World (teste): cajados {} · escolhidos {} · arquimago de gelo: {}", pool.size(), picked, ice);
        h.assertTrue(picked.size() >= 3, "pouca variedade de cajados: " + picked);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aMageAwakensANatureGolemAgainstAnEnemy(GameTestHelper h) {
        h.assertTrue(Golemancy.available(), "Aether Golems não carregou (API mudou?)");
        var sim = LweServer.get().flatMap(LweServer::sim).orElseThrow();
        var bodies = LweServer.get().flatMap(LweServer::embodiment).orElseThrow();
        for (int x = 0; x < 9; x++) for (int z = 0; z < 9; z++) h.setBlock(new BlockPos(x, FLOOR - 1, z), Blocks.GRASS_BLOCK);
        Vec3 home = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, FLOOR, 4)));
        Settlement s = new Settlement(UUID.randomUUID(), "Vila do golem", Optional.of(Key.lwe("merchant_guild")),
                DimensionKeys.location(h.getLevel(), home), 16, List.of(), Optional.empty());
        s.setTier(SettlementTier.VILLAGE);
        sim.communities().addSettlement(s);
        // Sem semente pronta: a maga faz pela receita do dono com o estoque.
        for (String it : List.of("oak_sapling", "bone_meal", "glow_berries", "emerald"))
            sim.stockIn(s, Key.of("minecraft", it), 1, StockReason.ADMIN, 0);
        Persona p = sim.createPersona("Golemante", Key.lwe("villager"), s.faction(), DimensionKeys.location(h.getLevel(), home),
                h.getLevel().getGameTime()).orElseThrow();
        h.assertTrue(sim.assignProfession(p, Key.lwe("mage")), "profissão de mago recusada");
        p.grimoire().addArcana(20); // Iniciado
        sim.moveIn(s, p);
        bodies.pin(p.id()); // sem jogador por perto o corpo sumiria no meio do ritual
        CivilianBody mage = (CivilianBody) bodies.embody(h.getLevel(), p).orElseThrow();
        Zombie z = EntityType.ZOMBIE.create(h.getLevel());
        z.moveTo(home.x + 16, home.y, home.z);
        z.setNoAi(true);
        z.setInvulnerable(true);
        h.getLevel().addFreshEntity(z);
        h.onEachTick(() -> { if (mage.isAlive() && mage.getTarget() == null) mage.setTarget(z); });
        h.succeedWhen(() -> {
            h.assertTrue(mage.getMainHandItem().getItem() instanceof io.redspace.ironsspellbooks.item.weapons.StaffItem,
                    "a maga não segura um cajado: " + mage.getMainHandItem());
            var id = Golemancy.golemId(s);
            h.assertTrue(id.isPresent(), "nenhum golem ainda (maga viva " + mage.isAlive() + ", alvo " + mage.getTarget()
                    + ", mão " + mage.getOffhandItem() + ", conjurando " + mage.isCastingSpell() + ", distância " + Math.round(mage.distanceTo(z)) + ")");
            var g = h.getLevel().getEntity(id.get());
            h.assertTrue(g != null && g.isAlive(), "o golem não está no mundo");
            h.assertTrue(s.stockpile().count(Golemancy.SEED) == 1, "a semente não foi feita pela receita (2) e gasta (1): "
                    + s.stockpile().count(Golemancy.SEED));
            h.assertTrue(s.stockpile().count(Key.of("minecraft", "emerald")) == 0, "a receita não gastou a esmeralda");
            LivingWorld.LOG.info("Living World (teste): golem {} em {}", g.getType(), g.blockPosition().toShortString());
            g.discard();
            z.discard();
            bodies.unpin(p.id());
            mage.discard();
            sim.killPersona(p, 0);
            sim.personas().remove(p.id());
            sim.communities().removeSettlement(s.id());
        });
    }
}
