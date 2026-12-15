package dev.arcanum.visualbridge.progression;

import com.hollingsworth.arsnouveau.api.registry.GlyphRegistry;
import com.hollingsworth.arsnouveau.api.spell.AbstractSpellPart;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import dev.arcanum.visualbridge.ArcanumVisualBridge;
import dev.arcanum.visualbridge.visual.GlyphSemantics;
import dev.arcanum.visualbridge.visual.GlyphSemantics.Element;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** Projects native PST school milestones into Ars' own permanent glyph discoveries. */
public final class GlyphProgression {
    private record SchoolDiscovery(Element school, int tier) { }
    private record Candidate(AbstractSpellPart part, int tier, Set<Element> schools, boolean enabled, boolean starter) { }
    private record Signature(List<ResourceLocation> learned, List<ResourceLocation> known,
                             int catalogHash, long reloadEpoch) { }
    private static final Map<ResourceLocation, SchoolDiscovery> SCHOOL_NODES = new HashMap<>();
    private static final Map<UUID, Signature> CHECKED = new ConcurrentHashMap<>();
    private static final AtomicLong RELOAD_EPOCH = new AtomicLong();
    private static final AtomicLong UNLOCKS = new AtomicLong();
    private static final ResourceLocation HURRICANE = ResourceLocation.fromNamespaceAndPath(
            ArcanumVisualBridge.MOD_ID, "glyph_hurricane");
    private static final Comparator<ResourceLocation> IDS = Comparator.comparing(ResourceLocation::toString);
    static {
        for (Element school : Element.values()) for (int tier = 1; tier <= 3; tier++)
            SCHOOL_NODES.put(ResourceLocation.fromNamespaceAndPath(ArcanumVisualBridge.MOD_ID,
                    "school_" + school.name().toLowerCase(Locale.ROOT) + "_discovery_" + tier), new SchoolDiscovery(school, tier));
    }

    @SubscribeEvent public static void tick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % 40 == 0) reconcile(player);
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CHECKED.remove(player.getUUID());
            reconcile(player);
        }
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        CHECKED.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent public static void stop(ServerStoppedEvent event) {
        CHECKED.clear();
        RELOAD_EPOCH.incrementAndGet();
    }

    @SubscribeEvent public static void reload(AddReloadListenerEvent event) {
        event.addListener(new SimplePreparableReloadListener<Object>() {
            @Override protected Object prepare(ResourceManager resources, ProfilerFiller profiler) { return Boolean.TRUE; }
            @Override protected void apply(Object prepared, ResourceManager resources, ProfilerFiller profiler) {
                // Reload executors only invalidate cache; player mutation waits for a server tick.
                RELOAD_EPOCH.incrementAndGet();
                CHECKED.clear();
            }
        });
    }

    /** Returns genuinely new discoveries; safe to repeat and useful to the isolated native smoke. */
    public static int reconcile(ServerPlayer player) {
        if (player == null || player.getServer() == null || !ModList.get().isLoaded("skilltree")) return 0;
        if (!ManaOrigins.get(player.getServer()).ensure(player.getUUID()).hasMana()) {
            CHECKED.remove(player.getUUID());
            return 0;
        }
        var cap = CapabilityRegistry.getPlayerDataCap(player);
        if (cap == null) return 0;
        List<ResourceLocation> learned = PstAccess.learnedSchools(player);
        List<Candidate> catalog = catalog();
        List<ResourceLocation> known = cap.getKnownGlyphs().stream().map(AbstractSpellPart::getRegistryName)
                .distinct().sorted(IDS).toList();
        int catalogHash = catalog.stream().map(candidate -> List.of(candidate.part().getRegistryName(),
                candidate.tier(), candidate.schools(), candidate.enabled(), candidate.starter())).toList().hashCode();
        long epoch = RELOAD_EPOCH.get();
        Signature signature = new Signature(learned, known, catalogHash, epoch);
        if (signature.equals(CHECKED.get(player.getUUID()))) return 0;
        Map<Element, Set<Integer>> discoveries = new EnumMap<>(Element.class);
        for (ResourceLocation id : learned) {
            SchoolDiscovery node = SCHOOL_NODES.get(id);
            if (node != null) discoveries.computeIfAbsent(node.school(), school -> new HashSet<>()).add(node.tier());
        }
        int added = 0;
        for (Candidate candidate : catalog) {
            int required = discoveryTier(candidate.tier());
            if (required == 0 || !candidate.enabled() || candidate.starter()
                    || cap.knowsGlyph(candidate.part())) continue;
            if (candidate.schools().stream().anyMatch(school -> discoveries.getOrDefault(school, Set.of()).contains(required))
                    && cap.unlockGlyph(candidate.part())) added++;
        }
        if (added > 0) {
            CapabilityRegistry.EventHandler.syncPlayerCap(player);
            var mana = CapabilityRegistry.getMana(player);
            if (mana != null) {
                int count = cap.getKnownGlyphs().size();
                // Mirror Glyph.use's native discovery bonus; never lower an existing Ars bonus.
                if (mana.getGlyphBonus() < count) mana.setGlyphBonus(count);
                mana.syncToClient(player);
            }
            UNLOCKS.addAndGet(added);
        }
        List<ResourceLocation> updated = cap.getKnownGlyphs().stream().map(AbstractSpellPart::getRegistryName)
                .distinct().sorted(IDS).toList();
        CHECKED.put(player.getUUID(), new Signature(learned, updated, catalogHash, epoch));
        return added;
    }

    private static List<Candidate> catalog() {
        Set<AbstractSpellPart> starters = Set.copyOf(GlyphRegistry.getDefaultStartingSpells());
        return GlyphRegistry.getSpellpartMap().entrySet().stream().sorted(Map.Entry.comparingByKey(IDS))
                .filter(entry -> !entry.getKey().equals(HURRICANE))
                .map(entry -> {
                    var metadata = GlyphSemantics.get(entry.getKey().toString());
                    if (metadata == null || entry.getValue() == null) return null;
                    Set<Element> schools = metadata.elements().isEmpty() ? Set.of(Element.ARCANE) : metadata.elements();
                    AbstractSpellPart part = entry.getValue();
                    var tier = part.getConfigTier();
                    return tier == null ? null : new Candidate(part, tier.value, schools, part.isEnabled(), starters.contains(part));
                }).filter(java.util.Objects::nonNull).toList();
    }

    /** Ars' real configured tiers, rather than an invented tier inferred from a glyph's name. */
    public static int discoveryTier(int tier) {
        return tier >= 1 && tier <= 3 ? tier : 0;
    }

    /** Optional PST classes are resolved only after the mod-presence guard succeeds. */
    private static final class PstAccess {
        static List<ResourceLocation> learnedSchools(ServerPlayer player) {
            return daripher.skilltree.capability.skill.PlayerSkillsProvider.get(player).getPlayerSkills().stream()
                    .map(daripher.skilltree.skill.PassiveSkill::getId).filter(SCHOOL_NODES::containsKey)
                    .distinct().sorted(IDS).toList();
        }
    }

    public static long unlockedCount() { return UNLOCKS.get(); }
    public static int cachedPlayers() { return CHECKED.size(); }
    private GlyphProgression() { }
}
