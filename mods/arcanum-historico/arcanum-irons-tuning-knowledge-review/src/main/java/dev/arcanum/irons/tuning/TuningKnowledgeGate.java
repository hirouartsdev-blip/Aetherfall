package dev.arcanum.irons.tuning;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Common server authority for tree-managed BOOK casts; never used for scrolls. */
public final class TuningKnowledgeGate {
    private static final Set<UUID> REJECTED = new HashSet<>();

    public static boolean check(ServerPlayer player, ResourceLocation spellId, boolean notify) {
        TuningSpellAccess.GrantKnowledge grant = TuningSpellAccess.knowledge(player, spellId);
        boolean allowed = grant.status() == TuningSpellAccess.GrantKnowledgeStatus.UNGATED
                || (grant.status() == TuningSpellAccess.GrantKnowledgeStatus.KNOWN && grant.authorizedBaseLevel() > 0);
        if (!allowed && notify) {
            String text = grant.status() == TuningSpellAccess.GrantKnowledgeStatus.UNKNOWN
                    ? ("provider_unavailable".equals(grant.reason()) || "unknown_spell".equals(grant.reason())
                        ? "Conhecimento da magia indisponível." : "Magia incompreendida")
                    : ("condition_unmet".equals(grant.reason()) ? "Condições da magia não atendidas." : "Magia indisponível.");
            player.displayClientMessage(Component.literal(text), true);
        }
        return allowed;
    }
    public static void rejectedCommit(ServerPlayer player) { REJECTED.add(player.getUUID()); }
    public static boolean consumeRejection(ServerPlayer player) { return REJECTED.remove(player.getUUID()); }
    public static void clearPlayer(UUID id) { REJECTED.remove(id); }
    public static void clearAll() { REJECTED.clear(); }
    private TuningKnowledgeGate() {}
}
