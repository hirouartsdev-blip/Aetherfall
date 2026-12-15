package dev.aetherfall.lwe.beast;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.ship.aero.AeroShip;
import dev.aetherfall.lwe.ship.aero.AeroShips;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;

/**
 * Dragão de verdade (Ice and Fire) contra nave de verdade (Create Aeronautics + Sable):
 * {@code ./gradlew :lwe-neoforge:runGameTestServerDragonShip -PlweModsDir=<pasta com os jars do Ice and Fire>}.
 */
@GameTestHolder("livingworld_dragonship")
@PrefixGameTestTemplate(false)
public final class DragonShipGameTests {
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aDragonDivesAtAShipAndItsBreathBurnsTheHull(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos at = h.absolutePos(new BlockPos(0, 40, 0));
        ChunkPos c0 = new ChunkPos(at);
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) level.setChunkForced(c0.x + dx, c0.z + dz, true);
        AeroShip ship;
        try {
            ship = AeroShips.spawn(level, "airship", at, Rotation.NONE);
        } catch (Exception e) {
            throw new AssertionError("a nave não montou: " + e.getMessage());
        }
        var sim = LweServer.get().flatMap(LweServer::sim).orElseThrow();
        var bodies = LweServer.get().flatMap(LweServer::embodiment).orElseThrow();
        var type = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath("iceandfire", "fire_dragon"));
        Mob[] dragon = new Mob[1];
        CivilianBody[] crew = new CivilianBody[1];
        dev.aetherfall.lwe.sim.persona.Persona[] persona = new dev.aetherfall.lwe.sim.persona.Persona[1];
        h.succeedWhen(() -> {
            var body = AeroShips.body(level, ship);
            h.assertTrue(body.isPresent(), "a nave ainda não virou corpo do Sable");
            var helmAt = AeroShips.worldPos(level, ship, ship.helm);
            h.assertTrue(helmAt.isPresent(), "a nave ainda não tem posição no mundo");
            Vec3 helm = helmAt.get();
            if (persona[0] == null) {
                persona[0] = sim.createPersona("Marujo", Key.lwe("villager"), Optional.of(Key.lwe("merchant_guild")),
                        DimensionKeys.location(level, helm), level.getGameTime()).orElse(null);
                h.assertTrue(persona[0] != null, "sem persona");
                ship.crew.add(persona[0].id());
                bodies.pin(persona[0].id());
            }
            if (crew[0] == null) {
                var b = bodies.body(persona[0].id())
                        .or(() -> bodies.embodyAt(level, persona[0], AeroShips.worldPos(level, ship, ship.post).orElse(helm)));
                h.assertTrue(b.isPresent(), "o marujo ainda não tem corpo (perto de " + BlockPos.containing(helm).toShortString() + ")");
                crew[0] = (CivilianBody) b.get();
            }
            if (dragon[0] == null) {
                dragon[0] = (Mob) type.create(level);
                dragon[0].moveTo(helm.x + 24, helm.y + 6, helm.z);
                dragon[0].setNoAi(true);
                level.addFreshEntity(dragon[0]);
            }
            // O dragão escolhe a nave: mira no tripulante e vira inimigo (a nave dá o alarme sozinha).
            DragonShips.reset();
            DragonShips.attack(level, dragon[0], ship, crew[0], level.getGameTime());
            h.assertTrue(dragon[0].getTarget() == crew[0], "o dragão não mirou o tripulante");
            h.assertTrue(Beasts.hostile(dragon[0]) && crew[0].isThreat(dragon[0]), "dragão atacando a nave não é inimigo da tripulação");
            // O sopro (da boca do dragão até atrás do timão) atravessa a nave e quebra o casco.
            Vec3 through = helm.add(helm.subtract(dragon[0].getEyePosition()).normalize().scale(6));
            boolean hit = DragonShips.breath(level, dragon[0], through);
            h.assertTrue(hit, "o sopro não acertou a nave");
            LivingWorld.LOG.info("Living World (teste): dragão de fogo queimou a nave {} (alvo {})", ship.id, crew[0].getName().getString());
            dragon[0].discard();
            crew[0].persona().ifPresent(x -> bodies.unpin(x.id()));
            crew[0].discard();
            for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) level.setChunkForced(c0.x + dx, c0.z + dz, false);
        });
    }
}
