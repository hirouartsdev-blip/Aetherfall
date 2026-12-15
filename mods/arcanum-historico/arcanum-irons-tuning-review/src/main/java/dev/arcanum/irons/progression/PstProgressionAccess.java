package dev.arcanum.irons.progression;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;

import java.util.Comparator;
import java.util.List;

/** Read-only adapter; optional PST symbols live exclusively in the guarded inner class. */
public final class PstProgressionAccess {
    public record Snapshot(boolean present, boolean skillsReadable, boolean experienceExchangeEnabled,
                           int unspentSkillPoints, List<ResourceLocation> learnedSkills) {
        public Snapshot {
            learnedSkills = List.copyOf(learnedSkills);
        }

        public boolean hasLearned(ResourceLocation skillId) { return learnedSkills.contains(skillId); }
    }

    public static Snapshot snapshot(ServerPlayer player) {
        if (!ModList.get().isLoaded("skilltree")) return unavailable(false);
        try {
            return InstalledPst.snapshot(player);
        } catch (LinkageError | RuntimeException unavailableApi) {
            // A missing/broken optional attachment must not break the accepted Iron cast.
            return unavailable(true);
        }
    }

    private static Snapshot unavailable(boolean present) {
        return new Snapshot(present, false, false, 0, List.of());
    }

    private static final class InstalledPst {
        static Snapshot snapshot(ServerPlayer player) {
            var skills = daripher.skilltree.capability.skill.PlayerSkillsProvider.get(player);
            if (skills == null) return unavailable(true);
            List<ResourceLocation> ids = skills.getPlayerSkills().stream()
                    .map(daripher.skilltree.skill.PassiveSkill::getId)
                    .distinct().sorted(Comparator.comparing(ResourceLocation::toString)).toList();
            return new Snapshot(true, true, daripher.skilltree.config.ServerConfig.enable_exp_exchange,
                    Math.max(0, skills.getSkillPoints()), ids);
        }
    }

    private PstProgressionAccess() { }
}
