package dev.aetherfall.packfixes.smoke;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import createstructuresarise.config.CreateStructuresAriseServerConfig;
import createstructuresarise.config.DynamicRandomSpreadStructurePlacement;
import dev.aetherfall.packfixes.csa.CsaConfigEpoch;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.zip.ZipFile;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.ModConfigSpec;
import software.bernie.geckolib.loading.json.typeadapter.BakedAnimationsAdapter;
import software.bernie.geckolib.loading.object.BakedAnimations;

/** Executes after real NeoForge/mixin/registry loading, before any server world. */
@Mod("aetherfall_pack_fixes_smoke")
public final class SmokeValidation {
    public SmokeValidation(IEventBus bus) { bus.addListener(this::complete); }

    private void complete(FMLLoadCompleteEvent event) {
        event.enqueueWork(() -> {
            Map<String, Object> result = new LinkedHashMap<>();
            Throwable failure = null;
            try {
                if (Boolean.getBoolean("packfixes.expectMismatch")) {
                    if (CsaConfigEpoch.current() != null) throw new AssertionError("Unknown bytecode enabled part of the cache group");
                    result.put("unknown_bytecode_native_fallback", "PASS");
                } else result.put("actual_placement_cases", placements());
                result.put("restored_animation_count", animations());
                result.put("map_icons_validated", maps());
                recipe();
                result.put("recipe_decode", "PASS");
                result.put("status", "PASS");
                result.put("production_worlds_opened", false);
            } catch (Throwable error) {
                result.put("status", "FAIL");
                result.put("error", error.toString());
                failure = error;
            } finally {
                try {
                    Files.writeString(FMLPaths.GAMEDIR.get().resolve("validation-result.json"), new GsonBuilder().setPrettyPrinting().create().toJson(result));
                } catch (Exception error) { error.printStackTrace(); System.exit(2); }
            }
            if (failure != null) { failure.printStackTrace(); System.exit(2); }
            System.out.println("PACK_FIXES_SMOKE PASS " + result);
            // This source set is never shipped: finish before starting a server/world.
            System.exit(0);
        });
    }

    @SuppressWarnings("unchecked")
    private static int placements() {
        if (CsaConfigEpoch.current() == null) throw new AssertionError("CSA mixin group was not activated");
        if (!CreateStructuresAriseServerConfig.SPEC.isLoaded()) throw new AssertionError("Native CSA config not loaded");
        ModConfigSpec.DoubleValue multiplier = (ModConfigSpec.DoubleValue) CreateStructuresAriseServerConfig.SPEC.getValues().get(List.of("global", "spawn_multiplier"));
        ResourceLocation id = CreateStructuresAriseServerConfig.defaults().keySet().iterator().next();
        double saved = multiplier.get();
        int checked = 0;
        try {
            for (RandomSpreadType type : RandomSpreadType.values()) {
                DynamicRandomSpreadStructurePlacement placement = new DynamicRandomSpreadStructurePlacement(id, 32, 8, type, 10387312);
                for (double factor : new double[]{saved, 0.25, 2.0, saved}) {
                    Object previous = CsaConfigEpoch.current();
                    multiplier.set(factor);
                    if (previous == CsaConfigEpoch.current()) throw new AssertionError("ConfigValue.set did not invalidate");
                    Random input = new Random(0xA37E2FA11L);
                    List<ChunkPos> nativePositions = new ArrayList<>();
                    boolean mutation = CsaConfigEpoch.beginMutation(CreateStructuresAriseServerConfig.SPEC);
                    int nativeSpacing;
                    int nativeSeparation;
                    try {
                        nativeSpacing = placement.spacing();
                        nativeSeparation = placement.separation();
                        for (int i = 0; i < 512; i++) nativePositions.add(placement.getPotentialStructureChunk(input.nextLong(), input.nextInt(20001) - 10000, input.nextInt(20001) - 10000));
                    } finally { CsaConfigEpoch.endMutation(mutation); }
                    if (placement.spacing() != nativeSpacing || placement.separation() != nativeSeparation) throw new AssertionError("Native spacing/separation changed");
                    input = new Random(0xA37E2FA11L);
                    for (int i = 0; i < 512; i++) {
                        ChunkPos cached = placement.getPotentialStructureChunk(input.nextLong(), input.nextInt(20001) - 10000, input.nextInt(20001) - 10000);
                        if (!cached.equals(nativePositions.get(i))) throw new AssertionError("Native position/RNG changed");
                        checked++;
                    }
                    previous = CsaConfigEpoch.current();
                    CreateStructuresAriseServerConfig.SPEC.afterReload();
                    if (previous == CsaConfigEpoch.current()) throw new AssertionError("Config reload did not invalidate");
                    if (placement.spacing() != nativeSpacing || placement.separation() != nativeSeparation) throw new AssertionError("Reload changed placement");
                }
            }
        } finally { multiplier.set(saved); }
        return checked;
    }

    private static int animations() throws Exception {
        Gson gson = new GsonBuilder().registerTypeAdapter(BakedAnimations.class, new BakedAnimationsAdapter()).create();
        Path resources = Path.of(System.getProperty("packfixes.resources"));
        Path originalJar = Path.of(System.getProperty("packfixes.drakvyrn"));
        int restored = 0;
        try (var z = new ZipFile(originalJar.toFile())) {
            for (String file : new String[]{"darkyrn2", "drakvyrn2", "drakvyrnreborn"}) {
                String resource = "assets/choups_drakvyrn_mod/animations/" + file + ".animation.json";
                var oldRoot = JsonParser.parseString(new String(z.getInputStream(z.getEntry(resource)).readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("animations");
                var newRoot = JsonParser.parseString(Files.readString(resources.resolve(resource))).getAsJsonObject().getAsJsonObject("animations");
                BakedAnimations oldBaked = gson.fromJson(oldRoot, BakedAnimations.class);
                BakedAnimations newBaked = gson.fromJson(newRoot, BakedAnimations.class);
                if (!newBaked.animations().keySet().equals(newRoot.keySet())) throw new AssertionError("Animation bake failed: " + file);
                restored += newBaked.animations().size() - oldBaked.animations().size();
            }
        }
        if (restored <= 0) throw new AssertionError("Original animation defect was not reproduced");
        return restored;
    }

    private static int maps() throws Exception {
        Path resources = Path.of(System.getProperty("packfixes.resources"));
        JsonElement root = JsonParser.parseString(Files.readString(resources.resolve("data/integrated_api/integrated_structure_map_trades/idas_maps.json")));
        int count = validateIcons(root);
        if (count != 14) throw new AssertionError("Map trade count changed");
        return count;
    }

    private static int validateIcons(JsonElement json) {
        int count = 0;
        if (json.isJsonObject()) {
            for (var entry : json.getAsJsonObject().entrySet()) {
                if (entry.getKey().equals("mapIcon")) {
                    ResourceLocation icon = ResourceLocation.withDefaultNamespace(entry.getValue().getAsString());
                    if (!BuiltInRegistries.MAP_DECORATION_TYPE.containsKey(icon)) throw new AssertionError("Unknown map icon: " + icon);
                    count++;
                } else count += validateIcons(entry.getValue());
            }
        } else if (json.isJsonArray()) for (var child : json.getAsJsonArray()) count += validateIcons(child);
        return count;
    }

    private static void recipe() throws Exception {
        Path resources = Path.of(System.getProperty("packfixes.resources"));
        var access = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var ops = RegistryOps.create(JsonOps.INSTANCE, access);
        JsonElement json = JsonParser.parseString(Files.readString(resources.resolve("data/vital_delight/recipe/thorn_heart_tea_recipe.json")));
        Recipe<?> recipe = Recipe.CODEC.parse(ops, json).getOrThrow();
        var result = BuiltInRegistries.ITEM.getKey(recipe.getResultItem(access).getItem());
        if (!result.toString().equals("vital_herbs:thorn_heart_tea")) throw new AssertionError("Recipe result changed");
        JsonElement bad = json.deepCopy();
        bad.getAsJsonObject().getAsJsonArray("ingredients").get(1).getAsJsonObject().addProperty("item", "minecraft:razor_leaf");
        if (Recipe.CODEC.parse(ops, bad).isSuccess()) throw new AssertionError("Original invalid ingredient unexpectedly decoded");
    }
}
