package dev.aetherfall.lwe.gametest;

import com.mojang.serialization.JsonOps;
import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.embodiment.EmbodimentManager;
import dev.aetherfall.lwe.entity.PersonaBody;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.memory.Deed;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.world.WorldData;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import dev.aetherfall.lwe.world.LweSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Testes dentro de um servidor Minecraft real ({@code ./gradlew runGameTestServer}).
 * Cobrem o que os testes puros de lwe-sim não conseguem: entidades, chunks e o save em NBT.
 */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LweGameTests {
    private static final Key GOBLIN = Key.lwe("goblin");
    private static final Key CLAN = Key.lwe("mossfang_clan");

    private LweGameTests() {}

    private static WorldSim sim(GameTestHelper h) {
        return LweServer.get().flatMap(LweServer::sim).orElseThrow(() -> new IllegalStateException("simulação não iniciou"));
    }

    private static EmbodimentManager bodies() {
        return LweServer.get().flatMap(LweServer::embodiment).orElseThrow();
    }

    private static Persona persona(GameTestHelper h, String name, BlockPos relative) {
        Vec3 at = Vec3.atBottomCenterOf(h.absolutePos(relative));
        return sim(h).createPersona(name, GOBLIN, Optional.of(CLAN), DimensionKeys.location(h.getLevel(), at),
                h.getLevel().getGameTime()).orElseThrow();
    }

    private static void cleanup(GameTestHelper h, Persona... personas) {
        for (Persona p : personas) {
            bodies().body(p.id()).ifPresent(Entity::discard);
            sim(h).killPersona(p, h.getLevel().getGameTime());
            sim(h).personas().remove(p.id());
        }
    }

    /** E3: descarregar o corpo devolve posição e vida à Persona; ao voltar, nada se perdeu. */
    @GameTest(template = "empty")
    public static void bodyUnloadAndReloadKeepsState(GameTestHelper h) {
        Persona p = persona(h, "Nub", new BlockPos(2, 1, 2));
        PersonaBody first = bodies().embody(h.getLevel(), p).orElseThrow(() -> new AssertionError("não materializou"));
        h.assertTrue(first.personaId().orElseThrow().equals(p.id()), "corpo ligado à Persona errada");
        Vec3 moved = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(6, 2, 5))); // em cima do piso (y=1 é o piso de pedra)
        first.teleportTo(moved.x, moved.y, moved.z);
        first.setHealth(7f);
        h.assertTrue(bodies().embody(h.getLevel(), p).isEmpty(), "criou um segundo corpo para a mesma Persona");

        first.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK); // o mesmo caminho de um chunk descarregando
        h.assertTrue(bodies().body(p.id()).isEmpty(), "o corpo continuou registrado");
        h.assertTrue(p.alive(), "a Persona morreu ao descarregar");
        h.assertTrue(p.location().distanceSqr(DimensionKeys.location(h.getLevel(), moved)) < 0.01, "posição não voltou para a Persona");
        h.assertTrue(Math.abs(p.health() - 7f / first.getMaxHealth()) < 1e-4, "vida não voltou para a Persona: " + p.health());

        PersonaBody second = bodies().embody(h.getLevel(), p).orElseThrow(() -> new AssertionError("não rematerializou"));
        h.assertTrue(second != first, "reaproveitou a entidade antiga");
        h.assertTrue(second.position().distanceToSqr(moved) < 0.01, "voltou no lugar errado: " + second.position() + " em vez de " + moved + " bloco " + h.getLevel().getBlockState(BlockPos.containing(moved)) + " altura " + second.getBbHeight());
        h.assertTrue(Math.abs(second.getHealth() - 7f) < 1e-3, "voltou com vida errada: " + second.getHealth());
        h.assertTrue(!second.shouldBeSaved(), "o corpo não deve ser gravado no chunk");
        cleanup(h, p);
        h.succeed();
    }

    /** E3/E4: matar o corpo mata a Persona, e quem viu guarda a lembrança de quem matou. */
    @GameTest(template = "empty")
    public static void killingABodyIsWitnessed(GameTestHelper h) {
        Persona victim = persona(h, "Vítima", new BlockPos(2, 1, 2));
        Persona witness = persona(h, "Testemunha", new BlockPos(5, 1, 5));
        Persona farAway = persona(h, "Distante", new BlockPos(2, 1, 2));
        sim(h).movePersona(farAway, DimensionKeys.location(h.getLevel(), Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 1, 2))).add(5000, 0, 0)));
        PersonaBody body = bodies().embody(h.getLevel(), victim).orElseThrow();
        bodies().embody(h.getLevel(), witness).orElseThrow();
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        body.hurt(h.getLevel().damageSources().playerAttack(player), 1000f);

        h.assertTrue(!victim.alive(), "a Persona continuou viva");
        Subject killer = Subject.player(player.getUUID());
        boolean remembers = witness.mind().memory().about(killer).stream().anyMatch(e -> e.deed() == Deed.KILLED_KIN && e.firsthand());
        h.assertTrue(remembers, "a testemunha não lembra de quem matou");
        h.assertTrue(witness.mind().opinionOf(killer, witness.personality(), h.getLevel().getGameTime()).resentment() > 0,
                "a testemunha não ficou ressentida");
        h.assertTrue(farAway.mind().memory().about(killer).isEmpty(), "quem estava longe ficou sabendo na hora");
        cleanup(h, witness, farAway);
        h.succeed();
    }

    /** Regra 16: nunca carregar chunks. Uma Persona num chunk não carregado não ganha corpo. */
    @GameTest(template = "empty")
    public static void neverForceLoadsChunks(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos far = h.absolutePos(new BlockPos(0, 1, 0)).offset(200_000, 0, 200_000);
        ChunkPos chunk = new ChunkPos(far);
        h.assertTrue(!level.hasChunk(chunk.x, chunk.z), "o chunk de teste já estava carregado");
        Persona p = sim(h).createPersona("Longe", GOBLIN, Optional.of(CLAN), DimensionKeys.location(level, Vec3.atBottomCenterOf(far)),
                level.getGameTime()).orElseThrow();
        h.assertTrue(bodies().embody(level, p).isEmpty(), "materializou num chunk não carregado");
        h.assertTrue(!level.hasChunk(chunk.x, chunk.z), "o chunk foi carregado");
        cleanup(h, p);
        h.succeed();
    }

    /** E1: o mundo da simulação passa pelo NBT do Minecraft e volta idêntico. */
    @GameTest(template = "empty")
    public static void worldDataSurvivesNbt(GameTestHelper h) {
        WorldSim sim = sim(h);
        List<Persona> made = new ArrayList<>();
        for (int i = 0; i < 5; i++) made.add(persona(h, "P" + i, new BlockPos(1 + i, 1, 1)));
        Tag nbt = WorldData.CODEC.encodeStart(NbtOps.INSTANCE, sim.data()).getOrThrow();
        WorldData back = WorldData.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow();
        var a = WorldData.CODEC.encodeStart(JsonOps.INSTANCE, sim.data()).getOrThrow();
        var b = WorldData.CODEC.encodeStart(JsonOps.INSTANCE, back).getOrThrow();
        h.assertTrue(a.equals(b), "o NBT alterou os dados: " + firstDiff("", a, b));
        cleanup(h, made.toArray(Persona[]::new));
        h.succeed();
    }

    /** Primeiro lugar onde dois JSON diferem (para o teste dizer o que o save não guardou igual). */
    static String firstDiff(String path, com.google.gson.JsonElement a, com.google.gson.JsonElement b) {
        if (a.equals(b)) return "";
        if (a.isJsonObject() && b.isJsonObject()) {
            var oa = a.getAsJsonObject();
            var ob = b.getAsJsonObject();
            for (String k : oa.keySet()) {
                if (!ob.has(k)) return path + "/" + k + " sumiu";
                String d = firstDiff(path + "/" + k, oa.get(k), ob.get(k));
                if (!d.isEmpty()) return d;
            }
            for (String k : ob.keySet()) if (!oa.has(k)) return path + "/" + k + " apareceu";
        }
        if (a.isJsonArray() && b.isJsonArray()) {
            var la = a.getAsJsonArray();
            var lb = b.getAsJsonArray();
            if (la.size() != lb.size()) return path + " tamanho " + la.size() + " → " + lb.size();
            for (int i = 0; i < la.size(); i++) {
                String d = firstDiff(path + "[" + i + "]", la.get(i), lb.get(i));
                if (!d.isEmpty()) return d;
            }
        }
        String sa = a.toString(), sb = b.toString();
        return path + ": " + sa.substring(0, Math.min(160, sa.length())) + " → " + sb.substring(0, Math.min(160, sb.length()));
    }

    /** Regra 22: um save ilegível desliga a simulação e é regravado exatamente como estava. */
    @GameTest(template = "empty")
    public static void unreadableSaveIsPreserved(GameTestHelper h) {
        CompoundTag data = new CompoundTag();
        CompoundTag world = new CompoundTag();
        world.putInt("schema", 999);
        world.put("data", new CompoundTag());
        data.put("world", world);
        data.put("extra", StringTag.valueOf("não mexa"));
        LweSavedData saved = LweSavedData.load(data, 1L);
        h.assertTrue(saved.data().isEmpty(), "aceitou um save de versão futura");
        h.assertTrue(saved.loadError().isPresent(), "não explicou o erro");
        CompoundTag written = saved.save(new CompoundTag(), h.getLevel().registryAccess());
        h.assertTrue(written.equals(data), "o conteúdo original não foi preservado");
        h.succeed();
    }
}
