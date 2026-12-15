package dev.arcanum.irons.editorprobe;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import daripher.skilltree.capability.skill.IPlayerSkills;
import daripher.skilltree.capability.skill.PlayerSkillsProvider;
import daripher.skilltree.config.ServerConfig;
import daripher.skilltree.data.reloader.SkillTreesReloader;
import daripher.skilltree.data.reloader.SkillsReloader;
import daripher.skilltree.exp.ExpHelper;
import daripher.skilltree.network.message.LearnSkillMessage;
import daripher.skilltree.skill.PassiveSkill;
import dev.arcanum.irons.manabirth.ManaBirthController;
import dev.arcanum.irons.manabirth.ManaBirthDistribution;
import dev.arcanum.irons.manabirth.ManaBirthProfiles;
import dev.arcanum.irons.nomanaskill.NoManaSkillRules;
import dev.arcanum.irons.nomanaskill.NoManaSkillServer;
import dev.arcanum.irons.nomanaskill.SkillPointCost;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

import java.util.Random;
import java.util.UUID;

/** Verifies transformed server checks and actual capability refunds in a separate development world. */
@EventBusSubscriber(modid = "arcanum")
public final class NoManaSkillRuntimeProbe {
    @SubscribeEvent public static void started(ServerStartedEvent event) {
        if (!Boolean.getBoolean("arcanum.noManaSkillProbe")) return;
        try {
            var player = new FakePlayer(event.getServer().overworld(), new GameProfile(UUID.randomUUID(), "NoManaSkillProbe"));
            var range = new ManaBirthDistribution.Range(1, 1);
            var none = new ManaBirthDistribution(1, 0, 0, 0, 0, range, range, range, range);
            var profile = ManaBirthProfiles.get(event.getServer()).ensure(player.getUUID(), false, 0, none, new Random(42)).orElseThrow();
            require(!profile.hasMana(), "Test character is born without mana");
            ManaBirthController.apply(player, profile);
            var capability = PlayerSkillsProvider.get(player);
            capability.setSkillPoints(5);
            PassiveSkill magic = SkillsReloader.getSkillById(id("school_fire_root"));
            PassiveSkill physical = SkillsReloader.getSkillById(id("weapons_root"));
            require(magic != null && physical != null, "Native nodes are loaded");
            var canLearn = LearnSkillMessage.class.getDeclaredMethod("canLearn", ServerPlayer.class, IPlayerSkills.class, PassiveSkill.class);
            canLearn.setAccessible(true);
            require(!(Boolean) canLearn.invoke(null, player, capability, magic), "Server blocks magical learning before point spend");
            require(capability.getSkillPoints() == 5 && capability.getPlayerSkills().isEmpty(), "Rejected magic consumes nothing");
            require((Boolean) canLearn.invoke(null, player, capability, physical), "Server accepts a physical starting node");
            double damage = player.getAttributeValue(Attributes.ATTACK_DAMAGE);
            require(capability.learnSkill(physical), "Physical capability learns normally");
            physical.learn(player, true);
            require(player.getAttributeValue(Attributes.ATTACK_DAMAGE) > damage, "Physical bonus works for a no-mana character");

            double spellPower = player.getAttributeValue(AttributeRegistry.FIRE_SPELL_POWER);
            capability.grantSkill(magic);
            magic.learn(player, true);
            require(player.getAttributeValue(AttributeRegistry.FIRE_SPELL_POWER) == spellPower,
                    "Direct grants cannot apply forbidden magical bonuses");
            int pointsBefore = capability.getSkillPoints();
            NoManaSkillServer.reconcileSkills(player);
            require(!capability.getPlayerSkills().contains(magic) && capability.getPlayerSkills().contains(physical),
                    "Refund keeps physical progress and removes only forbidden magic");
            require(capability.getSkillPoints() == pointsBefore + 1, "Removed paid node refunds exactly one point");
            NoManaSkillServer.reconcileSkills(player);
            require(capability.getSkillPoints() == pointsBefore + 1, "Refund is idempotent");

            player.giveExperiencePoints(100000);
            for (int i = 0; i < 4; i++) {
                int level = capability.getPlayerSkills().size() + capability.getSkillPoints();
                var quote = SkillPointCost.quote(ServerConfig.getSkillPointCost(level),
                        ManaBirthController.pointGainMultiplier(), NoManaSkillServer.roundingCredit(player));
                long xpBefore = ExpHelper.getPlayerExp(player);
                int points = capability.getSkillPoints();
                require(NoManaSkillServer.buyPoint(player), "Valid XP exchange succeeds");
                require(ExpHelper.getPlayerExp(player) == xpBefore - quote.experience(), "Server charges the actual discounted XP amount");
                require(capability.getSkillPoints() == points + 1, "XP purchase awards one point");
            }
            int magicNodes = 0, physicalNodes = 0, magicTrees = 0, physicalTrees = 0;
            for (var tree : SkillTreesReloader.getSkillTrees().values()) {
                if (!tree.getId().getNamespace().equals("arcanum_visual_bridge")) continue;
                boolean magicTree = NoManaSkillRules.isMagicTree(tree.getId());
                if (magicTree) magicTrees++; else physicalTrees++;
                int allowedPhysicalNodes = 0;
                for (var skillId : tree.getSkillIds()) {
                    var skill = SkillsReloader.getSkillById(skillId);
                    if (NoManaSkillRules.requiresMana(skill)) magicNodes++;
                    else {
                        require(!magicTree, "A magical tree exposes a learnable node: " + skillId);
                        physicalNodes++; allowedPhysicalNodes++;
                    }
                }
                if (!magicTree) require(allowedPhysicalNodes > 0, "A physical tree has no physical path: " + tree.getId());
            }
            require(magicTrees == 16 && physicalTrees == 3 && magicNodes >= 976
                    && physicalNodes > 0 && magicNodes + physicalNodes == 1159,
                    "All magic trees are blocked and physical trees retain their physical nodes");
            LogUtils.getLogger().info("ARCANUM_NO_MANA_SKILL PASS magicNodes={} physicalNodes={} serverReject=true physicalLearn=true refundIdempotent=true xpExchange=true",
                    magicNodes, physicalNodes);
        } catch (Throwable failure) { LogUtils.getLogger().error("ARCANUM_NO_MANA_SKILL FAIL", failure); }
        finally { event.getServer().execute(() -> event.getServer().halt(false)); }
    }

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("arcanum_visual_bridge", path); }
    private static void require(boolean condition, String message) { if (!condition) throw new IllegalStateException(message); }
    private NoManaSkillRuntimeProbe() {}
}
