package dev.aetherfall.golems.spell.command;

import io.redspace.ironsspellbooks.api.config.DefaultConfig;
import io.redspace.ironsspellbooks.api.registry.SchoolRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.SpellRarity;
import net.minecraft.world.entity.player.Player;

/**
 * Base das magias de comando. Elas não vêm em pergaminho nem livro: aparecem sozinhas na roda de magias
 * de quem tem "Despertar Golem" equipado (veja CommandInjector). Quase não gastam mana.
 */
public abstract class CommandSpell extends AbstractSpell {
    private final DefaultConfig config = new DefaultConfig()
            .setMinRarity(SpellRarity.COMMON)
            .setSchoolResource(SchoolRegistry.EVOCATION_RESOURCE)
            .setMaxLevel(1)
            .setCooldownSeconds(0.5)
            .setAllowCrafting(false)
            .build();

    protected CommandSpell() {
        this.baseManaCost = 5;
        this.manaCostPerLevel = 0;
        this.baseSpellPower = 1;
        this.spellPowerPerLevel = 0;
        this.castTime = 0;
    }

    @Override
    public DefaultConfig getDefaultConfig() { return config; }

    @Override
    public boolean allowLooting() { return false; }

    @Override
    public boolean allowCrafting() { return false; }

    @Override
    public boolean canBeCraftedBy(Player player) { return false; }
}
