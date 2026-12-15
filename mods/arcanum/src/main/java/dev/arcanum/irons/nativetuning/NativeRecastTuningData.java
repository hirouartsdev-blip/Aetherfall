package dev.arcanum.irons.nativetuning;

import dev.arcanum.irons.tuning.BookSpellTuning;
import dev.arcanum.irons.tuning.LegacyFireballMigration;
import dev.arcanum.irons.tuning.SpellParameters;
import dev.arcanum.irons.tuning.TuningCastSnapshot;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.capabilities.magic.RecastInstance;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/** Server-only attachment to native recast persistence. Never reads the current book. */
public final class NativeRecastTuningData {
    public static final String NBT_KEY = "ArcanumRecastTuning";
    public static final int FORMAT_VERSION = 1;

    /** The caller distinguishes null from a tuned recast and supplies native defaults for old saves. */
    public static TuningCastSnapshot snapshot(ServerPlayer player, ResourceLocation spellId) {
        if (player == null || spellId == null) return null;
        ResourceLocation canonical = LegacyFireballMigration.canonicalId(spellId);
        var recasts = MagicData.getPlayerMagicData(player).getPlayerRecasts();
        if (!recasts.hasRecastForSpell(canonical.toString())) return null;
        return snapshot(player, recasts.getRecastInstance(canonical.toString()));
    }

    /** Completion removes the native map entry before its callback; use the supplied instance there. */
    public static TuningCastSnapshot snapshot(ServerPlayer player, RecastInstance instance) {
        if (player == null || !(instance instanceof NativeRecastTuningCarrier carrier)) return null;
        return matches(carrier.arcanum$getRecastTuningSnapshot(), player.getUUID(),
                ResourceLocation.tryParse(instance.getSpellId()), instance.getSpellLevel(), instance.getCastSource())
                ? carrier.arcanum$getRecastTuningSnapshot() : null;
    }

    /** Invoke before native addRecast while the original onCast effect context is active. */
    public static void capture(RecastInstance instance, ServerPlayer owner) {
        if (owner == null || instance == null) return;
        capture(instance, owner.getUUID());
    }

    /** Constructors have no caster argument; the onCast scope provides the frozen caster identity. */
    public static void captureAtCreation(RecastInstance instance) {
        var current = NativeTuningContext.current();
        if (current != null) capture(instance, current.playerId());
    }

    private static void capture(RecastInstance instance, UUID owner) {
        if (!(instance instanceof NativeRecastTuningCarrier carrier)
                || NativeTuningContext.phase() != NativeTuningContext.Phase.EFFECT) return;
        var current = NativeTuningContext.current();
        if (matches(current, owner, ResourceLocation.tryParse(instance.getSpellId()),
                instance.getSpellLevel(), instance.getCastSource())) carrier.arcanum$tryCaptureRecastTuningSnapshot(current);
    }

    public static boolean matches(TuningCastSnapshot snapshot, UUID owner, ResourceLocation spellId,
                                  int level, CastSource source) {
        return snapshot != null && owner != null && spellId != null && source == CastSource.SPELLBOOK
                && snapshot.playerId().equals(owner)
                && snapshot.spellId().equals(LegacyFireballMigration.canonicalId(spellId))
                && snapshot.level() == level;
    }

    public static CompoundTag encode(TuningCastSnapshot snapshot) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("formatVersion", FORMAT_VERSION);
        tag.putInt("tuningSchemaVersion", BookSpellTuning.CURRENT_SCHEMA);
        tag.putUUID("castId", snapshot.castId());
        tag.putUUID("playerId", snapshot.playerId());
        tag.putUUID("bookId", snapshot.bookId());
        tag.putInt("revision", snapshot.revision());
        tag.putString("spellId", snapshot.spellId().toString());
        tag.putInt("level", snapshot.level());
        tag.putInt("manaCost", snapshot.manaCost());
        tag.put("parameters", SpellParameters.CODEC.encodeStart(NbtOps.INSTANCE, snapshot.parameters()).getOrThrow());
        return tag;
    }

    /** Invalid/future capsules remain opaque on the carrier and cannot authorize tuning effects. */
    public static TuningCastSnapshot decode(CompoundTag tag) {
        if (tag == null || !tag.contains("formatVersion", Tag.TAG_INT) || tag.getInt("formatVersion") != FORMAT_VERSION
                || !tag.contains("tuningSchemaVersion", Tag.TAG_INT)
                || tag.getInt("tuningSchemaVersion") != BookSpellTuning.CURRENT_SCHEMA
                || !tag.hasUUID("castId") || !tag.hasUUID("playerId") || !tag.hasUUID("bookId")
                || !tag.contains("revision", Tag.TAG_INT) || !tag.contains("level", Tag.TAG_INT)
                || !tag.contains("manaCost", Tag.TAG_INT) || !tag.contains("spellId", Tag.TAG_STRING)
                || !tag.contains("parameters", Tag.TAG_COMPOUND)) return null;
        String encodedId = tag.getString("spellId");
        ResourceLocation spellId = encodedId.length() <= BookSpellTuning.MAX_SPELL_ID_LENGTH
                ? ResourceLocation.tryParse(encodedId) : null;
        if (spellId == null) return null;
        CompoundTag rawParameters = tag.getCompound("parameters");
        var parameters = SpellParameters.CODEC.parse(NbtOps.INSTANCE, rawParameters).result();
        // The tolerant book codec is appropriate for book recovery; a frozen capsule must be exact.
        if (parameters.isEmpty() || parameters.get().values().size() != rawParameters.getAllKeys().size()) return null;
        try {
            return new TuningCastSnapshot(tag.getUUID("castId"), tag.getUUID("playerId"), tag.getUUID("bookId"),
                    tag.getInt("revision"), LegacyFireballMigration.canonicalId(spellId), tag.getInt("level"),
                    parameters.get(), tag.getInt("manaCost"));
        } catch (IllegalArgumentException invalidSnapshot) { return null; }
    }

    private NativeRecastTuningData() { }
}
