package dev.aetherfall.world;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.*;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;

/** One biome authority over the unchanged JJThunder terrain/climate delegate. */
public final class UnifiedBiomeSource extends BiomeSource {
    public static final MapCodec<UnifiedBiomeSource> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
        BiomeSource.CODEC.fieldOf("base").forGetter(source -> source.base),
        Codec.unboundedMap(Codec.STRING, Biome.CODEC.listOf()).fieldOf("palettes").forGetter(source -> source.palettes)
    ).apply(instance, UnifiedBiomeSource::new));
    private static final SimplexNoise WARP = new SimplexNoise(RandomSource.create(0x414554484552L));
    private final BiomeSource base;
    private final Map<String, List<Holder<Biome>>> palettes;
    private static final class ClimateCell {
        Climate.Sampler sampler;
        int x, z;
        long value;
    }
    private final ThreadLocal<ClimateCell> climateCell = ThreadLocal.withInitial(ClimateCell::new);

    public UnifiedBiomeSource(BiomeSource base, Map<String, List<Holder<Biome>>> palettes) {
        this.base = Objects.requireNonNull(base);
        var copy = new LinkedHashMap<String, List<Holder<Biome>>>();
        palettes.forEach((key, value) -> copy.put(key, List.copyOf(value)));
        this.palettes = Collections.unmodifiableMap(copy);
    }

    @Override protected MapCodec<? extends BiomeSource> codec() { return CODEC; }
    @Override protected Stream<Holder<Biome>> collectPossibleBiomes() {
        return Stream.concat(base.possibleBiomes().stream(), palettes.values().stream().flatMap(Collection::stream)).distinct();
    }

    @Override public Holder<Biome> getNoiseBiome(int x, int y, int z, Climate.Sampler sampler) {
        Holder<Biome> original = base.getNoiseBiome(x, y, z, sampler);
        String id = original.unwrapKey().orElseThrow().location().getPath();
        // Rivers and volcanic relief must remain controlled by the 0.9 delegate.
        if (id.equals("river") || id.equals("frozen_river") || id.startsWith("molten_peaks")) return original;
        String group = groupOf(id);
        List<Holder<Biome>> options = palettes.get(group);
        if (options == null || options.isEmpty()) return original;
        double wx = WARP.getValue(x / 320.0, z / 320.0) * 56;
        double wz = WARP.getValue((x + 8192) / 320.0, (z - 4096) / 320.0) * 56;
        int cx = (int)Math.floor((x + wx) / 192.0);
        int cz = (int)Math.floor((z + wz) / 192.0);
        // All heights in this cell use the same palette climate. Re-evaluating
        // its full density graph for every quart block made tall chunks costly.
        var cell = climateCell.get();
        if (cell.sampler != sampler || cell.x != cx || cell.z != cz) {
            var climate = sampler.sample(cx * 192 + 96, 16, cz * 192 + 96);
            cell.value = ((long)cx * 0x9E3779B97F4A7C15L) ^ ((long)cz * 0xD1B54A32D192ED03L)
                ^ climate.temperature() ^ (climate.humidity() << 21);
            cell.x = cx;
            cell.z = cz;
            cell.sampler = sampler;
        }
        long hash = mix(cell.value ^ group.hashCode());
        // A small native share keeps vanilla resources and original 0.9 accents.
        int index = (int)Math.floorMod(hash, options.size() + 1L);
        return index == options.size() ? original : options.get(index);
    }

    private static long mix(long value) {
        value = (value ^ (value >>> 30)) * 0xBF58476D1CE4E5B9L;
        value = (value ^ (value >>> 27)) * 0x94D049BB133111EBL;
        return value ^ (value >>> 31);
    }

    static String groupOf(String id) {
        if (id.contains("underground") || id.contains("cave") || id.equals("deep_dark")) return "cave";
        if (id.contains("ocean")) return "ocean";
        if (id.contains("beach") || id.contains("shore")) return "coast";
        if (id.contains("mushroom")) return "fungal";
        if (id.contains("swamp") || id.contains("mangrove")) return "wetland";
        if (id.contains("badlands")) return "badlands";
        if (id.contains("desert")) return "desert";
        if (id.contains("jungle") || id.contains("bamboo")) return "tropical";
        if (id.contains("snow") || id.contains("frozen") || id.contains("ice")) return "cold";
        if (id.contains("peak") || id.contains("mountain") || id.contains("grove")) return "alpine";
        if (id.contains("taiga")) return "conifer";
        if (id.contains("savanna")) return "savanna";
        if (id.contains("forest")) return "forest";
        return "meadow";
    }
}
