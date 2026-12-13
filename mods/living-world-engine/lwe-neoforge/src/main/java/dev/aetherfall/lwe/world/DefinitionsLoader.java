package dev.aetherfall.lwe.world;

import dev.aetherfall.lwe.sim.build.BuildingDef;
import dev.aetherfall.lwe.sim.economy.AnimalDef;
import dev.aetherfall.lwe.sim.economy.CropDef;
import dev.aetherfall.lwe.sim.economy.GatherDef;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Lê espécies, facções, civilizações e profissões dos datapacks:
 * {@code data/<namespace>/livingworld/species|factions|civilizations|professions/<nome>.json},
 * e também lavouras e animais de criação ({@code crops/} e {@code animals/}).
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
        List<CropDef> crops = new ArrayList<>();
        List<AnimalDef> animals = new ArrayList<>();
        List<GatherDef> gatherables = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        parseFood(files, crops, animals, gatherables, problems);
        List<BuildingDef> buildings = new ArrayList<>();
        files.entrySet().stream().sorted(Map.Entry.comparingByKey()).filter(e -> e.getKey().getPath().startsWith("buildings/")).forEach(e -> {
            JsonElement json = withId(e.getValue(), e.getKey());
            DataResult<BuildingDef> r = BuildingDef.CODEC.parse(JsonOps.INSTANCE, json);
            r.error().ifPresent(err -> problems.add(e.getKey() + ": " + err.message()));
            r.result().ifPresent(buildings::add);
        });
        List<dev.aetherfall.lwe.sim.settlement.FoundingDef> founding = new ArrayList<>();
        files.entrySet().stream().sorted(Map.Entry.comparingByKey()).filter(e -> e.getKey().getPath().startsWith("founding/")).forEach(e -> {
            JsonElement json = withId(e.getValue(), e.getKey());
            var r = dev.aetherfall.lwe.sim.settlement.FoundingDef.CODEC.parse(JsonOps.INSTANCE, json);
            r.error().ifPresent(err -> problems.add(e.getKey() + ": " + err.message()));
            r.result().ifPresent(founding::add);
        });
        List<dev.aetherfall.lwe.sim.economy.TradeDef> trade = new ArrayList<>();
        files.entrySet().stream().sorted(Map.Entry.comparingByKey()).filter(e -> e.getKey().getPath().startsWith("trade/")).forEach(e -> {
            JsonElement json = withId(e.getValue(), e.getKey());
            var r = dev.aetherfall.lwe.sim.economy.TradeDef.CODEC.parse(JsonOps.INSTANCE, json);
            r.error().ifPresent(err -> problems.add(e.getKey() + ": " + err.message()));
            r.result().ifPresent(trade::add);
        });
        for (String p : problems) LivingWorld.LOG.warn("Definições: {}", p);
        LweServer.setTradeDefinitions(trade);
        LweServer.setFoundingDefinitions(founding);
        LweServer.setFoodDefinitions(crops, animals, gatherables);
        LweServer.setBuildingDefinitions(buildings);
    }

    private static JsonElement withId(JsonElement json, ResourceLocation file) {
        if (!json.isJsonObject() || json.getAsJsonObject().has("id")) return json;
        String path = file.getPath();
        JsonElement copy = json.deepCopy();
        copy.getAsJsonObject().addProperty("id", file.getNamespace() + ":" + path.substring(path.indexOf('/') + 1));
        return copy;
    }

    /** Lavouras e animais: só os campos do arquivo; o que falta no jogo é filtrado depois, em FoodBooks. */
    public static void parseFood(Map<ResourceLocation, JsonElement> files, List<CropDef> crops, List<AnimalDef> animals,
                                 List<GatherDef> gatherables, List<String> problems) {
        files.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> {
            String path = e.getKey().getPath();
            Codec<?> codec = path.startsWith("crops/") ? CropDef.CODEC : path.startsWith("animals/") ? AnimalDef.CODEC
                    : path.startsWith("gatherables/") ? GatherDef.CODEC : null;
            if (codec == null) return;
            JsonElement json = e.getValue();
            if (json.isJsonObject() && !json.getAsJsonObject().has("id")) {
                json = json.deepCopy();
                json.getAsJsonObject().addProperty("id", e.getKey().getNamespace() + ":" + path.substring(path.indexOf('/') + 1));
            }
            DataResult<?> r = codec.parse(JsonOps.INSTANCE, json);
            r.error().ifPresent(err -> problems.add(e.getKey() + ": " + err.message()));
            r.result().ifPresent(v -> {
                if (v instanceof CropDef c) crops.add(c);
                else if (v instanceof GatherDef g) gatherables.add(g);
                else animals.add((AnimalDef) v);
            });
        });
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
                case "crops", "animals", "gatherables", "buildings", "founding", "trade" -> { } // lidos à parte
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
