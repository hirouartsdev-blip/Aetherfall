package dev.arcanum.irons.progression;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Objects;
import java.util.UUID;

/** Entry point invoked by the server cast owner, after accepted execution and native Iron debit. */
public final class SpellMastery {
    /**
     * The server must generate castId and reuse it across callbacks for the same invocation.
     * True means newly recorded, not that XP or a skill-tree node was necessarily granted.
     */
    public static boolean recordSuccessfulUse(ServerPlayer player, UUID castId,
                                              ResourceLocation spellId, ResourceLocation schoolId,
                                              int actualManaCost) {
        MinecraftServer server = requireServerThread(player);
        Objects.requireNonNull(castId, "castId");
        Objects.requireNonNull(spellId, "spellId");
        Objects.requireNonNull(schoolId, "schoolId");
        if (actualManaCost < 0) throw new IllegalArgumentException("Mana cost cannot be negative");
        if (player.isSpectator()) return false;
        if (!SpellMasteryData.get(server).record(player.getUUID(), castId, spellId, schoolId, actualManaCost))
            return false;

        if (actualManaCost > 0 && !player.isCreative()) {
            var pst = PstProgressionAccess.snapshot(player);
            if (pst.skillsReadable() && pst.experienceExchangeEnabled()) player.giveExperiencePoints(1);
        }
        return true;
    }

    public static CastUseLedger.Usage spellStats(ServerPlayer player, ResourceLocation spellId) {
        return SpellMasteryData.get(requireServerThread(player)).spell(player.getUUID(), spellId);
    }

    /** Observed school usage only; no inherited Ars discovery semantics or passive bonus. */
    public static CastUseLedger.Usage affinityStats(ServerPlayer player, ResourceLocation schoolId) {
        return SpellMasteryData.get(requireServerThread(player)).school(player.getUUID(), schoolId);
    }

    private static MinecraftServer requireServerThread(ServerPlayer player) {
        Objects.requireNonNull(player, "player");
        MinecraftServer server = Objects.requireNonNull(player.getServer(), "player server");
        if (!server.isSameThread()) throw new IllegalStateException("Spell mastery is server-thread only");
        return server;
    }

    private SpellMastery() { }
}
