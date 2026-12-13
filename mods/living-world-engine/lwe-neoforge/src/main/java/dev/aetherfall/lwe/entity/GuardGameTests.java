package dev.aetherfall.lwe.entity;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.embodiment.EmbodimentManager;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Guardas e Campeão com corpo: equipamento, socorro, escudo e recuo. */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GuardGameTests {
    private static final Key GUILD = Key.lwe("merchant_guild"), VILLAGER = Key.lwe("villager");

    private GuardGameTests() {}

    private static WorldSim sim() {
        return LweServer.get().flatMap(LweServer::sim).orElseThrow();
    }

    private static EmbodimentManager bodies() {
        return LweServer.get().flatMap(LweServer::embodiment).orElseThrow();
    }

    /** Um teste: assentamento, moradores e corpos criados aqui; {@link #cleanup} apaga tudo no fim. */
    private record Scene(GameTestHelper h, Settlement home, List<Persona> people, List<net.minecraft.world.entity.Entity> extra) {
        static Scene of(GameTestHelper h) {
            Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 2, 4)));
            Settlement s = new Settlement(UUID.randomUUID(), "Vila do teste", Optional.of(GUILD), DimensionKeys.location(h.getLevel(), c),
                    24, List.of(), Optional.empty());
            sim().communities().addSettlement(s);
            return new Scene(h, s, new ArrayList<>(), new ArrayList<>());
        }

        CivilianBody body(String job, BlockPos at) {
            Vec3 pos = Vec3.atBottomCenterOf(h.absolutePos(at));
            Persona p = sim().createPersona(job, VILLAGER, home.faction(), DimensionKeys.location(h.getLevel(), pos),
                    h.getLevel().getGameTime()).orElseThrow();
            if (!sim().assignProfession(p, Key.lwe(job))) throw new AssertionError("profissão recusada: " + job);
            sim().moveIn(home, p);
            people.add(p);
            return (CivilianBody) bodies().embody(h.getLevel(), p).orElseThrow();
        }

        Zombie zombie(BlockPos at) {
            Zombie z = h.spawn(EntityType.ZOMBIE, at);
            z.setNoAi(true);
            extra.add(z);
            return z;
        }

        void cleanup() {
            for (Persona p : people) {
                bodies().body(p.id()).ifPresent(net.minecraft.world.entity.Entity::discard);
                sim().killPersona(p, 0);
                sim().personas().remove(p.id());
            }
            extra.forEach(net.minecraft.world.entity.Entity::discard);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void guardsWearTheirKitAndTheChampionHasItsOwnBody(GameTestHelper h) {
        Scene sc = Scene.of(h);
        CivilianBody guard = sc.body("guard", new BlockPos(2, 2, 2));
        CivilianBody champ = sc.body("champion", new BlockPos(5, 2, 2));
        h.assertTrue(champ.getType() == LweEntities.VILLAGER_CHAMPION.get(), "o Campeão ganhou o corpo de Villager comum");
        h.assertTrue(guard.getType() == LweEntities.VILLAGER.get(), "o guarda não tem o corpo de Villager");
        h.startSequence()
                .thenWaitUntil(() -> {
                    h.assertTrue(guard.getMainHandItem().is(Items.IRON_SWORD), "guarda sem espada");
                    h.assertTrue(guard.getOffhandItem().is(Items.SHIELD), "guarda sem escudo");
                    h.assertTrue(guard.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET), "guarda sem capacete");
                    h.assertTrue(guard.getItemBySlot(EquipmentSlot.CHEST).is(Items.CHAINMAIL_CHESTPLATE), "guarda sem cota de malha");
                    h.assertTrue(guard.getArmorValue() >= 7, "a armadura do guarda não protege: " + guard.getArmorValue());
                    h.assertTrue(champ.getMainHandItem().is(Items.IRON_AXE), "Campeão sem machado");
                    h.assertTrue(champ.getMaxHealth() >= 50, "Campeão fraco: " + champ.getMaxHealth());
                    h.assertTrue(champ.getMaxHealth() > 1.5f * guard.getMaxHealth(), "o Campeão devia aguentar bem mais que o guarda");
                })
                // Deixou de ser guarda: devolve tudo o que o mod deu.
                .thenExecute(() -> sim().assignProfession(sc.people().get(0), Key.lwe("gatherer")))
                .thenWaitUntil(() -> h.assertTrue(guard.getMainHandItem().isEmpty() && guard.getOffhandItem().isEmpty()
                        && guard.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && guard.getItemBySlot(EquipmentSlot.CHEST).isEmpty(),
                        "quem deixou de ser guarda continuou armado"))
                .thenExecute(sc::cleanup)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void aVillagerUnderAttackCallsTheClosestGuards(GameTestHelper h) {
        Scene sc = Scene.of(h);
        CivilianBody farmer = sc.body("gatherer", new BlockPos(2, 2, 2));
        // Os guardas estão fora do alcance dos sensores (16 blocos): só o pedido de socorro os traz.
        CivilianBody near = sc.body("guard", new BlockPos(22, 2, 2));
        CivilianBody mid = sc.body("guard", new BlockPos(2, 2, 24));
        CivilianBody far = sc.body("guard", new BlockPos(30, 2, 24));
        Zombie z = sc.zombie(new BlockPos(3, 2, 2));
        farmer.hurt(h.getLevel().damageSources().mobAttack(z), 1f);
        h.succeedWhen(() -> {
            h.assertTrue(near.getTarget() == z, "o guarda mais perto não veio");
            h.assertTrue(mid.getTarget() == z, "o segundo guarda mais perto não veio");
            h.assertTrue(far.getTarget() != z || far.distanceToSqr(z) < 16 * 16, "o terceiro guarda devia continuar a ronda");
            sc.cleanup();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void theGuardRaisesTheShieldBetweenBlows(GameTestHelper h) {
        Scene sc = Scene.of(h);
        CivilianBody guard = sc.body("guard", new BlockPos(2, 2, 2));
        Zombie z = sc.zombie(new BlockPos(3, 2, 2));
        z.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(500);
        z.setHealth(500);
        h.runAfterDelay(45, () -> guard.engage(z)); // depois de receber o equipamento
        h.succeedWhen(() -> {
            h.assertTrue(z.getHealth() < 500, "o guarda não bateu");
            h.assertTrue(guard.isUsingItem() && guard.getUseItem().is(Items.SHIELD), "o guarda não levantou o escudo");
            sc.cleanup();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void aBadlyHurtGuardFallsBack(GameTestHelper h) {
        Scene sc = Scene.of(h);
        CivilianBody guard = sc.body("guard", new BlockPos(2, 2, 2));
        Zombie z = sc.zombie(new BlockPos(3, 2, 2));
        h.runAfterDelay(45, () -> {
            guard.engage(z);
            guard.setHealth(guard.getMaxHealth() * 0.15f);
        });
        h.runAfterDelay(50, () -> h.succeedWhen(() -> {
            h.assertTrue(guard.retreating(), "o guarda ferido não recuou");
            h.assertTrue(guard.getTarget() == null, "o guarda ferido continua na luta");
            sc.cleanup();
        }));
    }
}
