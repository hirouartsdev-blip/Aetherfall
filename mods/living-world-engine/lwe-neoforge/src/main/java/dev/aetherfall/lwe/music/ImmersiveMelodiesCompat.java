package dev.aetherfall.lwe.music;

import dev.aetherfall.lwe.LivingWorld;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Adaptador OPCIONAL do Immersive Melodies (pack: {@code immersive_melodies-neoforge-0.8.0+1.21.1.jar}). Tudo por
 * reflexão, com o que foi conferido no jar (javap):
 * <ul>
 *   <li>{@code immersive_melodies.item.InstrumentItem#play(ItemStack, ResourceLocation, Level, Entity)} — começa a
 *       música no item (grava MELODY, PLAYING e START_TIME = hora do jogo);</li>
 *   <li>{@code InstrumentItem.TRACKS} ({@code DataComponentType<List<Integer>>}) — faixas que esse instrumento toca;</li>
 *   <li>{@code immersive_melodies.resources.ServerMelodyManager#getDatapackMelodies()} e {@code #getMelody(ResourceLocation)}
 *       ({@code Melody#getTracks()}) — músicas que vêm no mod e quantas faixas cada uma tem;</li>
 *   <li>itens {@code immersive_melodies:lute}, {@code flute}, {@code tiny_drum} etc. (tag {@code immersive_melodies:instruments}).</li>
 * </ul>
 *
 * <p>Dois cuidados que o jar mostrou:
 * <ol>
 *   <li>{@code InstrumentItem#inventoryServerTick}: um mob que segura instrumento parado começa sozinho uma música
 *       ALEATÓRIA. Por isso só o músico escalado segura o instrumento, só durante o evento, e o instrumento já sai
 *       tocando a música que o servidor escolheu.</li>
 *   <li>{@code MobEntityMixin} (clique no mob): o mob larga o instrumento no chão. O instrumento é marcado como
 *       emprestado ({@link #BORROWED}) e {@link GroupMusic} apaga o item se ele cair no mundo: ninguém ganha
 *       instrumento de graça dos NPCs.</li>
 * </ol>
 * Sem o mod, {@link #present()} é falso e a música vira notas simples tocadas pelo servidor (uma fonte por evento).
 */
public final class ImmersiveMelodiesCompat {
    public static final String MOD = "immersive_melodies";
    /** Marca do instrumento emprestado pelo Living World (dentro de minecraft:custom_data). */
    public static final String BORROWED = "livingworld_borrowed";

    private static boolean tried, ok;
    @Nullable private static Class<?> instrumentClass;
    @Nullable private static Method play, datapackMelodies, getMelody, getTracks;
    @Nullable private static DataComponentType<Object> tracksType, playingType;

    private ImmersiveMelodiesCompat() {}

    /** O mod está no pack e a API conferida existe. */
    public static boolean present() {
        if (!tried) init();
        return ok;
    }

    @SuppressWarnings("unchecked")
    private static synchronized void init() {
        if (tried) return;
        tried = true;
        if (!ModList.get().isLoaded(MOD)) return;
        try {
            instrumentClass = Class.forName("immersive_melodies.item.InstrumentItem");
            play = instrumentClass.getMethod("play", ItemStack.class, ResourceLocation.class, Level.class, Entity.class);
            Field tracks = instrumentClass.getField("TRACKS"), playing = instrumentClass.getField("PLAYING");
            tracksType = (DataComponentType<Object>) tracks.get(null);
            playingType = (DataComponentType<Object>) playing.get(null);
            Class<?> mgr = Class.forName("immersive_melodies.resources.ServerMelodyManager");
            datapackMelodies = mgr.getMethod("getDatapackMelodies");
            getMelody = mgr.getMethod("getMelody", ResourceLocation.class);
            getTracks = Class.forName("immersive_melodies.resources.Melody").getMethod("getTracks");
            ok = true;
            LivingWorld.LOG.info("Living World: Immersive Melodies encontrado, NPCs tocam instrumentos de verdade");
        } catch (ReflectiveOperationException | RuntimeException e) {
            LivingWorld.LOG.warn("Living World: Immersive Melodies presente mas a API não é a esperada ({}); música simples", e.toString());
            ok = false;
        }
    }

    /** Nomes das músicas que vêm no mod (sem o "mod:"), para o {@code Band.melody} escolher. */
    public static List<String> melodies() {
        List<String> out = new ArrayList<>();
        if (!present()) return out;
        try {
            Object m = datapackMelodies.invoke(null);
            if (m instanceof Map<?, ?> map) for (Object k : map.keySet()) if (k instanceof ResourceLocation rl) out.add(shortName(rl));
        } catch (ReflectiveOperationException | RuntimeException e) {
            LivingWorld.LOG.debug("Living World: lista de músicas do Immersive Melodies falhou: {}", e.toString());
        }
        return out;
    }

    /** A chave completa da música pelo nome curto. */
    public static Optional<ResourceLocation> melodyId(String name) {
        if (!present() || name.isEmpty()) return Optional.empty();
        try {
            Object m = datapackMelodies.invoke(null);
            if (m instanceof Map<?, ?> map) for (Object k : map.keySet())
                if (k instanceof ResourceLocation rl && shortName(rl).equals(name)) return Optional.of(rl);
        } catch (ReflectiveOperationException | RuntimeException ignored) {}
        return Optional.empty();
    }

    /**
     * Nome curto da música. No jar 0.8.0 as chaves vêm como {@code immersive_melodies:melody/the_whistler.midi} (visto
     * no teste com o mod): tira a pasta e a extensão.
     */
    static String shortName(ResourceLocation rl) {
        String p = rl.getPath();
        int slash = p.lastIndexOf('/');
        if (slash >= 0) p = p.substring(slash + 1);
        int dot = p.lastIndexOf('.');
        return dot > 0 ? p.substring(0, dot) : p;
    }

    /** Quantas faixas a música tem (0 se não souber). */
    public static int trackCount(ResourceLocation melody) {
        if (!present()) return 0;
        try {
            Object m = getMelody.invoke(null, melody);
            return m == null ? 0 : ((List<?>) getTracks.invoke(m)).size();
        } catch (ReflectiveOperationException | RuntimeException e) {
            return 0;
        }
    }

    /** O instrumento pelo nome ({@code lute}, {@code tiny_drum}...), se o mod tiver. */
    public static Optional<Item> instrument(String name) {
        if (!present()) return Optional.empty();
        Item it = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(MOD, name));
        return it == null || it == net.minecraft.world.item.Items.AIR ? Optional.empty() : Optional.of(it);
    }

    /**
     * Um instrumento emprestado já tocando a música escolhida, a partir de agora, só com as faixas dadas. Vazio se algo
     * falhar (aí o evento segue com a pose e o som simples).
     */
    public static Optional<ItemStack> playing(String instrument, ResourceLocation melody, List<Integer> tracks, Level level, Entity who) {
        Optional<Item> item = instrument(instrument);
        if (item.isEmpty()) return Optional.empty();
        ItemStack s = new ItemStack(item.get());
        CompoundTag tag = new CompoundTag();
        tag.putBoolean(BORROWED, true);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        try {
            play.invoke(item.get(), s, melody, level, who);
            if (!tracks.isEmpty()) s.set(tracksType, new ArrayList<>(tracks));
            return Optional.of(s);
        } catch (ReflectiveOperationException | RuntimeException e) {
            LivingWorld.LOG.warn("Living World: não deu para tocar no Immersive Melodies: {}", e.toString());
            return Optional.empty();
        }
    }

    /** É um instrumento emprestado pelo Living World? */
    public static boolean borrowed(ItemStack s) {
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        return d != null && d.copyTag().getBoolean(BORROWED);
    }
}
