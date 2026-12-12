package dev.aetherfall.lwe.world;

import dev.aetherfall.lwe.sim.life.ProfessionDef;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.sim.civ.CivilizationDef;
import dev.aetherfall.lwe.sim.civ.Definitions;
import dev.aetherfall.lwe.sim.civ.FactionDef;
import dev.aetherfall.lwe.sim.civ.SpeciesDef;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.util.Map;
import java.util.function.Consumer;

/**
 * Lê espécies, facções e civilizações dos datapacks:
 * {@code data/<namespace>/livingworld/species|factions|civilizations/<nome>.json}.
 * O campo "id" é opcional: sem ele, o id vem do arquivo ({@code namespace:nome}).
 * Entradas inválidas são ignoradas com aviso no log; nunca derrubam o servidor.
 */
public final class DefinitionsLoader extends SimpleJsonResourceReloadListener {
    private static final Gson GSON = new GsonBuilder().create();

    public DefinitionsLoader() {
        super(GSON, LivingWorld.MOD_ID);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        Definitions defs = parse(files);
        for (String p : defs.problems()) LivingWorld.LOG.warn("Definições: {}", p);
        LivingWorld.LOG.info("Living World: {} espécies, {} facções, {} civilizações, {} profissões carregadas",
                defs.allSpecies().size(), defs.allFactions().size(), defs.allCivilizations().size(), defs.allProfessions().size());
        LweServer.setDefinitions(defs);
    }

    public static Definitions parse(Map<ResourceLocation, JsonElement> files) {
        Definitions.Builder b = Definitions.builder();
        files.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> {
            ResourceLocation file = e.getKey();
            String path = file.getPath();
            int slash = path.indexOf('/');
            if (slash < 0) {
                b.problem("Arquivo fora de uma pasta conhecida: " + file);
                return;
            }
            String type = path.substring(0, slash);
            String name = path.substring(slash + 1);
            JsonElement json = e.getValue();
            if (json.isJsonObject() && !json.getAsJsonObject().has("id")) {
                json = json.deepCopy();
                json.getAsJsonObject().addProperty("id", file.getNamespace() + ":" + name);
            }
            switch (type) {
                case "species" -> decode(SpeciesDef.CODEC, json, file, b, b::species);
                case "factions" -> decode(FactionDef.CODEC, json, file, b, b::faction);
                case "civilizations" -> decode(CivilizationDef.CODEC, json, file, b, b::civilization);
                case "professions" -> decode(ProfessionDef.CODEC, json, file, b, b::profession);
                default -> b.problem("Tipo desconhecido '" + type + "' em " + file);
            }
        });
        return b.build();
    }

    private static <T> void decode(Codec<T> codec, JsonElement json, ResourceLocation file, Definitions.Builder b, Consumer<T> sink) {
        DataResult<T> r = codec.parse(JsonOps.INSTANCE, json);
        r.error().ifPresent(err -> b.problem(file + ": " + err.message()));
        r.result().ifPresent(sink);
    }
}
