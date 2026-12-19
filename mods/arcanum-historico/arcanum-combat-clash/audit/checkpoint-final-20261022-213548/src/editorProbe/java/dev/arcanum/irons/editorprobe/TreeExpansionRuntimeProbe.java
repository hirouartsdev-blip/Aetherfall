package dev.arcanum.irons.editorprobe;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import daripher.skilltree.data.reloader.SkillTreesReloader;
import daripher.skilltree.data.reloader.SkillsReloader;
import daripher.skilltree.skill.bonus.player.AttributeBonus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import java.util.UUID;

/** Development-only: validate the actual PST loader and native attribute learn/remove lifecycle. */
@EventBusSubscriber(modid = "arcanum")
public final class TreeExpansionRuntimeProbe {
    @SubscribeEvent public static void started(ServerStartedEvent event) {
        if (!Boolean.getBoolean("arcanum.treeExpansionProbe")) return;
        try {
            var player = new FakePlayer(event.getServer().overworld(), new GameProfile(UUID.randomUUID(), "TreeExpansionProbe"));
            int trees = 0, nodes = 0, checkedNew = 0;
            for (var tree : SkillTreesReloader.getSkillTrees().values()) {
                if (!tree.getId().getNamespace().equals("arcanum_visual_bridge")) continue;
                require(tree.getSkillIds().size() == 61, "Tree size: " + tree.getId());
                trees++;
                for (var id : tree.getSkillIds()) {
                    var node = SkillsReloader.getSkillById(id);
                    require(node != null, "Missing node: " + id);
                    nodes++;
                    for (var bonus : node.getBonuses()) require(!bonus.getClass().getSimpleName().contains("Broken"), "Broken bonus: " + id);
                    for (var connection : node.getDirectConnections()) require(tree.getSkillIds().contains(connection), "External connection: " + id);
                    if (!id.getPath().startsWith("exp_")) continue;
                    for (var bonus : node.getBonuses()) {
                        require(bonus instanceof AttributeBonus, "Unexpected expanded bonus: " + id);
                        var attributeBonus = (AttributeBonus) bonus;
                        var attribute = player.getAttribute(attributeBonus.getAttribute());
                        require(attribute != null, "Player lacks attribute: " + id);
                        double before = attribute.getValue();
                        bonus.onSkillLearned(player, true);
                        double learned = attribute.getValue();
                        require(learned > before, "Learning has no real effect: " + id);
                        bonus.onSkillLearned(player, false);
                        require(Math.abs(attribute.getValue() - learned) < 1e-8, "Bonus doubled: " + id);
                        bonus.onSkillRemoved(player);
                        require(Math.abs(attribute.getValue() - before) < 1e-8, "Refund failed: " + id);
                    }
                    checkedNew++;
                }
            }
            require(trees == 19 && nodes == 1159 && checkedNew == 858, "Unexpected expansion coverage");
            LogUtils.getLogger().info("ARCANUM_TREE_EXPANSION PASS trees={} nodes={} newBonuses={} loaded=true learn=true idempotent=true refund=true", trees, nodes, checkedNew);
        } catch (Throwable failure) { LogUtils.getLogger().error("ARCANUM_TREE_EXPANSION FAIL", failure); }
        finally { event.getServer().execute(() -> event.getServer().halt(false)); }
    }
    private static void require(boolean condition, String message) { if (!condition) throw new IllegalStateException(message); }
    private TreeExpansionRuntimeProbe() { }
}
