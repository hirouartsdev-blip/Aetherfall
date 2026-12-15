package dev.arcanum.irons.nativetuning;

import dev.arcanum.irons.tuning.TuningCastSnapshot;
import dev.arcanum.irons.tuning.TuningCatalog;
import dev.arcanum.irons.tuning.TuningService;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Recasts retain their original parameters while every channel installment uses Iron's own debit. */
@EventBusSubscriber(modid = "arcanum")
public final class NativeTuningCasts {
    private static final Map<UUID, Map<ResourceLocation, TuningCastSnapshot>> RECASTS = new HashMap<>();
    private static final Set<UUID> COMMITTING = new HashSet<>(), REJECTED = new HashSet<>();

    public static boolean handles(AbstractSpell spell, CastSource source) {
        var id = spell.getSpellResource();
        return source == CastSource.SPELLBOOK && TuningCatalog.isSupported(id)
                && !id.equals(TuningCatalog.NATIVE_FIREBALL_ID) && !id.equals(TuningCatalog.NATIVE_PORTAL_ID)
                && !id.equals(TuningCatalog.FIREBALL_ID);
    }
    public static TuningCastSnapshot prepared(ServerPlayer player, AbstractSpell spell) {
        var snapshot = TuningService.currentCast(player);
        return snapshot != null && snapshot.spellId().equals(spell.getSpellResource()) ? snapshot : null;
    }
    public static TuningCastSnapshot recast(ServerPlayer player, ResourceLocation spell) {
        var persisted = NativeRecastTuningData.snapshot(player, spell);
        return persisted != null ? persisted : RECASTS.getOrDefault(player.getUUID(), Map.of()).get(spell);
    }
    public static TuningCastSnapshot prepare(ServerPlayer player, AbstractSpell spell, int level) {
        REJECTED.remove(player.getUUID());
        boolean recast = MagicData.getPlayerMagicData(player).getPlayerRecasts().hasRecastForSpell(spell.getSpellId());
        var frozen = recast ? recast(player, spell.getSpellResource()) : null;
        return TuningService.prepareCast(player, spell.getSpellResource(), level, spell.getManaCost(level),
                frozen == null ? (recast ? TuningCatalog.defaults(spell.getSpellResource()) : null) : frozen.parameters());
    }
    public static void retainRecast(ServerPlayer player, TuningCastSnapshot snapshot) {
        if (MagicData.getPlayerMagicData(player).getPlayerRecasts().hasRecastForSpell(snapshot.spellId().toString()))
            RECASTS.computeIfAbsent(player.getUUID(), ignored -> new HashMap<>()).putIfAbsent(snapshot.spellId(), snapshot);
    }
    public static void finishedRecast(ServerPlayer player, ResourceLocation id) {
        var casts = RECASTS.get(player.getUUID());
        if (casts != null) {
            casts.remove(id);
            if (casts.isEmpty()) RECASTS.remove(player.getUUID());
        }
    }
    public static boolean beginCommit(ServerPlayer player) { return COMMITTING.add(player.getUUID()); }
    public static void endCommit(ServerPlayer player) { COMMITTING.remove(player.getUUID()); }
    public static void reject(ServerPlayer player) { REJECTED.add(player.getUUID()); }
    public static boolean consumeRejection(ServerPlayer player) { return REJECTED.remove(player.getUUID()); }
    public static void finish(ServerPlayer player, TuningCastSnapshot snapshot) {
        if (snapshot != null) TuningService.clearCast(player, snapshot);
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID(); RECASTS.remove(id); COMMITTING.remove(id); REJECTED.remove(id);
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) { RECASTS.clear(); COMMITTING.clear(); REJECTED.clear(); }
    private NativeTuningCasts() { }
}
