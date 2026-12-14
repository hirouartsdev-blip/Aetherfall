package dev.arcanum.irons.skilltree;

import dev.arcanum.irons.tuning.TuningSpellAccess;
import net.neoforged.fml.common.Mod;

/** Container entrypoint for the isolated PST/Irons adapter and data resources. */
@Mod(ArcanumIronsSkillTreeMod.MOD_ID)
public final class ArcanumIronsSkillTreeMod {
    public static final String MOD_ID = "arcanum_irons_skill_tree";

    public ArcanumIronsSkillTreeMod() {
        TuningSpellAccess.declareManagedSpellIds(PstGrantKnowledgeProvider.bundledManagedSpellIds());
        TuningSpellAccess.registerUnlockedLevelResolver(PstUnlockedSpellLevelResolver::resolve);
        TuningSpellAccess.registerGrantKnowledgeProvider(new PstGrantKnowledgeProvider());
    }
}
