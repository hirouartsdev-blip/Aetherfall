package dev.arcanum.irons.manacolor.spell;

import dev.arcanum.irons.manacolor.ManaCastColor;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Player cast snapshots survive continuous-cast ticks; effect entities persist their own copy. */
public final class SpellCastColors {
    private record Cast(ResourceLocation spell, ManaCastColor color) { }
    private static final Map<UUID, Cast> SERVER = new ConcurrentHashMap<>();
    private static final Map<UUID, Cast> CLIENT = new ConcurrentHashMap<>();
    private static final Map<UUID, ManaCastColor> CLIENT_PROFILES = new ConcurrentHashMap<>();
    public static void started(ServerPlayer player, ResourceLocation spell, ManaCastColor color) { SERVER.put(player.getUUID(), new Cast(spell, color)); }
    public static Optional<ManaCastColor> forServerCast(ServerPlayer player, ResourceLocation spell) {
        if (!SpellEffectColors.supportsSpell(spell)) return Optional.empty();
        Cast cast = SERVER.get(player.getUUID());
        MagicData data = MagicData.getPlayerMagicData(player);
        if (cast != null && cast.spell.equals(spell) && data.isCasting() && data.getCastingSpellId().equals(spell.toString()))
            return Optional.of(cast.color);
        return SpellEffectColors.capture(player);
    }
    public static void finished(ServerPlayer player, ResourceLocation spell) {
        Cast cast = SERVER.get(player.getUUID());
        if (cast != null && cast.spell.equals(spell)) SERVER.remove(player.getUUID());
    }
    /** Only a server-to-client payload may fill this lookup; never infer a local/nearby player. */
    public static void acceptClient(UUID caster, ResourceLocation spell, ManaCastColor color) {
        CLIENT.put(caster, new Cast(spell, color));
        CLIENT_PROFILES.put(caster, color);
    }
    public static void acceptClientProfile(ManaCastColor color) { CLIENT_PROFILES.put(color.casterId(), color); }
    public static Optional<ManaCastColor> forClientCast(UUID caster, ResourceLocation spell) {
        if (caster == null || spell == null) return Optional.empty();
        Cast cast = CLIENT.get(caster);
        return cast != null && cast.spell.equals(spell) ? Optional.of(cast.color) : Optional.empty();
    }
    public static Optional<ManaCastColor> forClientCaster(UUID caster) {
        if (caster == null) return Optional.empty();
        return Optional.ofNullable(CLIENT_PROFILES.get(caster));
    }
    public static Optional<ManaCastColor> forClientCasterHash(int casterHash) {
        ManaCastColor found = null;
        for (var entry : CLIENT_PROFILES.entrySet()) {
            if (entry.getKey().hashCode() != casterHash) continue;
            if (found != null) return Optional.empty(); // Hash is an addon identifier, never proof of unique ownership.
            found = entry.getValue();
        }
        return Optional.ofNullable(found);
    }
    public static void clear(UUID player) { SERVER.remove(player); CLIENT.remove(player); CLIENT_PROFILES.remove(player); }
    public static void clearAll() { SERVER.clear(); CLIENT.clear(); CLIENT_PROFILES.clear(); }
    private SpellCastColors() { }
}
