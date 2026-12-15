package dev.aetherfall.rewards;

import com.google.gson.JsonObject;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import dev.aetherfall.rewards.RewardPolicy.Tier;
import net.minecraft.world.item.ItemStack;

/** Loaded only when the installed Iron's API is present. Never writes magic data. */
final class SpellQuality {
    static Tier classify(ItemStack stack,JsonObject policy) {
        ISpellContainer spells=ISpellContainer.get(stack);
        if(spells==null||spells.isEmpty())return Tier.COMMON;
        Tier tier=Tier.PROGRESSION;
        for(int i=0;i<spells.getMaxSpellCount();i++) {
            var spell=spells.getSpellAtIndex(i);
            if(spell==null||spell.getLevel()<=0)continue;
            String school=spell.getSpell().getSchoolType().getId().toString();
            JsonObject config=policy.has(school)?policy.getAsJsonObject(school):policy.getAsJsonObject("default");
            int rarity=spell.getRarity().ordinal();
            if(spell.getLevel()>=config.get("exceptionalLevel").getAsInt()||rarity>=config.get("exceptionalRarity").getAsInt())tier=Tier.EXCEPTIONAL;
            else if(spell.getLevel()>=config.get("strongLevel").getAsInt()||rarity>=config.get("strongRarity").getAsInt()) {
                if(tier.ordinal()<Tier.STRONG.ordinal())tier=Tier.STRONG;
            }
        }
        return tier;
    }
}
